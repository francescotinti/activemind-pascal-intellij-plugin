package com.activemind.intellij.pascal.project

import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.module.Module
import com.intellij.openapi.module.ModuleManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ModuleRootModificationUtil
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VfsUtil
import java.nio.file.Path

private val LOG = logger<PascalProjectModule>()

/**
 * Gives a Pascal project a module, and its sources a source root.
 *
 * Without one there is no content root; without a content root the IDE indexes nothing, and every
 * feature that crosses a file boundary goes quiet while every single-file feature keeps working. That
 * combination is almost impossible to read from the outside: completion inside the unit declaring a
 * type works, the same completion from the program that imports it does not, and nothing anywhere says
 * why. A project created by the wizard had exactly this shape.
 *
 * The module type is the platform's generic one. Object Pascal is not a JVM language, so a Java module
 * would drag in a JDK requirement and a compiler output layout that mean nothing here.
 */
object PascalProjectModule {

    private const val GENERIC_MODULE_TYPE = "WEB_MODULE"

    /**
     * Creates the module if the project has none, and returns it.
     *
     * Idempotent: a project that already has modules is left exactly as it is, because the user may
     * have arranged them deliberately and a wizard has no business overruling that.
     */
    fun ensureExists(project: Project, root: Path, sourceDirectory: Path?): Module? {
        val manager = ModuleManager.getInstance(project)
        manager.modules.firstOrNull()?.let { return it }

        return try {
            WriteAction.computeAndWait<Module?, RuntimeException> {
                create(manager, project, root, sourceDirectory)
            }
        } catch (e: Exception) {
            // A project without a module is degraded, not broken: the files are still editable, and a
            // wizard that failed loudly here would lose the sources it has already written.
            LOG.warn("could not create a module for the Pascal project in $root", e)
            null
        }
    }

    private fun create(
        manager: ModuleManager,
        project: Project,
        root: Path,
        sourceDirectory: Path?,
    ): Module? {
        val name = project.name.ifBlank { root.fileName?.toString() ?: return null }
        val module = manager.newModule(root.resolve("$name.iml"), GENERIC_MODULE_TYPE)

        val contentRoot = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(root) ?: return module
        ModuleRootModificationUtil.updateModel(module) { model ->
            val entry = model.addContentEntry(contentRoot)

            // The source directory is marked as such so the IDE treats it as code rather than as
            // incidental files, and so the unit search path the settings describe and the roots the
            // IDE indexes are the same set.
            val sources = sourceDirectory
                ?.let { LocalFileSystem.getInstance().refreshAndFindFileByNioFile(it) }
                ?.takeIf { VfsUtil.isAncestor(contentRoot, it, false) }
            if (sources != null) entry.addSourceFolder(sources, false)
        }
        return module
    }
}
