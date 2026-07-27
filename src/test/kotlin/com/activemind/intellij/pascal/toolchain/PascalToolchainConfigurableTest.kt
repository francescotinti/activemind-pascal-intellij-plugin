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
}
