package com.activemind.intellij.pascal.toolchain

import com.intellij.openapi.options.Configurable
import com.intellij.openapi.options.ConfigurableProvider
import com.intellij.openapi.project.Project

/**
 * Supplies the settings page.
 *
 * A provider rather than `instance=` in plugin.xml, because the configurable needs the project and
 * `BoundConfigurable` has no no-arg constructor for the platform to call.
 */
class PascalToolchainConfigurableProvider(private val project: Project) : ConfigurableProvider() {

    override fun createConfigurable(): Configurable = PascalToolchainConfigurable(project)
}
