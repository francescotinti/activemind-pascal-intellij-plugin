package com.activemind.intellij.pascal.run

import com.intellij.execution.Location
import com.intellij.execution.PsiLocation
import com.intellij.execution.actions.ConfigurationContext
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.testFramework.MapDataContext
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Running a program straight from its file (CLAUDE.md §15.6).
 *
 * Without this, running anything means opening Edit Configurations and typing a path — which is what
 * someone who just created a project is least equipped to do. A program is recognised by its `program`
 * header, not by its extension: `.pas` holds programs as often as units, and a unit has no entry point
 * to run.
 */
class PascalRunConfigurationProducerTest : BasePlatformTestCase() {

    private fun contextFor(fileName: String, text: String): ConfigurationContext {
        val file = myFixture.configureByText(fileName, text)
        val dataContext: DataContext = MapDataContext().apply {
            put(CommonDataKeys.PROJECT, project)
            put(CommonDataKeys.PSI_FILE, file)
            put(CommonDataKeys.PSI_ELEMENT, file)
            put(CommonDataKeys.VIRTUAL_FILE, file.virtualFile)
            // Without a Location the context has nothing to reason about and the producer is never asked.
            put(Location.DATA_KEY, PsiLocation(project, file))
        }
        return ConfigurationContext.getFromContext(dataContext, "unit-test")
    }

    /** Through the public entry point, which is what the Run action calls. */
    private fun configurationFor(fileName: String, text: String): PascalRunConfiguration? =
        PascalRunConfigurationProducer()
            .createConfigurationFromContext(contextFor(fileName, text))
            ?.configuration as? PascalRunConfiguration

    fun testAProgramFileProducesAConfigurationPointingAtIt() {
        val configuration = configurationFor(
            "demo.lpr",
            """
            program Demo;
            begin
            end.
            """.trimIndent()
        )

        assertNotNull("a program must be runnable from its file", configuration)
        assertTrue(configuration!!.mainSourcePath.endsWith("demo.lpr"))
        assertEquals("the configuration is named after the program", "Demo", configuration.name)
    }

    fun testAProgramInAPasFileIsAlsoRecognised() {
        val configuration = configurationFor("tool.pas", "program Tool; begin end.")
        assertNotNull("the extension does not decide; the header does", configuration)
    }

    fun testAUnitProducesNothing() {
        val configuration = configurationFor(
            "mathutils.pas",
            """
            unit MathUtils;
            interface
            implementation
            end.
            """.trimIndent()
        )
        assertNull("a unit has no entry point to run", configuration)
    }

    fun testALibraryProducesNothing() {
        assertNull(configurationFor("lib.lpr", "library Lib; begin end."))
    }
}
