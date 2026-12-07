// Milestone 0 build. The GrammarKit generators are intentionally NOT wired yet:
// they are activated in Task 4/5 once Pascal.flex and Pascal.bnf exist
// (see CLAUDE.md §6.3.1 and docs/GRAMMAR-DESIGN.md). At that point note that
// `pathToParser`/`pathToPsiRoot` are CURRENT (not legacy); the legacy props are
// `targetOutputDir`/`targetFile` (docs/VERIFICATION.md §3).
//
// Verified DSL (docs/VERIFICATION.md §2): `intellijIdea(...)` is the preferred
// dependency helper after the 2026 IDEA unification.
// Imported rather than fully qualified: inside a Gradle Kotlin DSL script `java` resolves to the Java
// plugin's extension, so `java.net.URI` does not mean what it looks like.
import java.net.URI
import java.security.MessageDigest
import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType
import org.jetbrains.intellij.platform.gradle.TestFrameworkType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
    id("org.jetbrains.intellij.platform")
    id("org.jetbrains.intellij.platform.grammarkit")
}

group = providers.gradleProperty("pluginGroup").get()
version = providers.gradleProperty("pluginVersion").get()

val platformVersion = providers.gradleProperty("platformVersion")
val platformVerifyVersions = providers.gradleProperty("platformVerifyVersions").map { it.split(',').map(String::trim).filter(String::isNotEmpty) }
val pluginId = providers.gradleProperty("pluginId")
val pluginName = providers.gradleProperty("pluginName")
val pluginVendor = providers.gradleProperty("pluginVendor")
val pluginVendorEmail = providers.gradleProperty("pluginVendorEmail")
val pluginVendorUrl = providers.gradleProperty("pluginVendorUrl")
val pluginSinceBuild = providers.gradleProperty("pluginSinceBuild")

dependencies {
    intellijPlatform {
        intellijIdea(platformVersion)
        testFramework(TestFrameworkType.Platform)

        // Compile-only in effect: the descriptor declares this dependency `optional`, so the plugin
        // loads and behaves exactly as before wherever Diagrams is absent or unlicensed, and only the
        // class diagram disappears. The bundled plugin itself depends on `com.intellij.modules.jetbrains`,
        // not on `modules.ultimate` — it is its own Java/Maven/Gradle content modules that require
        // Ultimate, and none of them is used here.
        bundledPlugin("com.intellij.diagram")
    }

    testImplementation("junit:junit:4.13.2")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

kotlin {
    jvmToolchain(25)

    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_25)
    }
}

intellijPlatform {
    pluginConfiguration {
        id = pluginId
        name = pluginName
        version = providers.gradleProperty("pluginVersion")

        ideaVersion {
            sinceBuild = pluginSinceBuild
            untilBuild = provider { null }
        }

        vendor {
            name = pluginVendor
            email = pluginVendorEmail
            url = pluginVendorUrl
        }

        // The "What's new" tab, taken from the changelog rather than maintained twice. A release whose
        // notes were written by hand into the descriptor is a release whose notes eventually disagree
        // with the changelog, and the Marketplace shows the one nobody reviewed.
        changeNotes = providers.provider { latestChangeNotes() }
    }

    // Both read their credentials from the environment and do nothing without them, so an ordinary
    // build neither signs nor publishes and neither task has to be conditionally registered.
    signing {
        certificateChain = providers.environmentVariable("CERTIFICATE_CHAIN")
        privateKey = providers.environmentVariable("PRIVATE_KEY")
        password = providers.environmentVariable("PRIVATE_KEY_PASSWORD")
    }

    publishing {
        token = providers.environmentVariable("PUBLISH_TOKEN")
    }

    pluginVerification {
        // Every IDE the plugin runs on, not just the compile target: `until-build` is unspecified, so
        // a single-build matrix would let the plugin promise what nothing checks. The 2026.3 entry is
        // what found the paint-time lock prohibition only an installed IDE had shown before (1.44.1).
        ides {
            create(IntelliJPlatformType.IntellijIdea, platformVersion)
            platformVerifyVersions.get().forEach { create(IntelliJPlatformType.IntellijIdea, it) }
        }
    }
}

// Generated lexer/parser sources live under build/ and are never versioned (docs/REPOSITORY.md §5.1).
// The two generator roots stay separate so cleaning one cannot delete the other's output.
sourceSets {
    main {
        java {
            srcDir(tasks.generateLexer.flatMap { it.targetRootOutputDir })
            srcDir(tasks.generateParser.flatMap { it.targetRootOutputDir })
        }
    }
}

