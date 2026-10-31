package com.activemind.intellij.pascal.hierarchy

import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.types.PascalTypeKind
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The class hierarchy of a project, as both views read it.
 *
 * Everything that decides something lives in `PascalClassGraph`, so everything that can be wrong about
 * the hierarchy is tested here — the diagram and the Type Hierarchy browser are adapters with no
 * decisions of their own, and neither can be instantiated in a light test.
 *
 * The fixture is always more than one unit. A hierarchy that only works inside one file is the thing
 * this feature exists to replace.
 */
class PascalClassGraphTest : BasePlatformTestCase() {

    private val graph: PascalClassGraph get() = PascalClassGraph.getInstance(project)

    /**
     * [uses] is not decoration. An ancestor in another unit resolves only through a `uses` clause —
     * FPC would not compile the fixture without one either — and resolution is what tells a base class
     * apart from an interface. A fixture that omitted it would report every cross-unit parent as
     * `UNCLASSIFIED` and look like a bug in the graph.
     */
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
        graph.declaredTypes().firstOrNull { it.name == name }
            ?: error("no type called $name among ${graph.declaredTypes().mapNotNull { it.name }}")

    private fun classNames(): Set<String> = graph.classesOf().mapNotNull { it.name }.toSet()

    // ---------------------------------------------------------------- the nodes

    fun testEveryClassOfEveryUnitIsANode() {
        addUnit("Base", "TEntitaArchivio = class\nend;")
        addUnit("Fatture", "TFattura = class(TEntitaArchivio)\nend;", uses = "Base")
        addUnit("Anagrafiche", "TAnagrafica = class(TEntitaArchivio)\nend;", uses = "Base")

        assertEquals(setOf("TEntitaArchivio", "TFattura", "TAnagrafica"), classNames())
    }

    fun testInterfacesAreNodesToo() {
        addUnit("Model", "IStore = interface\nend;\nTThing = class(IStore)\nend;")

        assertEquals(setOf("IStore", "TThing"), classNames())
    }

    /** Records, `object` types and helpers are declarations, but not nodes of a class diagram. */
    fun testRecordsObjectsAndHelpersAreNotNodes() {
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

        assertEquals(setOf("TThing"), classNames())
    }

    /** `TAlias = TThing;` declares no body: one node, not two. */
    fun testAnAliasIsNotASecondNode() {
        addUnit("Model", "TThing = class\nend;\nTAlias = TThing;")

        assertEquals(setOf("TThing"), classNames())
    }

    /** `TA = class;` is a legal forward declaration, so a bodyless class is a normal state. */
    fun testAForwardDeclarationDoesNotProduceATwinNode() {
        addUnit("Model", "TThing = class;\nTThing = class\nend;")

        assertEquals(setOf("TThing"), classNames())
    }

    // ---------------------------------------------------------------- the edges

    fun testAClassExtendingAClassIsAnExtendsEdge() {
        addUnit("Base", "TBase = class\nend;")
        addUnit("Derived", "TDerived = class(TBase)\nend;", uses = "Base")

        val edges = graph.supertypesOf(named("TDerived"))

        assertEquals(1, edges.size)
        assertEquals(PascalRelation.EXTENDS, edges.single().relation)
        assertEquals("TBase", edges.single().supertype.name)
        assertEquals("Base", edges.single().supertype.unitName)
    }

    /**
     * The distinction a class diagram exists to show, and the one the grammar does not make:
     * `class(TBase, IStore)` is one flat list, and only resolution tells the two apart.
     */
    fun testABaseClassAndAnInterfaceInTheSameClauseAreDifferentRelations() {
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

        val byName = graph.supertypesOf(named("TFattura")).associate { it.supertype.name to it.relation }

        assertEquals(
            mapOf("TBase" to PascalRelation.EXTENDS, "IStore" to PascalRelation.IMPLEMENTS),
            byName,
        )
    }

