package com.activemind.intellij.pascal.pasbuild

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Path
import java.nio.file.Paths

/** What Run and Debug do with a PasBuild project is decided here, without a process or a platform. */
class PasBuildProgramPlannerTest {

    private val base: Path = Paths.get("/work/app").toAbsolutePath()

    private fun file(relative: String): Path = base.resolve(relative).normalize()

    private fun reactor(vararg files: Pair<String, String>): PasBuildReactor {
        val content = files.associate { (path, xml) -> file(path) to xml.trimIndent() }
        return PasBuildReactorReader.read(file("project.xml")) { content[it] } ?: error("the fixture did not read")
    }

    private fun application(profiles: String = ""): String = """
        <project><name>demo</name>
          <build><mainSource>Main.pas</mainSource><executableName>demo</executableName></build>
          <profiles>$profiles</profiles>
        </project>"""

    private val debugProfile =
        "<profile><id>debug</id><compilerOptions><option>-g</option><option>-gw3</option><option>-O-</option></compilerOptions></profile>"

    private fun decide(
        reactor: PasBuildReactor,
        mainSource: String = "src/main/pascal/Main.pas",
        imported: List<String> = emptyList(),
        debug: Boolean = false,
        profile: String = "debug",
    ) = PasBuildProgramPlanner.decide(reactor, file(mainSource), imported, debug, profile, windows = false)

    @Test
    fun `a run build compiles with the imported profiles and knows where the program will be`() {
        val decision = decide(reactor("project.xml" to application(debugProfile)), imported = listOf("release"))

        assertEquals(
            PasBuildProgramDecision.Build(file("project.xml"), listOf("release"), file("target/demo")),
            decision,
        )
    }

    @Test
    fun `a debug build adds the debug profile once`() {
        val reactor = reactor("project.xml" to application(debugProfile))

        assertEquals(listOf("debug"), (decide(reactor, debug = true) as PasBuildProgramDecision.Build).profiles)
        assertEquals(
            "already imported, under another case: not twice",
            listOf("Debug"),
            (decide(reactor, imported = listOf("Debug"), debug = true) as PasBuildProgramDecision.Build).profiles,
        )
    }

    @Test
    fun `debugging without the profile is refused, and the refusal says what to add`() {
        val decision = decide(reactor("project.xml" to application()), debug = true)

        val reason = (decision as PasBuildProgramDecision.Refuse).reason
        assertTrue(reason, reason.contains("<id>debug</id>"))
        assertTrue(reason, reason.contains("-gw3"))
    }

    @Test
    fun `a debug profile that passes no debug information is refused`() {
        val heapTraceOnly = "<profile><id>debug</id><compilerOptions><option>-gh</option><option>-O-</option></compilerOptions></profile>"

        val decision = decide(reactor("project.xml" to application(heapTraceOnly)), debug = true)

        val reason = (decision as PasBuildProgramDecision.Refuse).reason
        assertTrue(reason, reason.contains("-g"))
        assertTrue("a run build does not need it", decide(reactor("project.xml" to application(heapTraceOnly))) is PasBuildProgramDecision.Build)
    }

    @Test
    fun `a profile declared on the aggregator serves the module`() {
        val reactor = reactor(
            "project.xml" to """
                <project><build><packaging>pom</packaging></build>
                  <modules><module>core</module><module>app</module></modules>
                  <profiles>$debugProfile</profiles></project>""",
            "core/project.xml" to "<project><name>core</name><build><packaging>library</packaging></build></project>",
            "app/project.xml" to "<project><name>app</name><build><mainSource>App.pas</mainSource></build></project>",
        )

        val decision = decide(reactor, mainSource = "app/src/main/pascal/App.pas", debug = true)

        assertEquals(
            "the whole reactor is built from its root, so the library is built first",
            PasBuildProgramDecision.Build(file("project.xml"), listOf("debug"), file("app/target/app")),
            decision,
        )
    }

    @Test
    fun `a main source PasBuild does not build is refused rather than built as something else`() {
        val decision = decide(reactor("project.xml" to application()), mainSource = "src/main/pascal/Other.pas")

        val reason = (decision as PasBuildProgramDecision.Refuse).reason
        assertTrue(reason, reason.contains("Other.pas"))
    }
}
