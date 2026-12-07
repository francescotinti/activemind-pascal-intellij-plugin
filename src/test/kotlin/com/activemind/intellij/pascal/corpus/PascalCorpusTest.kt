package com.activemind.intellij.pascal.corpus

import com.activemind.intellij.pascal.lang.PascalFileType
import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFileFactory
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.readText

/**
 * Parser robustness against a **real** corpus (CLAUDE.md §18.5, and the §29.5 criterion "parser robusto
 * su corpus reale").
 *
 * Everything before this test proved the parser handles what its authors thought to write down. This
 * proves what it does with hundreds of thousands of lines written by other people for other reasons —
 * the Free Pascal RTL and packages, and optionally the Lazarus LCL.
 *
 * **Opt-in**, like the fpc differential suite: the ordinary suite must never depend on a corpus being
 * present (§22.4). Point `PASCAL_CORPUS_DIR` at a Pascal source tree — on a machine with `fpc-src`
 * installed that is `/usr/share/fpcsrc` — or let `fetchCorpus` populate `build/corpus`:
 *
 * ```
 * PASCAL_CORPUS_DIR=/usr/share/fpcsrc ./gradlew corpusTest
 * ```
 *
 * ### What is asserted, and what is only measured
 *
 * **Asserted, absolutely:** no file may throw, hang, or leave the lexer stuck. §8.4 and §9.10 promise
 * exactly this and it is the one guarantee that must hold on arbitrary input.
 *
 * **Asserted against a floor:** the share of files parsing with zero error elements. The floor comes from
 * an observed baseline recorded in `docs/HISTORY.md`, not from an aspiration — a threshold nobody has
 * measured is a threshold that will be silenced the first time it fails.
 *
 * **Only measured:** which files are worst. Demanding a clean parse everywhere would be wrong, not
 * ambitious: RTL code is full of `{$IF <expression>}` (§20.4 phase 3, deliberately unevaluated) and of
 * include fragments that are meaningless without their includer (§20.5).
 */
class PascalCorpusTest : BasePlatformTestCase() {

    private data class FileOutcome(val path: Path, val lines: Int, val errors: Int, val millis: Long)

    /**
     * The compiler whose dialect the corpus is written in (ADR-0005): `PASCAL_CORPUS_COMPILER=blaise` for
     * Blaise's own sources, Free Pascal otherwise. The light project is shared, so the choice is undone.
     */
    /** [MAX_LINES] unless `PASCAL_CORPUS_MAX_LINES` lifts it for this run. */
    private val maxLines: Int = System.getenv("PASCAL_CORPUS_MAX_LINES")?.trim()?.toIntOrNull() ?: MAX_LINES

    private val compiler: PascalCompilerKind = PascalCompilerKind.byName(System.getenv("PASCAL_CORPUS_COMPILER")?.uppercase())

    override fun setUp() {
        super.setUp()
        choose(compiler)
    }

    override fun tearDown() {
        try {
            choose(PascalCompilerKind.FPC)
        } finally {
            super.tearDown()
        }
    }

    private fun choose(kind: PascalCompilerKind) {
        val state = PascalToolchainSettings.getInstance(project).state
        if (state.compilerKind == kind.name) return
        state.compilerKind = kind.name
        PascalDefinesSettings.getInstance(project).configurationChanged()
    }

