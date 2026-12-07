package com.activemind.intellij.pascal.project

import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.module.Module
import com.intellij.openapi.module.ModuleManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ContentEntry
import com.intellij.openapi.roots.ModifiableRootModel
import com.intellij.openapi.roots.ModuleRootModificationUtil
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VfsUtilCore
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
     * **Must run on a project that is already open.** Called from the wizard's `setupProject` it wrote
     * the `.iml` and `modules.xml` and then failed with `Cannot find module entity for ModuleId(...)`:
     * at that point the project is still being assembled and the workspace model has no entity behind
     * the module bridge, so configuring its roots throws and the module never comes alive. The wizard
     * therefore records the request and [PascalProjectModuleActivity] performs it once the project is
     * open — the same shape already used for opening the generated file.
     *
     * Idempotent: a project that already has modules is left exactly as it is, because the user may
     * have arranged them deliberately and a wizard has no business overruling that.
     */
    fun ensureExists(project: Project, root: Path, sourceDirectory: Path?): Module? {
        val manager = ModuleManager.getInstance(project)
        manager.modules.firstOrNull()?.let { return it }

        val module = try {
            val name = project.name.ifBlank { root.fileName?.toString() ?: return null }
            WriteAction.computeAndWait<Module, RuntimeException> {
                manager.newModule(root.resolve("$name.iml"), GENERIC_MODULE_TYPE)
            }
        } catch (e: Exception) {
            // A project without a module is degraded, not broken: the files are still editable, and
            // failing loudly here would lose the sources the wizard has already written.
            LOG.warn("could not create a module for the Pascal project in $root", e)
            return null
        }

        return try {
            configureRoots(module, root, sourceDirectory)
            module
        } catch (e: Exception) {
            LOG.warn("could not configure the roots of the Pascal module in $root", e)
            module
        }
    }

    /**
     * Adds the content root and marks the sources.
     *
     * A separate transaction from creating the module, and outside any write action of ours:
     * `updateModel` takes its own, and the module's entity has to be committed before its roots can be
     * described at all.
     */
    private fun configureRoots(module: Module, root: Path, sourceDirectory: Path?) {
        val fileSystem = LocalFileSystem.getInstance()
        val contentRoot = fileSystem.refreshAndFindFileByNioFile(root) ?: return

        ModuleRootModificationUtil.updateModel(module) { model ->
            val entry = model.addContentEntry(contentRoot)

            // The source directory is marked as such so the IDE treats it as code rather than as
            // incidental files, and so the unit search path the settings describe and the roots the
            // IDE indexes are the same set.
            val sources = sourceDirectory
                ?.let { fileSystem.refreshAndFindFileByNioFile(it) }
                ?.takeIf { VfsUtil.isAncestor(contentRoot, it, false) }
            if (sources != null) entry.addSourceFolder(sources, false)
        }
    }

    /**
     * Replaces the roots a build-tool import contributed last time with the ones it contributes now
     * (ADR-0004), creating the module first when the project has none.
     *
     * Only what [previous] names is ever removed: a source folder or an exclusion the user made by hand
     * is not this method's to touch, which is why the caller records what it contributed. Like
     * [ensureExists], it needs a project that is already open (0-bis 3) and takes its own write action.
     *
     * @param contentRoot the directory of the root project file; it becomes a content root when no
     *   existing one already contains it.
     */
    fun applyRoots(project: Project, contentRoot: Path, previous: PascalContributedRoots, next: PascalContributedRoots): Module? {
        val module = ensureExists(project, contentRoot, null) ?: return null
        return try {
            ModuleRootModificationUtil.updateModel(module) { model -> updateRoots(model, contentRoot, previous, next) }
            module
        } catch (e: Exception) {
            LOG.warn("could not update the roots of the Pascal module for $contentRoot", e)
            module
        }
    }

    /** The decision of [applyRoots], on a model somebody else commits: this is what the tests drive. */
    fun updateRoots(model: ModifiableRootModel, contentRoot: Path, previous: PascalContributedRoots, next: PascalContributedRoots) {
        val previousSources = (previous.sources + previous.tests).map(::urlOf).toSet()
        val previousExcluded = previous.excluded.map(::urlOf).toSet()
        for (entry in model.contentEntries) {
            entry.sourceFolders.filter { it.url in previousSources }.forEach(entry::removeSourceFolder)
            previousExcluded.forEach { entry.removeExcludeFolder(it) }
        }

        fun entryFor(path: Path): ContentEntry? {
            val url = urlOf(path)
            return model.contentEntries.firstOrNull { url == it.url || url.startsWith(it.url.trimEnd('/') + "/") }
        }

        if (entryFor(contentRoot) == null) model.addContentEntry(urlOf(contentRoot))

        fun addSource(path: Path, isTest: Boolean) {
            // A module directory named with `../` may lie outside the root: it gets a content entry of its own.
            val entry = entryFor(path) ?: model.addContentEntry(urlOf(path))
            val url = urlOf(path)
            // A folder the user already marked keeps the marking the user gave it.
            if (entry.sourceFolders.none { it.url == url }) entry.addSourceFolder(url, isTest)
        }
        next.sources.forEach { addSource(it, isTest = false) }
        next.tests.forEach { addSource(it, isTest = true) }
        // An exclusion outside every content root excludes nothing; one inside may not exist yet, which is
        // the point — `target/` is excluded before the first build puts anything in it.
        next.excluded.forEach { path -> entryFor(path)?.addExcludeFolder(urlOf(path)) }
    }

    private fun urlOf(path: Path): String = VfsUtilCore.pathToUrl(path.toAbsolutePath().normalize().toString())
}

/** The source, test and excluded directories an import added to the module, so that it can take them back. */
data class PascalContributedRoots(
    val sources: List<Path> = emptyList(),
    val tests: List<Path> = emptyList(),
    val excluded: List<Path> = emptyList(),
)