tasks {
    generateLexer {
        sourceFile.set(file("src/main/grammar/Pascal.flex"))
        // pathToClass must be set explicitly: without it the task cannot declare its output
        // precisely, reports UP-TO-DATE after a clean, and leaves compilation without sources.
        targetRootOutputDir.set(layout.buildDirectory.dir("generated/sources/grammarkit-lexer/java/main"))
        pathToClass.set("com/activemind/intellij/pascal/lexer/PascalLexer.java")
        purgeOldFiles.set(true)
        mustRunAfter(clean)
    }

    generateParser {
        sourceFile.set(file("src/main/grammar/Pascal.bnf"))
        targetRootOutputDir.set(layout.buildDirectory.dir("generated/sources/grammarkit-parser/java/main"))
        pathToParser.set("com/activemind/intellij/pascal/parser/PascalParser.java")
        pathToPsiRoot.set("com/activemind/intellij/pascal/psi")
        purgeOldFiles.set(true)
        mustRunAfter(clean)
    }

    compileJava {
        dependsOn(generateLexer, generateParser)
    }

    compileKotlin {
        dependsOn(generateLexer, generateParser)
    }

    test {
        useJUnit()
        // The grammar is an input, so a change to it alone still re-runs the suite. Without this the
        // one test that guards against a grammar change outrunning the stub version — the failure that
        // silently corrupts every persisted stub tree — is reported UP-TO-DATE and never runs.
        inputs.file("src/main/grammar/Pascal.bnf")
            .withPathSensitivity(org.gradle.api.tasks.PathSensitivity.RELATIVE)
        // The fpc integration tests opt IN through this variable, so the ordinary suite never depends on
        // a compiler being installed (CLAUDE.md §22.4).
        System.getenv("FPC_EXECUTABLE")?.let { environment("FPC_EXECUTABLE", it) }
        System.getenv("GDB_EXECUTABLE")?.let { environment("GDB_EXECUTABLE", it) }
        System.getenv("PASBUILD_EXECUTABLE")?.let { environment("PASBUILD_EXECUTABLE", it) }
        System.getenv("BLAISE_EXECUTABLE")?.let { environment("BLAISE_EXECUTABLE", it) }
    }
}

/**
 * Differential tests against a real Free Pascal compiler, and the debugger's engine against a real gdb
 * (CLAUDE.md §22.4; 1.37.0).
 *
 * Named by the specification, and separate from `test` on purpose: `test` must stay runnable with no
 * toolchain present. Without FPC_EXECUTABLE (and, for the gdb tests, GDB_EXECUTABLE) the tests it runs
 * skip themselves, so the task is safe to invoke unconditionally. One task for both because the gdb tests
 * need fpc anyway and have the same stock-JVM requirement.
 *
 *     FPC_EXECUTABLE="$(command -v fpc)" GDB_EXECUTABLE="$(command -v gdb)" ./gradlew fpcIntegrationTest
 */
tasks.register<Test>("fpcIntegrationTest") {
    group = "verification"
    description = "Runs the Free Pascal and GDB integration tests (require FPC_EXECUTABLE, GDB_EXECUTABLE)."

    // The CLASSPATH is taken from `test`, because the IntelliJ Platform plugin puts the platform jars and
    // the Kotlin stdlib there (this project does not bundle its own, §2.2) — building one from
    // `sourceSets` alone dies with NoClassDefFoundError on kotlin/Pair.
    //
    // Its system properties and JVM arguments are deliberately NOT copied. They install the platform's
    // own class loader, which only works together with the rest of the test harness; taking half of it
    // makes the JVM fail to start. These tests are plain JUnit — they use platform *classes* such as
    // GeneralCommandLine, not the platform *runtime* — so a stock JVM is exactly right.
    val configuredTest = tasks.test.get()
    testClassesDirs = configuredTest.testClassesDirs
    // The project's own classes are added explicitly: the IntelliJ Platform plugin rewrites `test`'s
    // classpath while the build runs, so copying it during configuration captures a version that has the
    // platform jars but not `build/classes`. Without this the run dies with NoClassDefFoundError on the
    // plugin's own types, which reads like a missing dependency and is really a missing output.
    // The project's own classes come FIRST. The classpath captured from `test` at configuration time still
    // lists `build/instrumented/instrumentCode` and the instrumented jar ahead of `build/classes`, and what
    // sits there is the previous build's output: with it in front, a recompiled class was invisible to these
    // tests, which read as a stale incremental compile (`NoSuchMethodError`, a `-gdb-set` that never reached
    // gdb — 1.37.0/1.38.0, TROUBLESHOOTING §28.14). `test` itself is rewritten by the platform plugin while
    // the build runs and does not have the problem.
    classpath = sourceSets.main.get().output +
        sourceSets.test.get().output +
        configuredTest.classpath
    dependsOn(tasks.named("testClasses"))
    useJUnit()
    filter {
        includeTestsMatching("*PascalFpcIntegrationTest*")
        includeTestsMatching("*PascalGdbIntegrationTest*")
        includeTestsMatching("*PasBuildIntegrationTest*")
        includeTestsMatching("*BlaiseIntegrationTest*")
    }

    System.getenv("FPC_EXECUTABLE")?.let { environment("FPC_EXECUTABLE", it) }
    System.getenv("GDB_EXECUTABLE")?.let { environment("GDB_EXECUTABLE", it) }
    // PasBuild (ADR-0004) drives the fpc found on the PATH; it opts in on its own variable.
    System.getenv("PASBUILD_EXECUTABLE")?.let { environment("PASBUILD_EXECUTABLE", it) }
    // Blaise (ADR-0004) needs nothing else: its RTL and standard library sit beside the binary.
    System.getenv("BLAISE_EXECUTABLE")?.let { environment("BLAISE_EXECUTABLE", it) }

    // Always re-run: the result depends on which compiler is installed, which Gradle cannot see.
    outputs.upToDateWhen { false }
}