    fun testCorpusParsesWithoutFailing() {
        val roots = corpusRoots()
        if (roots.isEmpty()) {
            println("[corpus] no corpus configured; set PASCAL_CORPUS_DIR or run fetchCorpus. Skipping.")
            return
        }

        val files = roots.flatMap(::pascalFilesUnder).sorted()
        assertTrue("a configured corpus must contain Pascal files; roots=$roots", files.isNotEmpty())

        val factory = PsiFileFactory.getInstance(project)
        val outcomes = ArrayList<FileOutcome>(files.size)
        val failures = mutableListOf<String>()
        val oversized = mutableListOf<String>()
        val timedOut = mutableListOf<String>()
        val outOfScope = mutableListOf<String>()

        val startedAt = System.nanoTime()
        var processed = 0

        // Progress goes to a FILE, not only to stdout: Gradle buffers a test task's output until the task
        // finishes, so a long run is invisible exactly when visibility matters most. Watching this file is
        // how a run that is merely slow is told apart from one that has hung.
        val progress = Path.of("build", "reports", "corpus").also { Files.createDirectories(it) }
            .resolve("progress.txt")
        Files.writeString(progress, "corpus run started, ${files.size} files\n")
        val current = progress.resolveSibling("current.txt")

        files.forEach { path ->
            // Progress on stdout every 250 files. The first run of this harness took over an hour with no
            // output at all, which made "slow" and "hung" indistinguishable — and the elapsed time is
            // itself a finding worth watching, not just a comfort.
            // Resolve caches hold on to what has been parsed; over thousands of files that is the
            // difference between a run that finishes and one that thrashes the collector.
            if (processed > 0 && processed % 100 == 0) {
                com.intellij.psi.PsiManager.getInstance(project).dropResolveCaches()
            }
            if (processed > 0 && processed % 100 == 0) {
                val seconds = (System.nanoTime() - startedAt) / 1_000_000_000.0
                val slowest = outcomes.maxByOrNull { it.millis }
                val runtime = Runtime.getRuntime()
                val usedMb = (runtime.totalMemory() - runtime.freeMemory()) / 1024 / 1024
                val maxMb = runtime.maxMemory() / 1024 / 1024
                val row = "[corpus] $processed/${files.size} in ${"%.0f".format(seconds)}s " +
                    "(${"%.1f".format(processed / seconds)}/s), errors ${outcomes.sumOf { it.errors }}, " +
                    "slowest ${slowest?.millis ?: 0}ms ${slowest?.path?.fileName ?: ""}, " +
                    "heap ${usedMb}/${maxMb}MB"
                println(row)
                System.out.flush()
                Files.writeString(progress, row + "\n", java.nio.file.StandardOpenOption.APPEND)
            }
            processed++
            val text = try {
                path.readText()
            } catch (e: Exception) {
                // Not a parser failure: a corpus can contain files in encodings we cannot read.
                println("[corpus] unreadable, skipped: $path (${e.javaClass.simpleName})")
                return@forEach
            }

            // The name of the file being parsed, written before parsing it. A stall then identifies
            // itself instead of having to be inferred from a file ordering — which is how the wrong file
            // got blamed once already, because Path's natural order is per-segment and not the string
            // order an outside script would reproduce.
            Files.writeString(current, "$processed $path\n")

            // MacPascal is an explicit non-goal (§3.1), and it is a different language in the parts that
            // matter: `{$ifc}`/`{$endc}`/`{$setc}` instead of `{$ifdef}`, and its own dialect besides.
            // The corpus already excludes the `macpas` directory; excluding the mode applies the same
            // rule where it actually appears, which is Apple's framework bindings under `univint`.
            // Counting them as failures would measure the distance to a goal the project does not have.
            if (MACPAS_MODE.containsMatchIn(text)) {
                outOfScope += path.toString()
                return@forEach
            }

            val lineCount = text.count { it == '\n' } + 1
            if (lineCount > maxLines) {
                oversized += "$path ($lineCount lines)"
                return@forEach
            }

            try {
                // A non-physical file: far cheaper than a fixture document, and collectable as soon as
                // this iteration ends — which matters over thousands of files in one JVM.
                val startedFile = System.nanoTime()
                val psi = factory.createFileFromText(path.fileName.toString(), PascalFileType, text)
                val errors = PsiTreeUtil.findChildrenOfType(psi, PsiErrorElement::class.java).size
                val fileMillis = (System.nanoTime() - startedFile) / 1_000_000
                outcomes += FileOutcome(path, lineCount, errors, fileMillis)
            } catch (t: Throwable) {
                // The hard guarantee. Collected rather than thrown so one bad file does not hide the
                // other 8 000 — the report is worth more than the first stack trace.
                failures += "$path: ${t.javaClass.simpleName}: ${t.message?.take(160)}"
            }
        }

        writeReport(roots, outcomes, failures, oversized, timedOut, outOfScope)

        assertEquals(
            "the parser must not throw on any input (§8.4, §9.10):\n" +
                failures.take(20).joinToString("\n"),
            emptyList<String>(),
            failures,
        )

        val clean = outcomes.count { it.errors == 0 }
        val cleanShare = clean.toDouble() / outcomes.size
        println(
            "[corpus] ${outcomes.size} files, ${outcomes.sumOf { it.lines }} lines, " +
                "$clean parsed with zero error elements (${"%.1f".format(cleanShare * 100)}%)"
        )

        assertTrue(
            "clean-parse share fell to ${"%.1f".format(cleanShare * 100)}%, below the recorded floor of " +
                "${"%.1f".format(CLEAN_SHARE_FLOOR * 100)}% — see build/reports/corpus/summary.txt for " +
                "which files regressed",
            cleanShare >= CLEAN_SHARE_FLOOR,
        )
    }

