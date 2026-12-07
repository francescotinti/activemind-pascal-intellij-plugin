package com.activemind.intellij.pascal.pasbuild

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/** Discovery through the filename index, and the reactor read through the virtual file system. */
class PasBuildProjectServiceTest : BasePlatformTestCase() {

    private val service get() = PasBuildProjectService.getInstance(project)

    fun testARootIsFoundAndItsModulesAreNotRootsThemselves() {
        myFixture.addFileToProject(
            "multi/project.xml",
            "<project><name>multi</name><build><packaging>pom</packaging></build>" +
                "<modules><module>core</module><module>app</module></modules></project>",
        )
        myFixture.addFileToProject("multi/core/project.xml", "<project><name>core</name><build><packaging>library</packaging></build></project>")
        myFixture.addFileToProject("multi/app/project.xml", "<project><name>app</name><build><mainSource>App.pas</mainSource></build></project>")

        val roots = service.findRootFiles()

        assertEquals(listOf("multi"), roots.map { it.parent.name })
        val reactor = service.reactor(roots.single())
        assertNotNull(reactor)
        assertEquals(listOf("multi", "core", "app"), reactor!!.modules.map { it.project.name })
        assertTrue(reactor.problems.toString(), reactor.problems.isEmpty())
    }

    fun testAProjectXmlOfAnotherToolIsNotARoot() {
        myFixture.addFileToProject("legacy/project.xml", "<project><pomVersion>3</pomVersion><name>old</name></project>")
        myFixture.addFileToProject("broken/project.xml", "<project><build>")

        assertTrue(service.findRootFiles().isEmpty())
    }

    fun testTheFingerprintFollowsAnEditOfAnyModule() {
        val root = myFixture.addFileToProject(
            "fp/project.xml",
            "<project><build><packaging>pom</packaging></build><modules><module>a</module></modules></project>",
        ).virtualFile
        val module = myFixture.addFileToProject("fp/a/project.xml", "<project><name>a</name><build><mainSource>A.pas</mainSource></build></project>")

        val before = service.fingerprintOf(root)
        assertNotNull(before)
        assertEquals("reading twice is the same answer", before, service.fingerprintOf(root))

        myFixture.saveText(module.virtualFile, "<project><name>a</name><build><mainSource>B.pas</mainSource></build></project>")

        assertFalse("a module changed: reload is due", before == service.fingerprintOf(root))
    }
}