    fun testAnInterfaceExtendingAnInterfaceIsItsOwnRelation() {
        addUnit("Model", "IBase = interface\nend;\nIExtended = interface(IBase)\nend;")

        val edge = graph.supertypesOf(named("IExtended")).single()

        assertEquals(PascalRelation.EXTENDS_INTERFACE, edge.relation)
        assertEquals(PascalTypeKind.INTERFACE, edge.supertype.kind)
    }

    /**
     * An ancestor that resolves to nothing is reported, not guessed at.
     *
     * Drawing it as inheritance would assert a relation nobody checked; dropping it would hide the
     * missing `uses` that usually causes it.
     */
    fun testAnUnresolvableAncestorIsUnclassifiedAndNotInTheProject() {
        addUnit("Derived", "TDerived = class(TNotAnywhere)\nend;")

        val edge = graph.supertypesOf(named("TDerived")).single()

        assertEquals(PascalRelation.UNCLASSIFIED, edge.relation)
        assertEquals("TNotAnywhere", edge.supertype.name)
        assertFalse("nothing resolved, so there is nothing to expand", edge.supertype.inProject)
        assertNull(edge.supertype.declaration)
    }

    /**
     * A parent in another unit with no `uses` is unclassified, and that is the right answer.
     *
     * FPC would reject the same code, so the diagram showing a dangling parent instead of an
     * inheritance arrow is the diagram telling the truth about a missing import. Pinned because it is
     * the shape a real mistake takes, and because it is easy to "fix" by falling back to matching
     * names across the project — which would draw an arrow the compiler does not agree with.
     */
    fun testACrossUnitParentWithoutAUsesClauseIsUnclassified() {
        addUnit("Base", "TBase = class\nend;")
        addUnit("Derived", "TDerived = class(TBase)\nend;")

        val edge = graph.supertypesOf(named("TDerived")).single()

        assertEquals(PascalRelation.UNCLASSIFIED, edge.relation)
        assertEquals("TBase", edge.supertype.name)
        assertFalse(edge.supertype.inProject)
    }

    /**
     * The index direction needs no `uses`, and the classification direction does.
     *
     * Worth stating as one assertion: it is the difference between what an index key can answer and
     * what only resolution can, and it explains why the two halves of this class behave differently on
     * the same fixture.
     */
    fun testSubtypesAreFoundEvenWhereTheRelationCannotBeClassified() {
        addUnit("Base", "TBase = class\nend;")
        addUnit("Derived", "TDerived = class(TBase)\nend;")

        assertEquals(listOf("TDerived"), graph.subtypesOf(named("TBase")).mapNotNull { it.name })
        assertEquals(PascalRelation.UNCLASSIFIED, graph.supertypesOf(named("TDerived")).single().relation)
    }

    fun testAGenericAncestorIsNamedAfterTheGenericNotItsArgument() {
        addUnit("Derived", "TNumbers = class(specialize TList<Integer>)\nend;")

        val edge = graph.supertypesOf(named("TNumbers")).single()

        assertEquals("TList", edge.supertype.name)
        assertEquals("tlist", edge.supertype.key)
    }

    fun testAClassWithNoHeritageHasNoEdges() {
        addUnit("Model", "TRoot = class\nend;")

        assertEquals(emptyList<PascalClassEdge>(), graph.supertypesOf(named("TRoot")))
    }

    fun testEdgesAmongDropsAncestorsOutsideTheSet() {
        addUnit("Base", "TBase = class\nend;")
        addUnit("Derived", "TDerived = class(TBase)\nend;", uses = "Base")

        val onlyDerived = graph.edgesAmong(listOf(named("TDerived")))
        val both = graph.edgesAmong(listOf(named("TDerived"), named("TBase")))

        assertEquals("TBase is not in the set, so the edge has nowhere to land", 0, onlyDerived.size)
        assertEquals(1, both.size)
    }