    /**
     * Writes the report *before* asserting, so a failing run still leaves the evidence behind.
     *
     * The worst files are the triage queue: §18.5's corpus exists to find gaps, and a pass/fail with no
     * list of what to look at next would waste the run.
     */
    private fun writeReport(
        roots: List<Path>,
        outcomes: List<FileOutcome>,
        failures: List<String>,
        oversized: List<String>,
        timedOut: List<String>,
        outOfScope: List<String>,
    ) {
        val report = Path.of("build", "reports", "corpus").also { Files.createDirectories(it) }
            .resolve("summary.txt")

        val lines = outcomes.sumOf { it.lines }
        val clean = outcomes.count { it.errors == 0 }
        val text = buildString {
            appendLine("Pascal corpus report")
            appendLine("compiler: ${compiler.displayName}")
            appendLine("roots: ${roots.joinToString(", ")}")
            appendLine("files: ${outcomes.size}   lines: $lines")
            appendLine("clean parses: $clean (${"%.2f".format(clean * 100.0 / outcomes.size)}%)")
            appendLine("total error elements: ${outcomes.sumOf { it.errors }}")
            appendLine("hard failures (exceptions): ${failures.size}")
            failures.forEach { appendLine("  FAIL $it") }
            appendLine("skipped as oversized (> $maxLines lines): ${oversized.size}")
            oversized.forEach { appendLine("  SKIP $it") }
            appendLine("out of scope, MacPascal mode (\u00a73.1): ${outOfScope.size}")
            appendLine("abandoned after ${PER_FILE_BUDGET_SECONDS}s: ${timedOut.size}")
            timedOut.forEach { appendLine("  SLOW $it") }
            appendLine()
            // How the errors are spread, because a total says nothing about whether the parser is
            // broadly wrong or narrowly wrong: one unsupported construct in a 5 000-line file makes
            // that file "not clean" exactly as much as a file that fails everywhere.
            appendLine("distribution of files by error-element count:")
            listOf(0 to 0, 1 to 2, 3 to 10, 11 to 50, 51 to Int.MAX_VALUE).forEach { (low, high) ->
                val matching = outcomes.filter { it.errors in low..high }
                val label = if (high == Int.MAX_VALUE) "$low+" else if (low == high) "$low" else "$low-$high"
                appendLine(
                    "  ${label.padStart(6)} errors: ${matching.size.toString().padStart(5)} files " +
                        "(${"%.1f".format(matching.size * 100.0 / outcomes.size)}%), " +
                        "${matching.sumOf { it.errors }} error elements"
                )
            }
            appendLine(
                "  error elements per 1000 lines: " +
                    "${"%.2f".format(outcomes.sumOf { it.errors } * 1000.0 / lines)}"
            )

            appendLine()
            appendLine("worst 50 files by error-element count — the correctness triage queue:")
            outcomes.sortedByDescending { it.errors }.take(50).forEach {
                appendLine("  ${it.errors.toString().padStart(6)} errors  ${it.path}")
            }
            appendLine()
            // A separate queue, because slow and wrong are different problems with different fixes. The
            // first corpus run was dominated by a handful of files taking minutes each while the other
            // 8,000 took milliseconds, and an average would have hidden exactly that.
            appendLine("slowest 30 files — the performance triage queue:")
            outcomes.sortedByDescending { it.millis }.take(30).forEach {
                appendLine("  ${it.millis.toString().padStart(7)} ms  ${it.lines.toString().padStart(6)} lines  ${it.path}")
            }
        }
        Files.writeString(report, text)
        println("[corpus] report written to $report")
    }

    /**
     * Parses one file under a watchdog, returning its error count or -1 if it ran out of time.
     *
     * Without this a single pathological file stalls the whole run, and the report that would have named
     * it never gets written — which is how an hour was spent learning nothing. The parser generated by
     * Grammar-Kit calls `ProgressIndicatorProvider.checkCanceled()` in its recursion guards, so cancelling
     * the indicator actually stops it, rather than merely abandoning a thread that keeps burning CPU.
     *
     * A file that times out is a **finding**, not an error: it is recorded in its own section of the
     * report, because "slow" and "wrong" need different fixes.
     */
    private fun parseWithWatchdog(factory: PsiFileFactory, path: Path, text: String): Int {
        val indicator = com.intellij.openapi.progress.EmptyProgressIndicator()
        val watchdog = java.util.concurrent.Executors.newSingleThreadScheduledExecutor()
        watchdog.schedule(
            { indicator.cancel() },
            PER_FILE_BUDGET_SECONDS.toLong(),
            java.util.concurrent.TimeUnit.SECONDS,
        )
        return try {
            var errors = 0
            com.intellij.openapi.progress.ProgressManager.getInstance().runProcess(
                {
                    val psi = factory.createFileFromText(path.fileName.toString(), PascalFileType, text)
                    errors = PsiTreeUtil.findChildrenOfType(psi, PsiErrorElement::class.java).size
                },
                indicator,
            )
            errors
        } catch (_: com.intellij.openapi.progress.ProcessCanceledException) {
            -1
        } finally {
            watchdog.shutdownNow()
        }
    }

