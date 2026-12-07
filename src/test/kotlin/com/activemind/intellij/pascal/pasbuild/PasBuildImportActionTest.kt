package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The action as the platform sees it, and the plan as the action computes it for the project's target.
 *
 * The object is obtained from [ActionManager]: a registration without its `action.<id>.text` is dropped
 * from every menu in silence, and a test that constructs the class by hand would never notice (1.20.1).
 */
class PasBuildImportActionTest : BasePlatformTestCase() {

    override fun setUp() {
        super.setUp()
        pinTarget("linux")
    }

    override fun tearDown() {
        try {
            pinTarget("")
        } catch (e: Throwable) {
            addSuppressedException(e)
        } finally {
            super.tearDown()
        }
    }

    private fun pinTarget(os: String) {
        val state = PascalToolchainSettings.getInstance(project).state
        state.targetOs = os
        state.targetCpu = if (os.isEmpty()) "" else "x86_64"
        PascalDefinesSettings.getInstance(project).configurationChanged()
    }

    fun testTheActionIsRegisteredWithItsText() {
        val action = ActionManager.getInstance().getAction(PasBuildImportAction.ID)

        assertNotNull("not registered, or dropped for a missing bundle key", action)
        assertInstanceOf(action, PasBuildImportAction::class.java)
        assertTrue(action.templatePresentation.text.orEmpty().contains("PasBuild"))
    }

    fun testConditionalPathsAreJudgedForTheConfiguredTarget() {
        val root = myFixture.addFileToProject(
            "lib/project.xml",
            """
            <project><name>lib</name><build><packaging>library</packaging>
              <unitPaths>
                <path condition="UNIX">core/x11</path>
                <path condition="LINUX">core/linux</path>
                <path condition="WINDOWS">core/gdi</path>
              </unitPaths></build></project>
            """.trimIndent(),
        ).virtualFile
        val reactor = PasBuildProjectService.getInstance(project).reactor(root)!!

        val onLinux = PasBuildImportAction.planFor(project, reactor, emptyList())
        assertEquals(onLinux.warnings.toString(), 1, onLinux.warnings.size)
        assertTrue(onLinux.warnings.single(), onLinux.warnings.single().contains("WINDOWS"))

        pinTarget("win64")
        val onWindows = PasBuildImportAction.planFor(project, reactor, emptyList())
        assertEquals(onWindows.warnings.toString(), 2, onWindows.warnings.size)
        assertTrue(onWindows.warnings.none { it.contains("WINDOWS") })
    }

    fun testTheExecutableFollowsTheTarget() {
        val root = myFixture.addFileToProject(
            "app/project.xml",
            "<project><name>app</name><build><mainSource>App.pas</mainSource></build></project>",
        ).virtualFile
        val reactor = PasBuildProjectService.getInstance(project).reactor(root)!!

        assertTrue(PasBuildImportAction.planFor(project, reactor, emptyList()).executable.toString().endsWith("target/app"))
        pinTarget("win64")
        assertTrue(PasBuildImportAction.planFor(project, reactor, emptyList()).executable.toString().endsWith("app.exe"))
    }
}
