package com.activemind.intellij.pascal.pasbuild

import com.intellij.execution.actions.ConfigurationContext
import com.intellij.execution.actions.LazyRunConfigurationProducer
import com.intellij.execution.configurations.ConfigurationFactory
import com.intellij.openapi.util.Ref
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiElement

/**
 * Offers "Run" on a PasBuild `project.xml`: the `compile` goal of that file.
 *
 * Recognition is by content, not by name — a `project.xml` of another tool gets no PasBuild entry in its
 * context menu.
 */
class PasBuildRunConfigurationProducer : LazyRunConfigurationProducer<PasBuildRunConfiguration>() {

    override fun getConfigurationFactory(): ConfigurationFactory =
        PasBuildRunConfigurationType().configurationFactories.single()

    override fun setupConfigurationFromContext(
        configuration: PasBuildRunConfiguration,
        context: ConfigurationContext,
        sourceElement: Ref<PsiElement>,
    ): Boolean {
        val file = projectFileOf(context) ?: return false
        val project = PasBuildProjectReader.read(VfsUtilCore.loadText(file)) ?: return false

        configuration.projectFilePath = file.path
        configuration.goals = PasBuildRunConfiguration.DEFAULT_GOALS
        configuration.name = "pasbuild ${PasBuildRunConfiguration.DEFAULT_GOALS} [${project.name ?: file.parent.name}]"
        return true
    }

    override fun isConfigurationFromContext(configuration: PasBuildRunConfiguration, context: ConfigurationContext): Boolean {
        val file = projectFileOf(context) ?: return false
        return configuration.projectFilePath == file.path && configuration.goals.trim() == PasBuildRunConfiguration.DEFAULT_GOALS
    }

    private fun projectFileOf(context: ConfigurationContext): VirtualFile? =
        context.psiLocation?.containingFile?.virtualFile?.takeIf { it.name == PasBuildProject.FILE_NAME }
}
