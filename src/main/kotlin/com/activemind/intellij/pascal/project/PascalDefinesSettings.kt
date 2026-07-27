package com.activemind.intellij.pascal.project

import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project

/**
 * The conditional symbols that count as defined for this project (CLAUDE.md §20.4).
 *
 * Reads the defines already configured for the compiler rather than introducing a second list: a symbol
 * that changes what FPC compiles and a symbol that changes what the editor greys out must be the same
 * symbol, or the two will disagree and the editor will be lying.
 *
 * The compiler also predefines symbols of its own for the target it builds for. Those are **not** invented
 * here: guessing them would grey out real code on a mismatch, and §20.4 puts target-dependent defines in a
 * later phase where they can be read from the configured toolchain.
 */
@Service(Service.Level.PROJECT)
class PascalDefinesSettings(private val project: Project) {

    fun activeDefines(): Set<String> =
        PascalToolchainSettings.getInstance(project).state.defines
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()

    companion object {
        fun getInstance(project: Project): PascalDefinesSettings = project.service()
    }
}
