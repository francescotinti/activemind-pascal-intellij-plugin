package com.activemind.intellij.pascal.toolchain

import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.util.ui.UIUtil

/**
 * Settings | Tools | Free Pascal (CLAUDE.md §15.4).
 *
 * "Test toolchain" must test what is *in the field*. The UI DSL only writes a bound property back when
 * the panel is applied, so reading the property instead of the component means the button reports on the
 * previously saved path — and on a fresh install that is the empty string, which came out as
 * "Not a usable Free Pascal compiler: " with nothing after the colon.
 */
class PascalToolchainConfigurableTest : BasePlatformTestCase() {

    override fun tearDown() {
        try {
            val state = PascalToolchainSettings.getInstance(project).state
            state.defines = mutableListOf()
            state.targetOs = ""
            state.targetCpu = ""
            state.compilerKind = PascalCompilerKind.FPC.name
            state.blaiseExecutablePath = ""
            com.activemind.intellij.pascal.project.PascalLibraryRoots.getInstance(project).refresh()
            com.activemind.intellij.pascal.project.PascalDefinesSettings.getInstance(project).configurationChanged()
        } finally {
            super.tearDown()
        }
    }

    private fun configurableWithField(): Pair<PascalToolchainConfigurable, TextFieldWithBrowseButton> {
        val configurable = PascalToolchainConfigurable(project)
        val panel = configurable.createPanel()
        val field = UIUtil.findComponentOfType(panel, TextFieldWithBrowseButton::class.java)
            ?: error("the executable field is not on the panel")
        return configurable to field
    }

    fun testTheProbeUsesWhatWasTypedRatherThanWhatWasSaved() {
        val (configurable, field) = configurableWithField()

        field.text = "/usr/bin/fpc"

        assertEquals(
            "the button must test the path in front of the user, not the one last applied",
            "/usr/bin/fpc",
            configurable.candidatePath(),
        )
    }

    fun testSurroundingSpaceIsIgnored() {
        val (configurable, field) = configurableWithField()
        field.text = "  /usr/bin/fpc  "
        assertEquals("/usr/bin/fpc", configurable.candidatePath())
    }

    /**
     * Without `createPanel()` the bound fields are not written back on apply, so the properties can be set
     * directly: what is under test is what `apply()` does with them, not the UI DSL's binding.
     */
    fun testApplyWritesDefinesAndTargetAndAnnouncesTheChange() {
        val configurable = PascalToolchainConfigurable(project)
        val defines = com.activemind.intellij.pascal.project.PascalDefinesSettings.getInstance(project)
        val before = defines.tracker.modificationCount

        configurable.defines = "DEBUG, USE_X;WITH_SPACES  TWICE DEBUG"
        configurable.targetOs = "win64"
        configurable.targetCpu = "i386"
        configurable.apply()

        val state = PascalToolchainSettings.getInstance(project).state
        assertEquals(listOf("DEBUG", "USE_X", "WITH_SPACES", "TWICE"), state.defines)
        assertEquals("win64", state.targetOs)
        assertEquals("i386", state.targetCpu)
        assertTrue("the conditional configuration must hear about it", defines.tracker.modificationCount > before)

        val unchanged = defines.tracker.modificationCount
        configurable.apply()
        assertEquals("applying the same values again announces nothing", unchanged, defines.tracker.modificationCount)
    }

    /** The debugger reads this path (1.37.0); a page that shows it but does not save it would debug with the wrong gdb. */
    fun testApplyWritesTheGdbPathAndResetReadsItBack() {
        val settings = PascalToolchainSettings.getInstance(project)
        val configurable = PascalToolchainConfigurable(project)
        try {
            configurable.gdbPath = "  /opt/gdb/bin/gdb "
            configurable.apply()
            assertEquals("/opt/gdb/bin/gdb", settings.gdbExecutablePath)

            settings.gdbExecutablePath = "/usr/bin/gdb"
            configurable.reset()
            assertEquals("/usr/bin/gdb", configurable.gdbPath)
        } finally {
            settings.gdbExecutablePath = ""
        }
    }

