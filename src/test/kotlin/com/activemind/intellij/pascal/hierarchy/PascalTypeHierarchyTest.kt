package com.activemind.intellij.pascal.hierarchy

import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.ide.hierarchy.HierarchyNodeDescriptor
import com.intellij.ide.hierarchy.HierarchyTreeStructure
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The three tree shapes `Ctrl+H` offers, and what the provider decides to open them on.
 *
 * The browser itself is not instantiated: `TypeHierarchyBrowserBase` builds a `JTree` and a toolbar in
 * its constructor, which a light test has no frame for. What it *decides* — which structure, on which
 * element — is all here, in the structure classes and the provider, which is the reason those two are
 * separate from the browser in the first place.
 */
class PascalTypeHierarchyTest : BasePlatformTestCase() {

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

    /** The labels one level below the root, which is what a user sees when the node is expanded. */
    private fun childrenOf(structure: HierarchyTreeStructure): List<String> {
        val root = structure.baseDescriptor
        return structure.getChildElements(root)
            .map { (it as HierarchyNodeDescriptor).also { d -> d.update() } }
            .map { (it as PascalHierarchyNodeDescriptor).typeDeclaration?.name ?: "?" }
    }

    private fun family() {
        addUnit("Base", "TEntitaArchivio = class\nend;")
        addUnit("Fatture", "TFattura = class(TEntitaArchivio)\nend;", uses = "Base")
        addUnit("Anagrafiche", "TAnagrafica = class(TEntitaArchivio)\nend;", uses = "Base")
        addUnit("Pro", "TFatturaPro = class(TFattura)\nend;", uses = "Fatture")
    }

    // ---------------------------------------------------------------- supertypes

    fun testTheSupertypesTreeShowsTheParent() {
        family()

        val structure = PascalSupertypesHierarchyTreeStructure(project, named("TFattura"))

        assertEquals(listOf("TEntitaArchivio"), childrenOf(structure))
    }

    fun testTheSupertypesTreeShowsBothTheParentAndTheInterfaces() {
        addUnit(
            "Model",
            """
            IStore = interface
            end;
            TBase = class
            end;
            TFattura = class(TBase, IStore)
            end;
            """,
        )

        val structure = PascalSupertypesHierarchyTreeStructure(project, named("TFattura"))

        assertEquals(setOf("TBase", "IStore"), childrenOf(structure).toSet())
    }

    /**
     * An ancestor that did not resolve is not offered as a row.
     *
     * The diagram can draw it as a named leaf, because a diagram has somewhere to put a node that
     * cannot be opened. A tree row that expands into nothing just looks broken.
     */
    fun testAnUnresolvableParentIsNotARow() {
        addUnit("Derived", "TDerived = class(TNotAnywhere)\nend;")

        val structure = PascalSupertypesHierarchyTreeStructure(project, named("TDerived"))

        assertEquals(emptyList<String>(), childrenOf(structure))
    }

    fun testARootClassHasNoSupertypeRows() {
        family()

        assertEquals(
            emptyList<String>(),
            childrenOf(PascalSupertypesHierarchyTreeStructure(project, named("TEntitaArchivio"))),
        )
    }

    // ---------------------------------------------------------------- subtypes

    fun testTheSubtypesTreeShowsEveryDirectSubclass() {
        family()

        val structure = PascalSubtypesHierarchyTreeStructure(project, named("TEntitaArchivio"))

        assertEquals(setOf("TFattura", "TAnagrafica"), childrenOf(structure).toSet())
    }

    /** One level at a time: the grandchild appears under its own parent, not under the root. */
    fun testTheSubtypesTreeIsOneLevelPerExpansion() {
        family()

        val structure = PascalSubtypesHierarchyTreeStructure(project, named("TEntitaArchivio"))
        val fattura = structure.getChildElements(structure.baseDescriptor)
            .map { it as PascalHierarchyNodeDescriptor }
            .first { it.typeDeclaration?.name == "TFattura" }

        assertEquals(
            listOf("TFatturaPro"),
            structure.getChildElements(fattura).map { (it as PascalHierarchyNodeDescriptor).typeDeclaration?.name },
        )
    }

