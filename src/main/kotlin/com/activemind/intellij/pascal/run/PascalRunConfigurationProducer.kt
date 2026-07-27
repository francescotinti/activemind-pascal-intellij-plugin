package com.activemind.intellij.pascal.run

import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalProgramHeader
import com.intellij.execution.actions.ConfigurationContext
import com.intellij.execution.actions.LazyRunConfigurationProducer
import com.intellij.execution.configurations.ConfigurationFactory
import com.intellij.openapi.util.Ref
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil

/**
 * Offers "Run" on a Pascal program file (CLAUDE.md §15.6).
 *
 * Recognition is by the **`program` header**, not by the extension: `.pas` holds programs as often as
 * units, `.lpr` occasionally holds something else, and a unit or a library has no entry point to run.
 * §15.6 is explicit that a unit must never be compiled as if it were an executable.
 */
class PascalRunConfigurationProducer : LazyRunConfigurationProducer<PascalRunConfiguration>() {

    override fun getConfigurationFactory(): ConfigurationFactory =
        PascalRunConfigurationType().configurationFactories.single()

    override fun setupConfigurationFromContext(
        configuration: PascalRunConfiguration,
        context: ConfigurationContext,
        sourceElement: Ref<PsiElement>,
    ): Boolean {
        val program = programHeaderOf(context) ?: return false
        val file = program.containingFile?.virtualFile ?: return false

        configuration.mainSourcePath = file.path
        configuration.name = program.name ?: file.nameWithoutExtension
        return true
    }

    override fun isConfigurationFromContext(
        configuration: PascalRunConfiguration,
        context: ConfigurationContext,
    ): Boolean {
        val file = programHeaderOf(context)?.containingFile?.virtualFile ?: return false
        return configuration.mainSourcePath == file.path
    }

    private fun programHeaderOf(context: ConfigurationContext): PascalProgramHeader? {
        val file = context.psiLocation?.containingFile as? PascalFile ?: return null
        return PsiTreeUtil.findChildOfType(file, PascalProgramHeader::class.java)
    }
}