/**
 * Fetches the external corpus described by `corpus/manifest.json` (CLAUDE.md §18.5).
 *
 * Archives land under `build/corpus/` and are never committed: they are large and carry their own
 * licences. A developer machine with `fpc-src` installed needs none of this — point
 * `PASCAL_CORPUS_DIR` at the installed sources instead, which is both faster and matches the compiler
 * actually in use.
 *
 * The sha256 of each archive is written beside it on first fetch and verified on every fetch after, so a
 * pinned tag that silently changes content is caught rather than trusted.
 */
tasks.register("fetchCorpus") {
    group = "verification"
    description = "Downloads the pinned Pascal corpus archives into build/corpus (see corpus/manifest.json)."

    val manifest = layout.projectDirectory.file("corpus/manifest.json")
    val target = layout.buildDirectory.dir("corpus")
    inputs.file(manifest)
    outputs.dir(target)

    doLast {
        val json = groovy.json.JsonSlurper().parse(manifest.asFile) as Map<*, *>
        @Suppress("UNCHECKED_CAST")
        val sources = json["downloadableSources"] as List<Map<String, Any?>>
        val root = target.get().asFile.apply { mkdirs() }

        sources.forEach { source ->
            val name = source["name"] as String
            val url = source["url"] as String
            val archive = File(root, "$name.tar.gz")
            val digestFile = File(root, "$name.sha256")
            val extracted = File(root, name)

            if (!archive.exists()) {
                logger.lifecycle("fetchCorpus: downloading $name from $url")
                URI(url).toURL().openStream().use { input ->
                    archive.outputStream().use { output -> input.copyTo(output) }
                }
            }

            val digest = MessageDigest.getInstance("SHA-256")
                .digest(archive.readBytes())
                .joinToString("") { "%02x".format(it) }

            if (digestFile.exists()) {
                val recorded = digestFile.readText().trim()
                require(recorded == digest) {
                    "corpus archive $name changed content under a pinned tag: expected $recorded, got $digest"
                }
            } else {
                digestFile.writeText(digest)
                logger.lifecycle("fetchCorpus: recorded sha256 for $name = $digest")
            }

            if (!extracted.exists()) {
                extracted.mkdirs()
                // --strip-components=1 drops the archive's own top-level directory, so the scan paths in
                // the manifest are relative to the source tree rather than to an accident of packaging.
                providers.exec {
                    commandLine("tar", "-xzf", archive.absolutePath, "-C", extracted.absolutePath,
                        "--strip-components=1")
                }.result.get()
                logger.lifecycle("fetchCorpus: extracted $name")
            }
        }
    }
}

/**
 * Runs the parser over a real Pascal corpus (CLAUDE.md §18.5).
 *
 * Separate from `test` for the same reason as `fpcIntegrationTest`: the ordinary suite must not depend on
 * a corpus being present. Without one the test reports that and returns, so the task is safe to invoke
 * unconditionally.
 *
 *     PASCAL_CORPUS_DIR=/usr/share/fpcsrc ./gradlew corpusTest
 */