    fun testAnInterfaceSubtypesTreeShowsItsImplementors() {
        addUnit("Model", "IStore = interface\nend;")
        addUnit("Fatture", "TFattura = class(IStore)\nend;", uses = "Model")

        assertEquals(
            listOf("TFattura"),
            childrenOf(PascalSubtypesHierarchyTreeStructure(project, named("IStore"))),
        )
    }

    // ---------------------------------------------------------------- combined

    /**
     * The combined view is rooted at the topmost ancestor, not at the type asked about.
     *
     * That is the shape Java's Class Hierarchy has and the reason people open it: the context above
     * and the consequences below, in one tree.
     */
    fun testTheCombinedTreeIsRootedAtTheTopmostAncestor() {
        family()

        val structure = PascalTypeHierarchyTreeStructure.of(project, named("TFatturaPro"))
        val root = structure.baseDescriptor as PascalHierarchyNodeDescriptor

        assertEquals("TEntitaArchivio", root.typeDeclaration?.name)
    }

    /**
     * Above the target the tree is the chain, not every sibling.
     *
     * `TAnagrafica` also derives from `TEntitaArchivio`, and showing it here would bury the type the
     * user asked about in a tree about unrelated code.
     */
    fun testAboveTheTargetTheCombinedTreeFollowsOnlyTheChain() {
        family()

        val structure = PascalTypeHierarchyTreeStructure.of(project, named("TFatturaPro"))

        assertEquals(listOf("TFattura"), childrenOf(structure))
    }

    fun testBelowTheTargetTheCombinedTreeShowsSubtypes() {
        family()

        val structure = PascalTypeHierarchyTreeStructure.of(project, named("TFattura"))
        val fattura = structure.getChildElements(structure.baseDescriptor)
            .map { it as PascalHierarchyNodeDescriptor }
            .first { it.typeDeclaration?.name == "TFattura" }

        assertEquals(
            listOf("TFatturaPro"),
            structure.getChildElements(fattura).map { (it as PascalHierarchyNodeDescriptor).typeDeclaration?.name },
        )
    }

    /** A cycle must not make the chain walk run forever. */
    fun testACycleDoesNotHangTheCombinedTree() {
        addUnit("Model", "TA = class(TB)\nend;\nTB = class(TA)\nend;")

        val structure = PascalTypeHierarchyTreeStructure.of(project, named("TA"))

        assertNotNull("building the structure must terminate", structure.baseDescriptor)
    }

    // ---------------------------------------------------------------- the target

    fun testTheProviderOpensOnTheTypeUnderTheCaret() {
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

        val target = PascalTypeHierarchyProvider().getTarget(dataContext())

        assertEquals("TThing", (target as? PascalTypeDecl)?.name)
    }

    /**
     * `Ctrl+H` on a *use* of a type opens the type, not the variable.
     *
     * The caret is inside `TThing` in `var Item: TThing`, where the enclosing declaration is a variable
     * and the only way to the type is the reference.
     */
    fun testTheProviderFollowsAReferenceToItsDeclaration() {
        myFixture.configureByText(
            "u.pas",
            """
            unit U;
            interface
            type
              TThing = class
              end;
            var
              Item: TThi<caret>ng;
            implementation
            end.
            """.trimIndent(),
        )

        val target = PascalTypeHierarchyProvider().getTarget(dataContext())

        assertEquals("TThing", (target as? PascalTypeDecl)?.name)
    }

    fun testTheProviderRefusesARecord() {
        myFixture.configureByText(
            "u.pas",
            """
            unit U;
            interface
            type
              TPo<caret>int = record
                X: Integer;
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertNull(
            "a record has no inheritance to show",
            PascalTypeHierarchyProvider().getTarget(dataContext()),
        )
    }

    fun testTheProviderRefusesSomethingThatIsNotAType() {
        myFixture.configureByText(
            "u.pas",
            """
            program P;
            var
              Cou<caret>nt: Integer;
            begin
            end.
            """.trimIndent(),
        )

        assertNull(PascalTypeHierarchyProvider().getTarget(dataContext()))
    }

    /** Only the three keys the browser asks for; the editor and file are what the provider reads. */
    private fun dataContext(): DataContext = DataContext { key ->
        when (key) {
            CommonDataKeys.PSI_FILE.name -> myFixture.file
            CommonDataKeys.EDITOR.name -> myFixture.editor
            CommonDataKeys.PROJECT.name -> project
            else -> null
        }
    }
}
