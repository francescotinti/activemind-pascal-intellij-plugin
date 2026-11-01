package com.activemind.intellij.pascal.project

import com.activemind.intellij.pascal.directives.PascalConditionalBranches
import com.activemind.intellij.pascal.directives.PascalConditionalConfiguration
import com.activemind.intellij.pascal.directives.PascalPredefinedSymbols
import com.activemind.intellij.pascal.toolchain.PascalLibrarySources
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.SimpleModificationTracker
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiFile

/**
 * The conditional configuration of this project (CLAUDE.md §20.4): which symbols count as defined, which
 * as undefined, and how a file that mentions neither is read.
 *
 * Built from the same `PascalToolchainState` the compiler is driven with — `defines`, the `-d` flags in
 * `extraArguments`, `targetOs`/`targetCpu`, `mode` — rather than from a second list: a symbol that changes
 * what FPC compiles and a symbol that changes what the editor greys out must be the same symbol, or the
 * two will disagree and the editor will be lying. The compiler's own predefined symbols come from
 * [PascalPredefinedSymbols]; the target falls back to the host, as the RTL root selection does.
 *
 * **Every write to that state must go through [configurationChanged].** The [tracker] is what every cache
 * of inactive ranges depends on, and from 1.28.0 the stub indices depend on this configuration too: a
 * change nobody announces leaves stubs built under the old one and highlighting under the new.
 *
 * Two semantics ([PascalConditionalConfiguration.strict]): a file that declares a `unit`, `program` or
 * `library` and lives in the project is read strictly; a library file (under the RTL roots) or a fragment
 * (an `.inc`, which does not know its includer's defines) leniently.
 */
@Service(Service.Level.PROJECT)
class PascalDefinesSettings(private val project: Project) {

    val tracker = SimpleModificationTracker()

    @Volatile
    private var cached: Pair<Long, Pair<PascalConditionalConfiguration, PascalConditionalConfiguration>>? = null

    /** The user's own symbols: the `defines` list plus every `-dX` written in the extra arguments. */
    fun activeDefines(): Set<String> {
        val state = PascalToolchainSettings.getInstance(project).state
        val listed = state.defines.map { it.trim() }.filter { it.isNotEmpty() }
        val flags = state.extraArguments.split(Regex("\\s+"))
            .filter { it.startsWith("-d") && it.length > 2 }
            .map { it.substring(2).substringBefore(":=").substringBefore('=') }
        return (listed + flags).toSet()
    }

    /** The configuration for a file, by where it lives and whether it is a whole compilation unit. */
    fun configurationFor(file: VirtualFile?, text: CharSequence): PascalConditionalConfiguration =
        configuration(strict = PascalConditionalBranches.declaresUnitOrProgram(text) && !isLibraryFile(file))

    fun configurationFor(file: PsiFile): PascalConditionalConfiguration =
        configurationFor(file.viewProvider.virtualFile, file.viewProvider.contents)

    fun isLibraryFile(file: VirtualFile?): Boolean {
        if (file == null) return false
        return PascalLibraryRoots.getInstance(project).roots().any { VfsUtilCore.isAncestor(it, file, false) }
    }

    /** Tell the caches and the daemon that defines, target or mode changed. */
    fun configurationChanged() {
        tracker.incModificationCount()
        DaemonCodeAnalyzer.getInstance(project).restart("Pascal conditional configuration changed")
    }

    private fun configuration(strict: Boolean): PascalConditionalConfiguration {
        val stamp = tracker.modificationCount
        val current = cached?.takeIf { it.first == stamp }?.second ?: compute().also { cached = stamp to it }
        return if (strict) current.first else current.second
    }

    private fun compute(): Pair<PascalConditionalConfiguration, PascalConditionalConfiguration> {
        val settings = PascalToolchainSettings.getInstance(project)
        val state = settings.state
        val os = state.targetOs.trim().lowercase().ifEmpty { PascalLibrarySources.hostOs() }
        val cpu = state.targetCpu.trim().lowercase().ifEmpty { PascalLibrarySources.hostCpu() }
        val defines = activeDefines()
        return PascalPredefinedSymbols.forTarget(os, cpu, settings.mode, strict = true, defines) to
            PascalPredefinedSymbols.forTarget(os, cpu, settings.mode, strict = false, defines)
    }

    companion object {
        fun getInstance(project: Project): PascalDefinesSettings = project.service()
    }
}
