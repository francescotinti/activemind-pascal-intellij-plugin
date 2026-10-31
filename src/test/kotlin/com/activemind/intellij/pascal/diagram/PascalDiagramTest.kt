package com.activemind.intellij.pascal.diagram

import com.activemind.intellij.pascal.hierarchy.PascalClassGraph
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.psi.PsiElement
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The parts of the class diagram that can be tested without a canvas.
 *
 * `PascalUmlProvider` and `PascalDiagramDataModel` need a `DiagramBuilder` and a `Graph2D` to do
 * anything visible, and neither exists in a light test. What can be checked is everything that decides
 * something: which elements may be nodes, what a node contains, which category and visibility a member
 * falls into, which arrow a relation becomes, and whether a saved diagram finds its classes again.
 *
 * Deliberately **not** covered, and recorded rather than hidden: the provider's `createDataModel`, the
 * data model's node and edge construction, and the rendering itself. Those are exercised in the sandbox
 * (`runIde`), because the only honest test of a diagram is looking at one.
 */
class PascalDiagramTest : BasePlatformTestCase() {

    private val elementManager = PascalDiagramElementManager()

    private fun addUnit(name: String, types: String, uses: String? = null) {
        myFixture.addFileToProject(
            "${name.lowercase()}.pas",
            """
            unit $name;
            interface
            ${uses?.let { "uses $it;" } ?: ""}
            type
            ${types.trimIndent().prependIndent("  ")}
            implementation
            end.
            """.trimIndent(),
        )
    }

    private fun named(name: String): PascalTypeDecl =
        PascalClassGraph.getInstance(project).declaredTypes().first { it.name == name }

    private fun fattura() {
        addUnit(
            "Fatture",
            """
            IStore = interface
            end;
            TFattura = class(TObject, IStore)
            private
              FImporto: Currency;
              FNumero: Integer;
            protected
              function GetImporto: Currency;
              procedure SetImporto(Importo: Currency);
            public
              property Importo: Currency read GetImporto write SetImporto;
            end;
            """,
        )
    }

    // ---------------------------------------------------------------- what may be a node

    fun testAClassAndAnInterfaceMayBeNodes() {
        fattura()

        assertTrue(elementManager.isAcceptableAsNode(named("TFattura")))
        assertTrue(elementManager.isAcceptableAsNode(named("IStore")))
    }

    fun testARecordAnObjectAndAHelperMayNotBeNodes() {
        addUnit(
            "Model",
            """
            TThing = class
            end;
            TPoint = record
              X: Integer;
            end;
            TOld = object
            end;
            TThingHelper = class helper for TThing
            end;
            """,
        )

        assertFalse("a record is not a class", elementManager.isAcceptableAsNode(named("TPoint")))
        assertFalse("an object is not a class", elementManager.isAcceptableAsNode(named("TOld")))
        assertFalse("a helper adds to a class, it is not one", elementManager.isAcceptableAsNode(named("TThingHelper")))
    }

    fun testSomethingThatIsNotATypeMayNotBeANode() {
        fattura()

        assertFalse(elementManager.isAcceptableAsNode(null))
        assertFalse(elementManager.isAcceptableAsNode("TFattura"))
        assertFalse(elementManager.isAcceptableAsNode(named("TFattura").containingFile))
    }

    // ---------------------------------------------------------------- what a node contains

    fun testANodeContainsTheMembersTheClassDeclares() {
        fattura()

        val items = elementManager.getNodeItems(named("TFattura"))
        val labels = items.mapNotNull { elementManager.labelFor(it) }

        assertTrue("the fields are there, got $labels", labels.any { it.contains("FImporto") })
        assertTrue("the methods are there, got $labels", labels.any { it.contains("GetImporto") })
        assertTrue("the property is there, got $labels", labels.any { it.contains("property Importo") })
    }

    /**
     * Inherited members are not repeated in the subclass's node.
     *
     * A diagram that listed every ancestor's members in every node would say the same thing in a dozen
     * places and hide what each class actually adds — which is the one question a hierarchy diagram
     * answers. The arrow already says where the rest comes from.
     */
    fun testANodeDoesNotRepeatInheritedMembers() {
        addUnit("Base", "TBase = class\n  BaseField: Integer;\nend;")
        addUnit("Derived", "TDerived = class(TBase)\n  OwnField: Integer;\nend;", uses = "Base")

        val labels = elementManager.getNodeItems(named("TDerived")).mapNotNull { elementManager.labelFor(it) }

        assertTrue("its own field, got $labels", labels.any { it.contains("OwnField") })
        assertFalse("the inherited one belongs to the parent's node, got $labels", labels.any { it.contains("BaseField") })
    }

    fun testAClassWithNoMembersHasAnEmptyNode() {
        addUnit("Model", "TEmpty = class\nend;")

        assertEquals(0, elementManager.getNodeItems(named("TEmpty")).size)
    }

