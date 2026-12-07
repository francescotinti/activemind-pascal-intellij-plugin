package com.activemind.intellij.pascal.project

import com.activemind.intellij.pascal.directives.PascalConditionalBranches
import com.activemind.intellij.pascal.directives.PascalConditionalConfiguration
import com.activemind.intellij.pascal.directives.PascalPredefinedSymbols
import com.activemind.intellij.pascal.toolchain.PascalLibrarySources
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.activemind.intellij.pascal.lang.PascalFileType
import com.intellij.codeInsight.daemon.DaemonCodeAnalyzer
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.project.DumbService
import com.intellij.psi.PsiManager
import com.intellij.psi.search.FileTypeIndex
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.stubs.StubUpdatingIndex
import com.intellij.testFramework.LightVirtualFile
import com.intellij.util.indexing.FileBasedIndex
import com.intellij.util.FileContentUtilCore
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

    /**
     * The user's own symbols: the `defines` list plus whatever the extra arguments define — `-dX` for Free
     * Pascal, `--define X` for Blaise: which spellings count is the compiler's to say (ADR-0004).
     */
    fun activeDefines(): Set<String> {
        val settings = PascalToolchainSettings.getInstance(project)
        val state = settings.state
        val listed = state.defines.map { it.trim() }.filter { it.isNotEmpty() }
        return (listed + settings.driver.definesIn(state.extraArguments)).toSet()
    }

    /** The configuration for a file, by where it lives and whether it is a whole compilation unit. */
    fun configurationFor(file: VirtualFile?, text: CharSequence): PascalConditionalConfiguration =
        configuration(strict = PascalConditionalBranches.declaresUnitOrProgram(text) && !isLibraryFile(file))

    /**
     * For a `PsiFile`, including the throwaway copy an indexer builds: that copy's view provider sits on a
     * `LightVirtualFile` whose `originalFile` is the real one, and the real one is what decides whether
     * the file is under the library roots.
     */
    fun configurationFor(file: PsiFile): PascalConditionalConfiguration {
        val virtualFile = file.viewProvider.virtualFile.let { (it as? LightVirtualFile)?.originalFile ?: it }
        return configurationFor(virtualFile, file.viewProvider.contents)
    }

    /**
     * The dialect the project's files are read in: the one its compiler accepts (ADR-0005).
     *
     * One answer for the whole project, library files included — a Blaise project's library is Blaise's
     * own sources, a Free Pascal project's is fpc's, and the two are never indexed together. It changes
     * only with the compiler, and that write goes through [configurationChanged], which reparses and
     * reindexes: a tree read in one dialect never outlives it.
     */
    fun dialect(): com.activemind.intellij.pascal.lang.PascalDialect =
        PascalToolchainSettings.getInstance(project).driver.dialect

    fun isLibraryFile(file: VirtualFile?): Boolean {
        if (file == null) return false
        return PascalLibraryRoots.getInstance(project).allRoots().any { VfsUtilCore.isAncestor(it, file, false) }
    }

    /**
     * Tell everyone that defines, target or mode changed — **in this order**.
     *
     * 1. The tracker: every cached list of inactive ranges is now stale.
     * 2. The indices: the stub tree of every Pascal file was built under the old configuration, and the
     *    platform rebuilds that tree from the AST through the same builder whenever a file with a stub is
     *    loaded; a persisted tree that disagrees with the fresh one is the `Stub count doesn't match`
     *    error, logged by `PsiFileImpl.loadTreeElement`. So every file is marked for reindexing first —
     *    the next query reindexes it on demand — then the files are reparsed and the PSI caches dropped,
     *    so that no tree in memory stays bound to an old stub. Enumerated through `FileTypeIndex`, an index, not a scan
     *    (CLAUDE.md §0.1); in dumb mode, where that index cannot be read, the whole stub index is rebuilt.
     * 3. The daemon, so open editors are re-highlighted.
     */
    fun configurationChanged() {
        tracker.incModificationCount()
        cached = null
        val reindexed = reindexPascalFiles()
        // The trees in memory were parsed and bound under the old configuration: reparse them, so their
        // stubbed spine is recomputed against the stubs just rebuilt, then drop whatever else is cached.
        FileContentUtilCore.reparseFiles(reindexed)
        WriteAction.run<RuntimeException> { PsiManager.getInstance(project).dropPsiCaches() }
        DaemonCodeAnalyzer.getInstance(project).restart("Pascal conditional configuration changed")
    }

    /**
     * Marks every Pascal file for reindexing. The next index query brings the stub index up to date on its
     * own (`ensureUpToDate` is the platform's, and `@Internal`: it must not be called from here).
     */
    private fun reindexPascalFiles(): List<VirtualFile> {
        val index = FileBasedIndex.getInstance()
        if (project.isDefault) return emptyList()
        if (DumbService.isDumb(project)) {
            index.requestRebuild(StubUpdatingIndex.INDEX_ID)
            return emptyList()
        }
        return ReadAction.computeBlocking<List<VirtualFile>, RuntimeException> {
            val scope = GlobalSearchScope.allScope(project)
            val files = mutableListOf<VirtualFile>()
            FileTypeIndex.processFiles(PascalFileType, { files += it; index.requestReindex(it); true }, scope)
            files
        }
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
        // Which symbols a compiler defines by itself is the compiler's to say (ADR-0004).
        val driver = settings.driver
        return driver.conditionalConfiguration(os, cpu, settings.mode, strict = true, defines) to
            driver.conditionalConfiguration(os, cpu, settings.mode, strict = false, defines)
    }

    companion object {
        fun getInstance(project: Project): PascalDefinesSettings = project.service()
    }
}
