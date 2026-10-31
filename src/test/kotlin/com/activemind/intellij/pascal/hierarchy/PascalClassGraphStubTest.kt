package com.activemind.intellij.pascal.hierarchy

import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.psi.StubBasedPsiElement
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * What the hierarchy costs, expressed structurally rather than in milliseconds.
 *
 * `getStub()` is non-null only while a file's AST has not been loaded, so it is exact and
 * deterministic — the same instrument `PascalScalabilityTest` uses, and for the same reason: a timing
 * comparison at these corpus sizes cannot tell a keyed lookup from a linear walk, because a few hundred
 * files are not slow either way.
 *
 * The claim being pinned is narrow and true, and the test says where it stops. Enumerating the
 * project's types, finding a type's subtypes, and computing a type's identity all answer from stubs.
 * **Classifying** a heritage clause does not and cannot today: a type's kind is not in its stub, so
 * telling `class(TBase, IStore)` apart requires resolving both ends. The last test here measures that
 * cost instead of hiding it.
 */
class PascalClassGraphStubTest : BasePlatformTestCase() {

    private val graph: PascalClassGraph get() = PascalClassGraph.getInstance(project)

    /** 120 units, each with a class deriving from the one root, so the index has real work to do. */
    private fun buildCorpus(units: Int) {
        myFixture.addFileToProject(
            "root.pas",
            """
            unit Root;
            interface
            type
              TRoot = class
                RootField: Integer;
              end;
            implementation
            end.
            """.trimIndent(),
        )
        repeat(units) { index ->
            myFixture.addFileToProject(
                "corpusu$index.pas",
                """
                unit CorpusU$index;
                interface
                uses
                  Root;
                type
                  TCorpus$index = class(TRoot)
                    Field$index: Integer;
                  end;
                implementation
                end.
                """.trimIndent(),
            )
        }
    }

    private fun stubOf(declaration: PascalTypeDecl) = (declaration as StubBasedPsiElement<*>).stub

    fun testEnumeratingTheProjectsTypesDoesNotLoadAnyFile() {
        buildCorpus(120)

        val types = graph.declaredTypes()

        assertEquals("every unit's type must be found", 121, types.size)
        val loaded = types.filter { stubOf(it) == null }.mapNotNull { it.name }
        assertEquals("enumerating the project must not parse any of it, parsed: $loaded", emptyList<String>(), loaded)
    }

    fun testFindingSubtypesDoesNotLoadTheSubtypesFiles() {
        buildCorpus(120)
        val root = graph.declaredTypes().first { it.name == "TRoot" }

        val subtypes = graph.subtypesOf(root)

        assertEquals(120, subtypes.size)
        val loaded = subtypes.filter { stubOf(it) == null }.mapNotNull { it.name }
        assertEquals("a keyed lookup must not parse what it finds, parsed: $loaded", emptyList<String>(), loaded)
        assertNotNull("nor the type being asked about", stubOf(root))
    }

    fun testTheFqnOfATypeDoesNotLoadItsFile() {
        buildCorpus(10)
        val type = graph.declaredTypes().first { it.name == "TCorpus5" }

        assertEquals("CorpusU5.TCorpus5", graph.fqnOf(type))
        assertNotNull("the unit name comes from the unit header's stub", stubOf(type))
    }

    fun testResolvingAnFqnDoesNotLoadTheRestOfTheProject() {
        buildCorpus(120)

        val found = graph.declarationFor("CorpusU77.TCorpus77")

        assertEquals("TCorpus77", found?.name)
        val others = graph.declaredTypes().filter { it !== found && stubOf(it) == null }.mapNotNull { it.name }
        assertEquals("resolving one FQN must not parse the others, parsed: $others", emptyList<String>(), others)
    }

    /**
     * The limit, stated rather than papered over — and measured, because the first version of this test
     * asserted something false.
     *
     * `supertypesOf` reads the subject's own heritage clause and resolves each ancestor, so it parses
     * the subject **and** the ancestor: there is no stub path, because a type's kind is not in its stub
     * and `class(TBase, IStore)` cannot be split without knowing both kinds. I first claimed the cost
     * was bounded by the number of distinct ancestors; it is not, it is bounded by the number of nodes
     * actually classified plus their distinct ancestors.
     *
     * So what is worth pinning is that classification is **pay-per-node**: asking about three classes
     * parses four files, not a hundred and twenty-one. A view that classifies only what it draws stays
     * cheap; one that classifies the whole project to draw ten nodes would fail this. If a type's kind
     * is ever added to the stub, this is the first test to rewrite.
     */
    fun testClassifyingHeritageIsPayPerNodeAndParsesNothingElse() {
        buildCorpus(120)
        val types = graph.declaredTypes()
        val asked = types.filter { it.name in setOf("TCorpus3", "TCorpus40", "TCorpus99") }
        assertEquals(3, asked.size)

        asked.forEach { graph.supertypesOf(it) }

        val parsed = types.filter { stubOf(it) == null }.mapNotNull { it.name }.toSet()
        assertEquals(
            "only the three classified classes and their shared ancestor may be parsed, parsed: $parsed",
            setOf("TCorpus3", "TCorpus40", "TCorpus99", "TRoot"),
            parsed,
        )
    }
}
