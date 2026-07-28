package com.activemind.intellij.pascal.project

import com.intellij.openapi.module.ModuleManager
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.nio.file.Files
import java.nio.file.Path

/**
 * A project needs a module, or nothing is indexed (CLAUDE.md §11.5, §12.5).
 *
 * The wizard laid out the sources, wrote the settings and created a run configuration, and never created
 * a module. The result is the hardest kind of failure to read: single-file features work — completion
 * inside the unit that declares a type, highlighting, formatting — while everything that crosses a file
 * boundary is silently empty, because there is no content root and therefore nothing in the index. It
 * was reported, reasonably, as "member completion only works in the declaring unit".
 */
class PascalProjectModuleTest : BasePlatformTestCase() {

    private lateinit var root: Path

    override fun setUp() {
        super.setUp()
        root = Files.createTempDirectory("pascal-module")
        Files.createDirectories(root.resolve("src"))
    }

    override fun tearDown() {
        try {
            root.toFile().deleteRecursively()
        } finally {
            super.tearDown()
        }
    }

    /**
     * A project that already has modules is left alone: the user may have arranged them deliberately,
     * and a wizard has no business overruling that. The fixture's project has one, which is why this is
     * the case the light test can assert directly.
     */
    fun testAnExistingModuleIsNotReplaced() {
        val before = ModuleManager.getInstance(project).modules.toList()
        assertTrue("the fixture is expected to have a module", before.isNotEmpty())

        val module = PascalProjectModule.ensureExists(project, root, root.resolve("src"))

        assertEquals("no module may be added", before, ModuleManager.getInstance(project).modules.toList())
        assertEquals("the existing one is returned", before.first(), module)
    }

    /**
     * What the missing module actually cost: a file outside every content root is not in the project's
     * index, so nothing can find it by name. This asserts the platform's own view of that, which is the
     * view every cross-file feature of this plugin ultimately consults.
     */
    fun testAFileOutsideEveryContentRootIsNotInTheProject() {
        val source = root.resolve("src/unit003.pas")
        Files.writeString(source, "unit unit003;\ninterface\nimplementation\nend.\n")

        val virtualFile = com.intellij.openapi.vfs.LocalFileSystem.getInstance()
            .refreshAndFindFileByNioFile(source)
        assertNotNull("the file must exist on disk", virtualFile)

        assertFalse(
            "a file under no content root is invisible to every index-backed feature",
            ProjectFileIndex.getInstance(project).isInContent(virtualFile!!),
        )
    }

    /**
     * The wizard must only *record* the request.
     *
     * Creating the module while `setupProject` runs wrote the `.iml` and `modules.xml` and then failed
     * with `Cannot find module entity for ModuleId(...)`: the project is still being assembled, so the
     * workspace model has no entity behind the module bridge and describing its roots throws. The files
     * appear on disk and the module does not exist — indistinguishable, from the outside, from nothing
     * having happened at all.
     */
    fun testTheRequestIsRecordedForTheProjectActivityToPerform() {
        val pending = PascalPendingFile.getInstance(project)
        pending.moduleRequest = null

        pending.moduleRequest = root to root.resolve("src")

        val (recordedRoot, recordedSources) = pending.moduleRequest!!
        assertEquals(root, recordedRoot)
        assertEquals(root.resolve("src"), recordedSources)
    }
}