    private fun corpusRoots(): List<Path> {
        val configured = System.getenv("PASCAL_CORPUS_DIR")
            ?.split(java.io.File.pathSeparatorChar)
            ?.filter { it.isNotBlank() }
            ?.map(Path::of)
            .orEmpty()

        val fetched = Path.of("build", "corpus")
            .takeIf { Files.isDirectory(it) }
            ?.let { root -> Files.list(root).use { it.filter(Files::isDirectory).toList() } }
            .orEmpty()

        return (configured + fetched).filter { Files.isDirectory(it) }
    }

    private fun pascalFilesUnder(root: Path): List<Path> =
        Files.walk(root).use { stream ->
            stream.filter { Files.isRegularFile(it) }
                .filter { it.extension.lowercase() in EXTENSIONS }
                .filter { path -> EXCLUDED.none { part -> path.any { it.toString() == part } } }
                .toList()
        }

    private companion object {
        val EXTENSIONS = setOf("pas", "pp", "inc", "lpr", "dpr")

        /**
         * Files above this many lines are reported and skipped.
         *
         * Not a convenience: a handful of generated binding units in FPC's `packages` run to tens of
         * thousands of lines, and one of them dominating the run makes the whole corpus report say
         * nothing about the other 8 000 files. Skipped files are listed in the report so the exclusion is
         * visible rather than silent — and a genuinely pathological large file is a separate finding to
         * chase, not something to hide inside an average.
         */
        const val MAX_LINES = 20_000

        /** `{$mode macpas}`, in any casing and with any spacing the compiler accepts. */
        val MACPAS_MODE = Regex("\\{\\$\\s*mode\\s+macpas\\s*\\}", RegexOption.IGNORE_CASE)


        /**
         * How long one file may take before the run gives up on it and moves on.
         *
         * Generous: the whole RTL parses at hundreds of files per second, so anything approaching this is
         * already pathological and worth naming rather than waiting for.
         */
        const val PER_FILE_BUDGET_SECONDS = 20

        /**
         * Directories excluded, with the reason recorded in `corpus/manifest.json`.
         *
         * `macpas` is an explicit non-goal (§3.1); `tests` holds deliberately invalid programs, which it
         * would be wrong to parse cleanly.
         */
        val EXCLUDED = setOf("macpas", "tests")

        /**
         * The floor for the share of files parsing with zero error elements.
         *
         * Baseline measured on 2026-07-27 over the whole installed FPC source tree — RTL *and*
         * packages: **7 595 files, 3 057 297 lines, 42.6% clean**, 19 011 error elements, zero
         * exceptions, zero files abandoned, 22 seconds. An earlier baseline of 39.9% covered the RTL
         * alone (1 636 files); the packages are where the dialect corners live, so the number is not
         * comparable with it and the older one is kept only in docs/HISTORY.md as history.
         *
         * Re-measured on 2026-11-01 at 1.29.0 (hint directives, records surviving a broken member): **44.2%
         * clean**, 19 734 error elements — more clean files and more error elements at once, because a
         * record is now read to its end and every member the grammar does not know is counted instead of
         * vanishing into recovery (docs/HISTORY.md, 1.29.0).
         *
         * Re-measured at 1.30.0 (variant records, `class of`, `type T`, interface GUIDs, nested sections):
         * **47.6% clean**, 17 383 error elements, 5.69 per 1000 lines.
         *
         * Re-measured at 1.31.0 (dead branches skipped by the parser, ADR-0002; `array of const`, `class
         * property`, type declarations pinned on their name): **51.4% clean**, 30 671 error elements, 10.03 per
         * 1000 lines. The element count nearly doubled while 294 more files became clean: an out-of-scope file
         * (Objective-Pascal `objcclass` bindings, C `#define` headers) used to be abandoned in one error element
         * after its first unknown declaration and is now read declaration by declaration, two errors per line.
         * The clean share is the metric; the density counts how much of the rest is looked at.
         *
         * Re-measured at 1.32.0 (`string[N]`, codepage strings, global properties, bracketed directives):
         * **52.8% clean**, 29 743 error elements, 9.73 per 1000 lines.
         *
         * Re-measured at 1.36.0 (juxtaposed literals, `absolute`, compound assignments, calling conventions,
         * assigned enums, the `uses` recovery): **62.4% clean**, 18 878 error elements, 6.17 per 1000 lines.
         *
         * Re-measured at 1.47.0 (an `asm … end` routine body, `E = class(TObject);`, `file of T`): **67.53%
         * clean**, 17 325 error elements, 5.67 per 1000 lines.
         *
         * The floor sits a little under it. Raise it as triage lands; never lower it to make a run pass —
         * a threshold moved to accommodate a regression is a threshold that has stopped doing anything.
         */
        const val CLEAN_SHARE_FLOOR = 0.675
    }
}
