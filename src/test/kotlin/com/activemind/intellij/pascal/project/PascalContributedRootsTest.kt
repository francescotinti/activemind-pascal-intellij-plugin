package com.activemind.intellij.pascal.project

import com.intellij.openapi.module.Module
import com.intellij.openapi.roots.ModuleRootManager
import com.intellij.openapi.roots.ModuleRootModificationUtil
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.nio.file.Files
import java.nio.file.Path

/**
 * A build-tool import marks roots and can take them back (ADR-0004).
 *
 * The light fixture's module is shared across classes, so every test removes the content entry it added.
 */
class PascalContributedRootsTest : BasePlatformTestCase() {

    private lateinit var root: Path

    override fun setUp() {
        super.setUp()
        root = Files.createTempDirectory("pascal-roots").toRealPath()
        Files.createDirectories(root.resolve("src/main/pascal"))
        Files.createDirectories(root.resolve("src/test/pascal"))
    }

    override fun tearDown() {
        try {
            val url = url(root)
            ModuleRootModificationUtil.updateModel(module) { model ->
                model.contentEntries.filter { it.url == url }.forEach(model::removeContentEntry)
            }
            root.toFile().deleteRecursively()
        } catch (e: Throwable) {
            addSuppressedException(e)
        } finally {
            super.tearDown()
        }
    }

    private fun url(path: Path): String = VfsUtilCore.pathToUrl(path.toString())

    private fun update(module: Module, previous: PascalContributedRoots, next: PascalContributedRoots) {
        ModuleRootModificationUtil.updateModel(module) { PascalProjectModule.updateRoots(it, root, previous, next) }
    }

    private fun entry() = ModuleRootManager.getInstance(module).contentEntries.single { it.url == url(root) }

    private val imported: PascalContributedRoots
        get() = PascalContributedRoots(
            sources = listOf(root.resolve("src/main/pascal")),
            tests = listOf(root.resolve("src/test/pascal")),
            excluded = listOf(root.resolve("target")),
        )

    fun testAnImportMarksSourcesTestsAndExcludesTargetBeforeItExists() {
        update(module, PascalContributedRoots(), imported)

        val folders = entry().sourceFolders.associate { it.url to it.isTestSource }
        assertEquals(
            mapOf(url(root.resolve("src/main/pascal")) to false, url(root.resolve("src/test/pascal")) to true),
            folders,
        )
        assertFalse("target/ is not on disk yet", Files.exists(root.resolve("target")))
        assertEquals(listOf(url(root.resolve("target"))), entry().excludeFolderUrls)
    }

    fun testAReloadTakesBackWhatThePreviousImportGaveAndNothingElse() {
        update(module, PascalContributedRoots(), imported)
        val manual = root.resolve("manual")
        Files.createDirectories(manual)
        ModuleRootModificationUtil.updateModel(module) { model ->
            val entry = model.contentEntries.single { it.url == url(root) }
            entry.addSourceFolder(url(manual), false)
            entry.addExcludeFolder(url(root.resolve("mine")))
        }

        val moved = PascalContributedRoots(sources = listOf(root.resolve("pascal")), excluded = listOf(root.resolve("out")))
        update(module, imported, moved)

        assertEquals(
            "the hand-made source folder stays, the imported ones are replaced",
            setOf(url(manual), url(root.resolve("pascal"))),
            entry().sourceFolders.map { it.url }.toSet(),
        )
        assertEquals(
            setOf(url(root.resolve("mine")), url(root.resolve("out"))),
            entry().excludeFolderUrls.toSet(),
        )
    }

    fun testImportingTwiceDoesNotDuplicate() {
        update(module, PascalContributedRoots(), imported)
        update(module, imported, imported)

        assertEquals(2, entry().sourceFolders.size)
        assertEquals(1, entry().excludeFolderUrls.size)
    }

    fun testAFolderTheUserAlreadyMarkedKeepsItsMarking() {
        val tests = root.resolve("src/test/pascal")
        ModuleRootModificationUtil.updateModel(module) { model ->
            model.addContentEntry(url(root)).addSourceFolder(url(tests), false)
        }

        update(module, PascalContributedRoots(), imported)

        assertFalse(
            "marked as a source by hand: the import does not turn it into a test root",
            entry().sourceFolders.single { it.url == url(tests) }.isTestSource,
        )
    }
}
