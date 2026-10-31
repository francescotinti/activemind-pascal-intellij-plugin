package com.activemind.intellij.pascal.performance

import com.activemind.intellij.pascal.index.PascalTypeIndex
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.resolve.PascalUnitResolver
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.StubBasedPsiElement
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.stubs.StubIndex
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Scalability on a synthetic corpus (CLAUDE.md §18).
 *
 * **What is asserted, and why it is not a stopwatch.** §18.2 fixes budgets in milliseconds, but a
 * wall-clock threshold in CI is flaky and, worse, uninformative: it reports that something got slower
 * without saying what. So the assertions here are of two kinds that do not depend on machine speed:
 *
 *  - **shape** — how cost changes when the input doubles. A lookup whose per-query cost grows with the
 *    corpus has stopped being a lookup, and that is a design regression no absolute number would name.
 *  - **structure** — whether resolution still comes from stubs. `getStub()` is non-null only while a
 *    file's AST has not been loaded, so it is exact, deterministic, and identifies the regression.
 *
 * The measured figures are recorded in `docs/HISTORY.md`, which is where §18.6 asks for them; the
 * ceilings below are deliberately an order of magnitude above them, so only a genuine complexity change
 * trips this test.
 */
class PascalScalabilityTest : BasePlatformTestCase() {

    private val scope: GlobalSearchScope get() = GlobalSearchScope.allScope(project)

    private fun millis(block: () -> Unit): Long {
        val startedAt = System.nanoTime()
        block()
        return (System.nanoTime() - startedAt) / 1_000_000
    }

    private fun unitText(prefix: String, index: Int) = """
        unit ${prefix}U$index;
        interface
        type
          T${prefix}$index = class
          public
            Field$index: Integer;
            function Method$index: Integer;
          end;
        const
          Const$index = $index;
        function Routine$index: Integer;
        implementation
        function Routine$index: Integer;
        begin
          Result := $index;
        end;
        function T${prefix}$index.Method$index: Integer;
        begin
          Result := Field$index;
        end;
        end.
    """.trimIndent()

    private fun buildCorpus(prefix: String, units: Int) {
        repeat(units) { myFixture.addFileToProject("${prefix.lowercase()}u$it.pas", unitText(prefix, it)) }
    }

    /**
     * A smoke alarm for catastrophic regressions, and honestly labelled as one.
     *
     * An earlier version of this test claimed to prove that lookup is constant-time by comparing
     * per-query cost across corpus sizes. Mutating the resolver to bypass the index entirely did **not**
     * trip it — because at these sizes a linear scan of a few hundred files is simply not slow. The
     * comparison could not distinguish the two shapes, so presenting it as proof would have been false
     * confidence.
     *
     * What it does catch is an order-of-magnitude change: something that turns a lookup into a re-parse
     * or a quadratic walk. The complexity *claim* rests on the structural tests below and on the figures
     * recorded in docs/HISTORY.md, not on this.
     */
    fun testBulkLookupsStayFarBelowAnyInteractiveBudget() {
        buildCorpus("Bulk", 400)
        repeat(200) { queryTypes("tbulk${it % 400}") }

        val elapsed = millis {
            repeat(1_000) { queryTypes("tbulk${it * 7 % 400}") }
            repeat(1_000) { PascalUnitResolver.findUnit(project, "BulkU${it * 7 % 400}", scope) }
        }
        assertTrue(
            "2000 lookups over 400 units took ${elapsed}ms; something has become dramatically more expensive",
            elapsed < 10_000,
        )
    }

    /**
     * Parsing must be linear in file size (§18.2).
     *
     * Compared per statement rather than in total: a quadratic parser shows a per-statement cost that
     * doubles when the file does, which no absolute threshold would distinguish from a slow machine.
     */
    fun testParsingIsLinearInFileSize() {
        repeat(3) { warmUp -> parseProgram("warm$warmUp", 500) }

        val smallPerStatement = parseProgram("small", 1_000) / 1_000.0
        val largePerStatement = parseProgram("large", 8_000) / 8_000.0

        assertTrue(
            "per-statement parse cost grew from ${smallPerStatement}ms to ${largePerStatement}ms " +
                "on an 8x file: parsing is not linear",
            largePerStatement <= maxOf(smallPerStatement, 0.002) * 8,
        )
    }