    /** `TA = class;` parses, and asking a bodyless class for its members must not throw. */
    fun testAForwardDeclarationYieldsNoItems() {
        addUnit("Model", "TThing = class;\nTThing = class\n  Field: Integer;\nend;")

        assertNotNull(elementManager.getNodeItems(named("TThing")))
    }

    fun testTheNodeTitleIsTheTypeNameAndTheTooltipIsQualified() {
        fattura()

        assertEquals("TFattura", elementManager.getElementTitle(named("TFattura")))
        assertEquals("Fatture.TFattura", elementManager.getNodeTooltip(named("TFattura")))
    }

    /** The same icons as the Structure View: two views of one declaration must not disagree. */
    fun testMemberIconsMatchTheStructureView() {
        fattura()
        val items = elementManager.getNodeItems(named("TFattura"))

        fun iconOf(predicate: (Any) -> Boolean) = elementManager.iconFor(items.first(predicate))

        assertSame(AllIcons.Nodes.Field, iconOf { it is PascalFieldDecl })
        assertSame(AllIcons.Nodes.Property, iconOf { it is PascalPropertyDecl })
        assertSame(AllIcons.Nodes.Method, iconOf { it is PascalRoutineDecl })
    }

    /**
     * Hovering a **member** must not throw, which is what 1.13.0 shipped doing.
     *
     * `DiagramNodeQuickDocHintManager.createQuickDocHintFor` calls
     * `DiagramElementManager.getNodeTooltip(Object)` with the thing under the mouse — a field or a
     * method, not the node's type. The interface erases `T` to `Object`, so an element manager typed on
     * anything narrower than the hovered element gets a `checkcast` in its own synthetic bridge and a
     * `ClassCastException` the moment a tooltip appears:
     *
     *     class PascalRoutineDeclImpl cannot be cast to class PascalTypeDecl
     *       at PascalDiagramElementManager.getNodeTooltip(PascalDiagramElementManager.kt:32)
     *
     * The platform's own provider is `DiagramProvider<PsiElement>` for exactly this reason. Every
     * `T`-typed method is checked here with a member, not only the one that was reported, because the
     * same hole is in all of them and only the first one a user hovered had been found.
     */
    fun testEveryElementManagerMethodSurvivesBeingCalledWithAMember() {
        fattura()
        val type = named("TFattura")
        val members = elementManager.getNodeItems(type).map { it as PsiElement }
        assertTrue("the fixture must have members to hover", members.isNotEmpty())

        members.forEach { member ->
            // No assertion on the text: the point is that none of these throws. A tooltip on a field
            // may legitimately say nothing.
            elementManager.getNodeTooltip(member)
            elementManager.getElementTitle(member)
            elementManager.getNodeItems(member)
            elementManager.canCollapse(member)
            elementManager.isContainerFor(member, type)
            elementManager.isAcceptableAsNode(member)
            PascalDiagramVfsResolver().getQualifiedName(member)
        }
    }

    /** A member is not a node, however it reaches the manager. */
    fun testAMemberIsNotAcceptableAsANode() {
        fattura()
        val members = elementManager.getNodeItems(named("TFattura"))

        members.forEach { assertFalse("a member must never become a node", elementManager.isAcceptableAsNode(it)) }
    }

    fun testAskingAMemberForItsItemsYieldsNothingRatherThanThrowing() {
        fattura()
        val member = elementManager.getNodeItems(named("TFattura")).first()

        assertEquals(0, elementManager.getNodeItems(member as PsiElement).size)
    }

    // ---------------------------------------------------------------- categories

    fun testEachMemberKindFallsInItsOwnCategory() {
        fattura()
        val contentManager = PascalDiagramNodeContentManager()
        val items = elementManager.getNodeItems(named("TFattura"))

        fun categoryNameOf(item: Any) = PascalDiagramCategories.ALL
            .filter { contentManager.isInCategory(named("TFattura"), item, it, null) }
            .map { it.name }

        assertEquals(listOf("Fields"), categoryNameOf(items.first { it is PascalFieldDecl }))
        assertEquals(listOf("Properties"), categoryNameOf(items.first { it is PascalPropertyDecl }))
        assertEquals(listOf("Methods"), categoryNameOf(items.first { it is PascalRoutineDecl }))
    }

    fun testAllThreeCategoriesAreOnByDefault() {
        assertEquals(3, PascalDiagramCategories.ALL.size)
        assertTrue(
            "a diagram that starts with everything hidden looks broken",
            PascalDiagramCategories.ALL.all { it.isEnabledByDefault },
        )
    }

    // ---------------------------------------------------------------- visibility

