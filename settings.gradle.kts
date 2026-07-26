// Milestone 0 bootstrap. Verified against IntelliJ Platform Gradle Plugin 2.18.1
// (see docs/VERIFICATION.md). Build/validate on a local machine with IntelliJ IDEA
// 2026.2 available — this settings file resolves platform artifacts from *.jetbrains.com.
import org.gradle.api.initialization.resolve.RepositoriesMode
import org.jetbrains.intellij.platform.gradle.extensions.intellijPlatform

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }

    plugins {
        id("org.jetbrains.kotlin.jvm") version "2.4.10"
        id("org.jetbrains.intellij.platform") version "2.18.1"
        id("org.jetbrains.intellij.platform.grammarkit") version "2.18.1"
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
    id("org.jetbrains.intellij.platform.settings") version "2.18.1"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)

    repositories {
        mavenCentral()

        intellijPlatform {
            defaultRepositories()
        }
    }
}

rootProject.name = "object-pascal-intellij"
