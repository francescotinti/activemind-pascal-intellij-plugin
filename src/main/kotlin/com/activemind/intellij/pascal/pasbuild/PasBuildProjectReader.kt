package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.util.PascalSafeXml
import org.w3c.dom.Element

/**
 * Reads a PasBuild `project.xml` into [PasBuildProject]. Read-only, and no process is involved: this is
 * what the plugin knows about a PasBuild project before — or without — `pasbuild resolve` (ADR-0004).
 *
 * The element names are the ones PasBuild 1.11.1 parses (`PasBuild.Config.pas`) and documents in its
 * configuration reference. A malformed or hostile file yields `null`, and so does an XML file whose root
 * is not `<project>` or that carries none of PasBuild's own elements: `project.xml` is a common name, and
 * claiming somebody else's file would offer an import that makes no sense. A file that merely omits
 * things reads with those things missing, because a file in the middle of an edit is normal.
 */
object PasBuildProjectReader {

    fun read(xml: String): PasBuildProject? {
        val root = PascalSafeXml.parse(xml) ?: return null
        if (root.tagName != "project") return null
        if (MARKERS.none { root.child(it) != null }) return null

        val build = root.child("build")
        val test = root.child("test")
        return PasBuildProject(
            name = root.text("name"),
            version = root.text("version"),
            declaredType = build?.text("packaging") ?: build?.text("projectType"),
            mainSource = build?.text("mainSource"),
            declaredExecutableName = build?.text("executableName"),
            declaredSourceDirectory = build?.text("sourceDirectory"),
            // Under <test>, not <build>: there `pasbuild resolve` 1.11.1 ignores it.
            declaredTestSourceDirectory = test?.text("testSourceDirectory"),
            declaredOutputDirectory = build?.text("outputDirectory"),
            manualUnitPaths = build?.text("manualUnitPaths").isTrue(),
            unitPaths = paths(build?.child("unitPaths")),
            includePaths = paths(build?.child("includePaths")),
            defines = build?.child("defines").texts("define"),
            compilerOptions = build?.child("compilerOptions").texts("option"),
            compilers = root.child("compilers")?.children("compiler").orEmpty().mapNotNull { compiler ->
                val name = compiler.text("name") ?: return@mapNotNull null
                PasBuildCompiler(name, compiler.text("minimumVersion"))
            },
            profiles = root.child("profiles")?.children("profile").orEmpty().mapNotNull { profile ->
                val id = profile.text("id") ?: return@mapNotNull null
                PasBuildProfile(
                    id = id,
                    defines = profile.child("defines").texts("define"),
                    compilerOptions = profile.child("compilerOptions").texts("option"),
                )
            },
            modules = root.child("modules").texts("module"),
            moduleDependencies = root.child("moduleDependencies").texts("module"),
            dependencies = root.child("dependencies")?.children("dependency").orEmpty().mapNotNull { dependency ->
                val name = dependency.text("name") ?: return@mapNotNull null
                PasBuildDependency(name, dependency.text("version"))
            },
            testSource = test?.text("testSource"),
        )
    }

    /** At least one of these is in every PasBuild file; none of them is a root child of a Maven 1 `project.xml`'s core. */
    private val MARKERS = listOf("build", "modules", "compilers", "moduleDependencies", "profiles", "test")

    private fun paths(container: Element?): List<PasBuildPath> =
        container?.children("path").orEmpty().mapNotNull { element ->
            val path = PascalSafeXml.textOf(element) ?: return@mapNotNull null
            PasBuildPath(path, element.getAttribute("condition").trim().ifEmpty { null })
        }

    private fun Element.child(name: String): Element? = PascalSafeXml.childOf(this, name)

    private fun Element.children(name: String): List<Element> = PascalSafeXml.childrenOf(this, name)

    private fun Element.text(name: String): String? = PascalSafeXml.textOf(child(name))

    private fun Element?.texts(name: String): List<String> =
        this?.children(name).orEmpty().mapNotNull { PascalSafeXml.textOf(it) }

    /** PasBuild accepts `true` and `yes`, in any case. */
    private fun String?.isTrue(): Boolean = equals("true", ignoreCase = true) || equals("yes", ignoreCase = true)
}