    fun testTheVisibilityLevelOfAMemberIsTheSectionItSitsIn() {
        fattura()
        val visibility = PascalDiagramVisibilityManager()
        val items = elementManager.getNodeItems(named("TFattura"))

        fun levelOf(predicate: (Any) -> Boolean) =
            visibility.getVisibilityLevel(items.first(predicate))?.name

        assertEquals("private", levelOf { it is PascalFieldDecl })
        assertEquals("protected", levelOf { it is PascalRoutineDecl })
        assertEquals("public", levelOf { it is PascalPropertyDecl })
    }

    /** `strict private` is still private: three levels that mean something, not seven to explain. */
    fun testStrictPrivateCollapsesIntoPrivate() {
        addUnit("Model", "TThing = class\nstrict private\n  FHidden: Integer;\nend;")
        val visibility = PascalDiagramVisibilityManager()

        val level = visibility.getVisibilityLevel(elementManager.getNodeItems(named("TThing")).first())

        assertEquals("private", level?.name)
    }

    fun testTheLevelsAreOrderedFromLeastToMostVisible() {
        val visibility = PascalDiagramVisibilityManager()
        val levels = visibility.visibilityLevels

        assertEquals(listOf("private", "protected", "public"), levels.map { it.name })
        assertTrue(
            "choosing protected must mean protected and above",
            visibility.comparator.compare(levels[0], levels[2]) < 0,
        )
    }

    // ---------------------------------------------------------------- arrows

    fun testEachRelationBecomesItsOwnKindOfArrow() {
        val relationships = com.activemind.intellij.pascal.hierarchy.PascalRelation.entries
            .associateWith { PascalDiagramEdge.relationshipFor(it) }

        assertEquals(
            "four relations must map to four distinct arrows, or two different facts are drawn alike",
            4,
            relationships.values.distinct().size,
        )
        assertSame(
            com.intellij.diagram.DiagramRelationships.GENERALIZATION,
            relationships[com.activemind.intellij.pascal.hierarchy.PascalRelation.EXTENDS],
        )
        assertSame(
            com.intellij.diagram.DiagramRelationships.REALIZATION,
            relationships[com.activemind.intellij.pascal.hierarchy.PascalRelation.IMPLEMENTS],
        )
        // Not a generalization: nothing proved this ancestor is a class, and an inheritance arrow
        // would state a fact nobody checked.
        assertSame(
            com.intellij.diagram.DiagramRelationships.DEPENDENCY,
            relationships[com.activemind.intellij.pascal.hierarchy.PascalRelation.UNCLASSIFIED],
        )
    }

    // ---------------------------------------------------------------- persistence

    fun testASavedDiagramFindsItsClassAgain() {
        fattura()
        val resolver = PascalDiagramVfsResolver()

        val fqn = resolver.getQualifiedName(named("TFattura"))

        assertEquals("Fatture.TFattura", fqn)
        assertEquals("TFattura", nameOf(resolver.resolveElementByFQN(fqn!!, project)))
    }

    fun testASavedDiagramNamingAClassThatIsGoneResolvesToNull() {
        fattura()

        assertNull(PascalDiagramVfsResolver().resolveElementByFQN("Fatture.TRemoved", project))
    }

    // ---------------------------------------------------------------- the entry point

    fun testTheDiagramOpensOnTheClassUnderTheCaret() {
        myFixture.configureByText(
            "u.pas",
            """
            unit U;
            interface
            type
              TThi<caret>ng = class
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertEquals("TThing", nameOf(elementManager.findInDataContext(dataContext())))
    }

    /**
     * Invoked from the project view there is no editor at all, and refusing would make the action look
     * broken on the commonest way of reaching it.
     */
    fun testWithNoEditorTheFirstClassOfTheFileIsUsed() {
        val file = myFixture.addFileToProject(
            "model.pas",
            """
            unit Model;
            interface
            type
              TFirst = class
              end;
              TSecond = class
              end;
            implementation
            end.
            """.trimIndent(),
        )

        val context = DataContext { key -> if (key == CommonDataKeys.PSI_FILE.name) file else null }

        assertEquals("TFirst", nameOf(elementManager.findInDataContext(context)))
    }

    /**
     * The manager and the resolver hand back `PsiElement`, not `PascalTypeDecl`.
     *
     * That is the fix for the `ClassCastException` above, and the test reads the name the same way the
     * production code does rather than assuming the narrower type back.
     */
    private fun nameOf(element: PsiElement?): String? =
        (element as? com.activemind.intellij.pascal.psi.PascalNamedElement)?.name

    private fun dataContext(): DataContext = DataContext { key ->
        when (key) {
            CommonDataKeys.PSI_FILE.name -> myFixture.file
            CommonDataKeys.EDITOR.name -> myFixture.editor
            CommonDataKeys.PROJECT.name -> project
            else -> null
        }
    }

}