tasks.register<Test>("corpusTest") {
    group = "verification"
    description = "Parses an external Pascal corpus, asserting no failures (requires PASCAL_CORPUS_DIR or fetchCorpus)."

    // This test DOES need the platform fixture, so it takes the whole harness from `test` — and the whole
    // harness means `jvmArgumentProviders` too, not just `jvmArgs`. The platform's `--add-opens` live in
    // the providers, while `systemProperties` installs its custom class loader; supplying the second
    // without the first makes the JVM fail to start outright, before any test runs.
    val configuredTest = tasks.test.get()
    testClassesDirs = configuredTest.testClassesDirs
    // Own classes first, for the reason given on `fpcIntegrationTest`.
    classpath = sourceSets.main.get().output + sourceSets.test.get().output + configuredTest.classpath
    jvmArgs = configuredTest.jvmArgs
    systemProperties = configuredTest.systemProperties
    // The platform's `--add-opens` live in the argument PROVIDERS, not in `jvmArgs`. Supplying the
    // system properties (which install its class loader) without them makes the JVM fail to start
    // before any test runs — "Error occurred during initialization of VM".
    jvmArgumentProviders.addAll(configuredTest.jvmArgumentProviders)

    useJUnit()
    filter { includeTestsMatching("*PascalCorpusTest*") }

    // Thousands of PSI trees in one JVM; the default heap is not enough.
    maxHeapSize = "4g"
    testLogging { showStandardStreams = true }

    System.getenv("PASCAL_CORPUS_DIR")?.let { environment("PASCAL_CORPUS_DIR", it) }
    // Which compiler's dialect the corpus is read in (ADR-0005): `blaise` for Blaise's own sources.
    System.getenv("PASCAL_CORPUS_COMPILER")?.let { environment("PASCAL_CORPUS_COMPILER", it) }
    // Lifts the size limit for one run, to read the files the report lists as SKIP (a compiler's own
    // code generators run to 30 000 lines).
    System.getenv("PASCAL_CORPUS_MAX_LINES")?.let { environment("PASCAL_CORPUS_MAX_LINES", it) }

    // The result depends on which corpus is present, which Gradle cannot see.
    outputs.upToDateWhen { false }

    // Scoped to THIS task, and annotated, as §6.2 requires of any configuration-cache workaround.
    // The cause is the line above that copies the platform's `jvmArgumentProviders`: those providers hold
    // references the cache cannot serialize. The alternative — rebuilding the platform test harness by
    // hand — is exactly what made the JVM fail to start when it was attempted, and this task is a
    // diagnostic run that nobody invokes in a loop, so the cache buys it nothing.
    notCompatibleWithConfigurationCache(
        "copies the IntelliJ Platform test harness's JVM argument providers, which are not cacheable"
    )
}

/**
 * The most recent release section of `CHANGELOG.md`, as the HTML the Marketplace expects.
 *
 * A deliberately small transform over the handful of constructs the changelog actually uses — headings
 * become paragraphs, bullets become list items, `**bold**` and `` `code` `` become tags. Anything more
 * would be a Markdown renderer, and a Markdown renderer in a build script is a dependency and a source
 * of surprises for a page nobody proof-reads.
 */
fun latestChangeNotes(): String {
    val changelog = layout.projectDirectory.file("CHANGELOG.md").asFile
    if (!changelog.exists()) return ""

    val lines = changelog.readLines()
    val start = lines.indexOfFirst { it.startsWith("## [") }
    if (start < 0) return ""
    val end = lines.drop(start + 1).indexOfFirst { it.startsWith("## [") }
        .let { if (it < 0) lines.size else start + 1 + it }

    val html = StringBuilder()
    var inList = false
    lines.subList(start, end).forEach { raw ->
        val line = raw.trim()
        when {
            line.isEmpty() -> Unit
            line.startsWith("## ") -> html.append("<p><b>").append(inline(line.removePrefix("## "))).append("</b></p>")
            line.startsWith("### ") -> {
                if (inList) { html.append("</ul>"); inList = false }
                html.append("<p><b>").append(inline(line.removePrefix("### "))).append("</b></p>")
            }
            line.startsWith("- ") -> {
                if (!inList) { html.append("<ul>"); inList = true }
                html.append("<li>").append(inline(line.removePrefix("- "))).append("</li>")
            }
            // A wrapped continuation of the bullet above it.
            inList -> html.setLength(html.length - "</li>".length).also {
                html.append(' ').append(inline(line)).append("</li>")
            }
            else -> html.append("<p>").append(inline(line)).append("</p>")
        }
    }
    if (inList) html.append("</ul>")
    return html.toString()
}

/** Inline markdown, and only the three spellings the changelog uses. */
fun inline(text: String): String = text
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace(Regex("""\*\*(.+?)\*\*"""), "<b>$1</b>")
    .replace(Regex("""`(.+?)`"""), "<code>$1</code>")
