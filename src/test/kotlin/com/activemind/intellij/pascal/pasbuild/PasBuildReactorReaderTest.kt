package com.activemind.intellij.pascal.pasbuild

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Path
import java.nio.file.Paths

/** A reactor is read from an in-memory map of files: nothing here touches a disk. */
class PasBuildReactorReaderTest {

    private val base: Path = Paths.get("/work/multi").toAbsolutePath()

    private fun file(relative: String): Path = base.resolve(relative).normalize()

    private fun reactor(vararg files: Pair<String, String>): PasBuildReactor? {
        val content = files.associate { (path, xml) -> file(path) to xml }
        return PasBuildReactorReader.read(file("project.xml")) { content[it] }
    }

    private fun aggregator(vararg modules: String, extra: String = ""): String =
        "<project><name>agg</name>$extra<build><packaging>pom</packaging></build>" +
            "<modules>${modules.joinToString("") { "<module>$it</module>" }}</modules></project>"

    private fun application(name: String, extra: String = ""): String =
        "<project><name>$name</name>$extra<build><mainSource>Main.pas</mainSource></build></project>"

    @Test
    fun `a single project is a reactor of one`() {
        val reactor = reactor("project.xml" to application("demo"))
        assertNotNull(reactor)
        assertEquals(listOf("demo"), reactor!!.modules.map { it.project.name })
        assertEquals(base, reactor.root.directory)
        assertEquals(file("src/main/pascal"), reactor.root.sourceDirectory)
        assertEquals(file("src/test/pascal"), reactor.root.testSourceDirectory)
        assertEquals(file("target"), reactor.root.outputDirectory)
        assertTrue(reactor.problems.isEmpty())
    }

    @Test
    fun `modules are followed in declaration order, nested aggregators included`() {
        val reactor = reactor(
            "project.xml" to aggregator("core", "apps"),
            "core/project.xml" to "<project><name>core</name><build><packaging>library</packaging></build></project>",
            "apps/project.xml" to aggregator("editor"),
            "apps/editor/project.xml" to application("editor"),
        )!!

        assertEquals(listOf("agg", "core", "agg", "editor"), reactor.modules.map { it.project.name })
        assertEquals(listOf("core", "editor"), reactor.buildable.map { it.project.name })
        assertEquals(file("apps/editor/src/main/pascal"), reactor.modules.last().sourceDirectory)
    }

    @Test
    fun `a custom source directory of dot is the module directory itself`() {
        val reactor = reactor(
            "project.xml" to
                "<project><build><mainSource>Demo.pas</mainSource><sourceDirectory>.</sourceDirectory></build></project>",
        )!!
        assertEquals(base, reactor.root.sourceDirectory)
    }

    @Test
    fun `a module without compilers inherits the aggregator's and one with its own keeps them`() {
        val fpc = "<compilers><compiler><name>fpc</name></compiler></compilers>"
        val blaise = "<compilers><compiler><name>blaise</name></compiler></compilers>"
        val reactor = reactor(
            "project.xml" to aggregator("a", "b", extra = fpc),
            "a/project.xml" to application("a"),
            "b/project.xml" to application("b", extra = blaise),
        )!!

        assertEquals(listOf("fpc"), reactor.modules[1].compilers.map { it.name })
        assertEquals("not merged with the aggregator's", listOf("blaise"), reactor.modules[2].compilers.map { it.name })
    }

    @Test
    fun `a module that cannot be read is reported and the rest is kept`() {
        val reactor = reactor(
            "project.xml" to aggregator("gone", "broken", "ok"),
            "broken/project.xml" to "<project><build>",
            "ok/project.xml" to application("ok"),
        )!!

        assertEquals(listOf("agg", "ok"), reactor.modules.map { it.project.name })
        assertEquals(
            listOf(
                PasBuildReactorProblem(PasBuildReactorProblemKind.MODULE_NOT_READABLE, file("gone/project.xml")),
                PasBuildReactorProblem(PasBuildReactorProblemKind.MODULE_NOT_READABLE, file("broken/project.xml")),
            ),
            reactor.problems,
        )
    }

    @Test
    fun `a cycle ends, and is reported`() {
        val reactor = reactor(
            "project.xml" to aggregator("a"),
            "a/project.xml" to aggregator("..", "../a"),
        )!!

        assertEquals(2, reactor.modules.size)
        assertEquals(
            listOf(PasBuildReactorProblemKind.MODULE_REPEATED, PasBuildReactorProblemKind.MODULE_REPEATED),
            reactor.problems.map { it.kind },
        )
    }

    @Test
    fun `a root that is not a PasBuild file gives nothing`() {
        assertNull(reactor("project.xml" to "<project><pomVersion>3</pomVersion></project>"))
        assertNull(reactor())
    }
}