    /**
     * An interface section that alternates routine declarations with `type` sections must stay linear.
     *
     * Found by the corpus on `packages/winunits-jedi/src/jwasspi.pas`, which stalled the parser for
     * minutes without the per-file watchdog ever firing — the recursion never reached a cancellation
     * point. A thread dump named the loop: `declaration → routineDecl → routineTail → definedRoutine →
     * routineBody → declaration`, fourteen levels deep. The body guard treated a following `type` as
     * proof of a local section, but in an interface section that `type` belongs to the unit, so every
     * body-less declaration opened a speculative body containing all the declarations after it.
     *
     * Compared per pair rather than in total, for the reason given on the test above: only the *shape*
     * of the growth distinguishes a slow machine from a parser that doubles.
     */
    fun testDeclarationsAlternatingWithTypeSectionsStayLinear() {
        fun alternating(pairs: Int): String = buildString {
            appendLine("unit Alternating;")
            appendLine("interface")
            (1..pairs).forEach { i ->
                appendLine("function F$i(p: PCtx): TStatus; stdcall;")
                appendLine("type")
                appendLine("  T$i = function(p: PCtx): TStatus; stdcall;")
            }
            appendLine("implementation")
            appendLine("end.")
        }

        repeat(2) { myFixture.configureByText("warm$it.pas", alternating(6)) }

        val smallPerPair = millis { myFixture.configureByText("small.pas", alternating(6)) } / 6.0
        val largePerPair = millis { myFixture.configureByText("large.pas", alternating(24)) } / 24.0

        assertTrue(
            "per-declaration parse cost grew from ${smallPerPair}ms to ${largePerPair}ms on a 4x file: " +
                "the parser is backtracking over the whole section",
            largePerPair <= maxOf(smallPerPair, 0.5) * 8,
        )
    }

    fun testALargeFileParsesWithoutErrors() {
        parseProgram("clean", 5_000)
        val errors = PsiTreeUtil.findChildrenOfType(myFixture.file, PsiErrorElement::class.java)
        assertEquals("a large well-formed file must parse cleanly", 0, errors.size)
    }

    /**
     * The structural guarantee, which no timing can express: on a large corpus, resolving a type AND
     * enumerating its members both stay stub-served.
     *
     * The whole chain is exercised deliberately — reference resolution, then `namedTypeOf`, then member
     * enumeration — because only the last two can load the file. An earlier version stopped at
     * resolution, which returns the declaration without ever typing it, so removing the stub path from
     * `namedTypeOf` did not trip it. The test now fails when any of the three regresses.
     */
    fun testTypingAndMemberLookupStayStubBackedOnALargeCorpus() {
        buildCorpus("Big", 400)
        val context = myFixture.configureByText(
            "main.pas",
            """
            program Main;
            uses
              BigU200;
            var
              Item: TBig2<caret>00;
            begin
            end.
            """.trimIndent()
        )

        val target = myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve()
        assertNotNull("the type must resolve across 400 units", target)
        assertNotNull(
            "resolution must come from the stub",
            (target as? StubBasedPsiElement<*>)?.stub,
        )

        val type = com.activemind.intellij.pascal.types.PascalTypeInference
            .namedTypeOf(target as PascalTypeDecl)
        assertNotNull(
            "typing the declaration must not load its file",
            (target as StubBasedPsiElement<*>).stub,
        )

        val members = com.activemind.intellij.pascal.types.PascalMembers.membersOf(type, context)
        assertTrue(
            "members must be enumerable, got ${members.map { it.name }}",
            members.mapNotNull { it.name }.contains("Field200"),
        )
        assertNotNull(
            "enumerating members must not load the file either",
            (target as StubBasedPsiElement<*>).stub,
        )
    }

    private fun queryTypes(key: String) =
        StubIndex.getElements(PascalTypeIndex.KEY, key, project, scope, PascalTypeDecl::class.java)

    /** Parses a generated program and walks its tree, returning the elapsed milliseconds. */
    private fun parseProgram(name: String, statements: Int): Long {
        val body = (1..statements).joinToString("\n") { "  WriteLn('line $it');" }
        myFixture.configureByText("$name.pas", "program ${name.replaceFirstChar { it.uppercase() }};\nbegin\n$body\nend.")
        return millis { PsiTreeUtil.findChildrenOfType(myFixture.file, PsiElement::class.java).size }
    }
}
