// Milestone 0 build. The GrammarKit generators are intentionally NOT wired yet:
// they are activated in Task 4/5 once Pascal.flex and Pascal.bnf exist
// (see CLAUDE.md §6.3.1 and docs/GRAMMAR-DESIGN.md). At that point note that
// `pathToParser`/`pathToPsiRoot` are CURRENT (not legacy); the legacy props are
// `targetOutputDir`/`targetFile` (docs/VERIFICATION.md §3).
//
// Verified DSL (docs/VERIFICATION.md §2): `intellijIdea(...)` is the preferred
// dependency helper after the 2026 IDEA unification.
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
val pluginId = providers.gradleProperty("pluginId")
val pluginName = providers.gradleProperty("pluginName")
val pluginVendor = providers.gradleProperty("pluginVendor")
val pluginSinceBuild = providers.gradleProperty("pluginSinceBuild")

dependencies {
    intellijPlatform {
        intellijIdea(platformVersion)
        testFramework(TestFrameworkType.Platform)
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
        }
    }

    pluginVerification {
        ides {
            create(IntelliJPlatformType.IntellijIdea, platformVersion)
        }
    }
}

// Generated lexer/parser sources live under build/ and are never versioned (CLAUDE.md §5.1).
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
    }
}