    // ---------------------------------------------------------------- downwards

    fun testSubtypesAreFoundAcrossUnits() {
        addUnit("Base", "TEntitaArchivio = class\nend;")
        addUnit("Fatture", "TFattura = class(TEntitaArchivio)\nend;")
        addUnit("Anagrafiche", "TAnagrafica = class(TEntitaArchivio)\nend;")

        val subtypes = graph.subtypesOf(named("TEntitaArchivio")).mapNotNull { it.name }.toSet()

        assertEquals(setOf("TFattura", "TAnagrafica"), subtypes)
    }

    /** The direction that did not exist before `PascalAncestorIndex`. */
    fun testAnInterfaceFindsItsImplementors() {
        addUnit("Model", "IStore = interface\nend;")
        addUnit("Fatture", "TFattura = class(IStore)\nend;")
        addUnit("Anagrafiche", "TAnagrafica = class(IStore)\nend;")

        assertEquals(
            setOf("TFattura", "TAnagrafica"),
            graph.subtypesOf(named("IStore")).mapNotNull { it.name }.toSet(),
        )
    }

    fun testALeafHasNoSubtypes() {
        addUnit("Model", "TBase = class\nend;\nTLeaf = class(TBase)\nend;")

        assertEquals(emptyList<String>(), graph.subtypesOf(named("TLeaf")).mapNotNull { it.name })
    }

    /**
     * A cycle is illegal Pascal and still has to be survivable.
     *
     * The parser accepts `TA = class(TB)` next to `TB = class(TA)` because it does not resolve, so a
     * view that walked the graph without a bound would hang on a file the user is halfway through
     * editing.
     */
    fun testACycleDoesNotHangTheWalk() {
        addUnit("Model", "TA = class(TB)\nend;\nTB = class(TA)\nend;")

        val depth = generateSequence(named("TA") to 0) { (current, steps) ->
            if (steps > 50) null
            else graph.supertypesOf(current).firstOrNull()?.supertype?.declaration?.let { it to steps + 1 }
        }.take(60).count()

        assertTrue("walking a cycle must terminate by the caller's bound, not by luck", depth <= 60)
        assertEquals(setOf("TA", "TB"), classNames())
    }

    // ---------------------------------------------------------------- identity

    fun testTheFqnNamesTheDeclaringUnitAndRoundTrips() {
        addUnit("Fatture", "TFattura = class\nend;")

        val fqn = graph.fqnOf(named("TFattura"))

        assertEquals("Fatture.TFattura", fqn)
        assertEquals("TFattura", graph.declarationFor(fqn)?.name)
    }

    /**
     * Two units may declare the same type name, and the unit half of the FQN is what keeps a reopened
     * diagram pointing at the one it was built from.
     */
    fun testTheUnitHalfOfTheFqnDisambiguatesASharedName() {
        addUnit("First", "TThing = class\nend;")
        addUnit("Second", "TThing = class\nend;")

        val fromFirst = graph.declarationFor("First.TThing")
        val fromSecond = graph.declarationFor("Second.TThing")

        assertNotNull(fromFirst)
        assertNotNull(fromSecond)
        assertFalse("the two must not be the same declaration", fromFirst === fromSecond)
        assertEquals("First", graph.refOf(fromFirst!!).unitName)
        assertEquals("Second", graph.refOf(fromSecond!!).unitName)
    }

    fun testAnFqnThatNamesNothingResolvesToNull() {
        addUnit("Model", "TThing = class\nend;")

        assertNull(graph.declarationFor("Model.TAbsent"))
    }

    fun testTheKindIsReportedPerDeclaration() {
        addUnit("Model", "IStore = interface\nend;\nTThing = class\nend;")

        assertEquals(PascalTypeKind.INTERFACE, graph.refOf(named("IStore")).kind)
        assertEquals(PascalTypeKind.CLASS, graph.refOf(named("TThing")).kind)
    }
}