    /** "Build with PasBuild" reads this path (ADR-0004): shown and not saved, it would build with another PasBuild. */
    fun testApplyWritesThePasBuildPathAndResetReadsItBack() {
        val state = com.activemind.intellij.pascal.pasbuild.PasBuildSettings.getInstance(project).state
        val configurable = PascalToolchainConfigurable(project)
        try {
            configurable.pasbuildPath = "  /opt/pasbuild/pasbuild "
            configurable.apply()
            assertEquals("/opt/pasbuild/pasbuild", state.pasbuildExecutablePath)

            state.pasbuildExecutablePath = "/usr/local/bin/pasbuild"
            configurable.reset()
            assertEquals("/usr/local/bin/pasbuild", configurable.pasbuildPath)
        } finally {
            state.pasbuildExecutablePath = ""
        }
    }

    /**
     * Choosing the compiler (ADR-0004) changes which symbols are defined and which sources are indexed:
     * the page must write both fields and announce it (0-bis 14), or stubs built for fpc outlive the choice.
     */
    fun testApplyWritesTheCompilerAndItsPathAndAnnouncesTheChange() {
        val settings = PascalToolchainSettings.getInstance(project)
        val defines = com.activemind.intellij.pascal.project.PascalDefinesSettings.getInstance(project)
        val configurable = PascalToolchainConfigurable(project)
        val before = defines.tracker.modificationCount

        configurable.compilerKind = PascalCompilerKind.BLAISE
        configurable.blaisePath = "  /opt/blaise/blaise "
        configurable.apply()

        assertEquals(PascalCompilerKind.BLAISE, settings.compilerKind)
        assertEquals("/opt/blaise/blaise", settings.state.blaiseExecutablePath)
        assertTrue("a change of compiler is a change of configuration", defines.tracker.modificationCount > before)
        assertEquals(
            com.activemind.intellij.pascal.directives.PascalDefineState.DEFINED,
            defines.configurationFor(null, "program P; begin end.").stateOf("BLAISE"),
        )

        val unchanged = defines.tracker.modificationCount
        configurable.apply()
        assertEquals("applying the same values again announces nothing", unchanged, defines.tracker.modificationCount)

        settings.compilerKind = PascalCompilerKind.FPC
        settings.state.blaiseExecutablePath = "/elsewhere/blaise"
        configurable.reset()
        assertEquals(PascalCompilerKind.FPC, configurable.compilerKind)
        assertEquals("/elsewhere/blaise", configurable.blaisePath)
    }

    /** Test probes the Blaise path that is typed; an empty field has nothing to probe — Blaise is optional. */
    fun testTheBlaiseProbeUsesWhatWasTyped() {
        val configurable = PascalToolchainConfigurable(project)
        val fields = UIUtil.findComponentsOfType(configurable.createPanel(), TextFieldWithBrowseButton::class.java)

        assertEquals("", configurable.blaiseCandidatePath())
        fields[2].text = "  /nowhere/blaise "
        assertEquals("/nowhere/blaise", configurable.blaiseCandidatePath())
    }

    fun testResetReadsTheStateBack() {
        val state = PascalToolchainSettings.getInstance(project).state
        state.defines = mutableListOf("A", "B")
        state.targetOs = "darwin"
        val configurable = PascalToolchainConfigurable(project)
        configurable.defines = "stale"
        configurable.reset()
        assertEquals("A B", configurable.defines)
        assertEquals("darwin", configurable.targetOs)
    }

    fun testAnEmptyFieldIsReportedAsAMissingPathNotAsABrokenCompiler() {
        val (configurable, field) = configurableWithField()
        field.text = "   "

        val message = configurable.statusForCandidate()

        assertFalse(
            "an empty path is not a broken compiler, and the message must not trail off: '$message'",
            message.trimEnd().endsWith(":"),
        )
        assertTrue("it must say what to do: '$message'", message.contains("fpc"))
    }

    /** Test probes the PasBuild path that is typed, like the compiler's. */
    fun testThePasBuildProbeUsesWhatWasTypedAndSaysAWrongPathIsWrong() {
        val configurable = PascalToolchainConfigurable(project)
        val panel = configurable.createPanel()
        val fields = UIUtil.findComponentsOfType(panel, TextFieldWithBrowseButton::class.java)
        // fpc, FPC sources, Blaise, gdb, PasBuild — in the order of the page.
        assertEquals(5, fields.size)
        val field = fields[4]

        field.text = "  /nowhere/pasbuild "

        assertEquals("/nowhere/pasbuild", configurable.pasbuildCandidatePath())
        assertEquals(
            "a typed path is probed as typed, not silently replaced by the one on PATH",
            java.nio.file.Path.of("/nowhere/pasbuild"),
            configurable.pasbuildToProbe(configurable.pasbuildCandidatePath()),
        )
    }
}
