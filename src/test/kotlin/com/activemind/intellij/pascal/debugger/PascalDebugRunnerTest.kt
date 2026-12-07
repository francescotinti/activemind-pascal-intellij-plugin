package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.lazarus.LazbuildRunConfigurationType
import com.activemind.intellij.pascal.run.PascalRunConfiguration
import com.activemind.intellij.pascal.run.PascalRunConfigurationType
import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.activemind.intellij.pascal.toolchain.PascalToolchainState
import com.intellij.execution.executors.DefaultDebugExecutor
import com.intellij.execution.executors.DefaultRunExecutor
import com.intellij.execution.runners.ProgramRunner
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The Debug button exists for the Free Pascal configuration and for nothing else (1.37.0).
 *
 * `ProgramRunner.getRunner` is what the platform asks when the executor is pressed, so the assertion is
 * on the registered runner, not on an instance built by hand.
 */
class PascalDebugRunnerTest : BasePlatformTestCase() {

    private fun pascalConfiguration(): PascalRunConfiguration =
        PascalRunConfigurationType().configurationFactories.single()
            .createTemplateConfiguration(project) as PascalRunConfiguration

    fun testDebugOnAPascalConfigurationIsOurRunner() {
        val runner = ProgramRunner.getRunner(DefaultDebugExecutor.EXECUTOR_ID, pascalConfiguration())
        assertNotNull("a Debug runner must be registered for the Free Pascal configuration", runner)
        assertTrue("got ${runner?.javaClass?.name}", runner is PascalDebugRunner)
        assertEquals(PascalDebugRunner.RUNNER_ID, runner!!.runnerId)
    }

    fun testRunOnAPascalConfigurationIsNotOurRunner() {
        val runner = ProgramRunner.getRunner(DefaultRunExecutor.EXECUTOR_ID, pascalConfiguration())
        assertFalse("Run stays with the platform's default runner", runner is PascalDebugRunner)
    }

    override fun tearDown() {
        try {
            PascalToolchainSettings.getInstance(project).loadState(PascalToolchainState())
        } finally {
            super.tearDown()
        }
    }

    /**
     * GDB cannot read what Blaise emits (OPDF, not DWARF; ADR-0004): Debug says so before anything is
     * built, instead of starting a session with no symbols. Under Free Pascal there is nothing to say.
     */
    fun testDebugUnderBlaiseIsRefusedWithTheReason() {
        val configuration = pascalConfiguration()
        assertNull(PascalDebugRunner.refusalOf(configuration))

        PascalToolchainSettings.getInstance(project).compilerKind = PascalCompilerKind.BLAISE

        val reason = PascalDebugRunner.refusalOf(configuration)
        assertNotNull(reason)
        assertTrue(reason, reason!!.contains("Blaise") && reason.contains("GDB"))
        assertTrue("the button stays: the refusal is an answer, not a missing feature",
            PascalDebugRunner().canRun(DefaultDebugExecutor.EXECUTOR_ID, configuration))
    }

    fun testDebugOnALazbuildConfigurationIsRefused() {
        val lazbuild = LazbuildRunConfigurationType().configurationFactories.single()
            .createTemplateConfiguration(project)
        assertFalse(PascalDebugRunner().canRun(DefaultDebugExecutor.EXECUTOR_ID, lazbuild))
    }
}
