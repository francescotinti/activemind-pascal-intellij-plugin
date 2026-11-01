package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.directives.PascalConditionalBranches
import com.activemind.intellij.pascal.directives.PascalInactiveRanges
import com.activemind.intellij.pascal.index.PascalIncludeIndex
import com.intellij.openapi.util.TextRange
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.PascalUnitHeader
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import com.intellij.psi.search.FilenameIndex
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.util.indexing.FileBasedIndex

/**
 * Composing an include into the unit that includes it (CLAUDE.md §20.5, later phase).
 *
 * Composition of *symbols*, never of text. §20.5 forbids implementing an include by pasting its
 * contents into the document, and for good reason: the same fragment is included by several units with
 * different defines in force, and whichever pasted first would win. Here each file keeps its own PSI and
 * only the declarations are read through.
 *
 * This is what makes the RTL worth indexing at all. `SysUtils` declares four routines of its own; the
 * public interface everyone actually uses — `IntToStr`, `Format`, `FileExists` — arrives through
 * `{$i sysutilh.inc}` and, one level further down, `{$i sysstrh.inc}`.
 */
object PascalIncludes {

    /** Enough for the RTL's two levels several times over, and a hard stop against a cyclic include. */
    private const val MAX_DEPTH = 8

    /**
     * The files [file] pulls in, transitively, excluding [file] itself.
     *
     * Ordered breadth-first and de-duplicated: a fragment included twice under different conditional
     * branches — which the RTL does — must contribute its declarations once.
     */
    fun transitiveIncludes(file: PsiFile): List<PsiFile> {
        val visited = mutableSetOf(file.viewProvider.virtualFile)
        val result = mutableListOf<PsiFile>()
        var frontier = listOf(file)

        repeat(MAX_DEPTH) {
            val next = frontier.flatMap(::directIncludes).filter { visited.add(it.viewProvider.virtualFile) }
            if (next.isEmpty()) return result
            result += next
            frontier = next
        }
        return result
    }

    /** The files named by the include directives written directly in [file]. */
    fun directIncludes(file: PsiFile): List<PsiFile> {
        val directory = file.originalFile.viewProvider.virtualFile.parent
        return includeDirectivesIn(file).mapNotNull { name -> resolve(file, name, directory) }
    }

    /**
     * The include directives of [file] that are live under the configuration: an `{$I}` inside a dead
     * branch pulls nothing in (§20.4). Found by lexing the text, like the evaluator itself; the include
     * *index*, which has no project, keeps recording both branches — a harmless over-approximation of the
     * edges, pinned by a test.
     */
    private fun includeDirectivesIn(file: PsiFile): List<String> {
        val inactive = PascalInactiveRanges.of(file)
        return PascalConditionalBranches.directivesIn(file.viewProvider.contents)
            .filterNot { PascalInactiveRanges.covers(inactive, TextRange(it.startOffset, it.endOffset)) }
            .mapNotNull { PascalIncludeIndex.includedNameOf(it.directive) }
            .distinct()
    }

    /**
     * Finds the file an include names.
     *
     * Beside the including file first, which is what FPC tries before its include paths. Otherwise by
     * name across everything indexed, preferring the candidate that shares the longest path with the
     * includer — `sysutilh.inc` is not next to `rtl/unix/sysutils.pp` but under `rtl/objpas/sysutils/`,
     * and only proximity distinguishes the right one when a name occurs more than once.
     */
    private fun resolve(context: PsiFile, name: String, directory: VirtualFile?): PsiFile? {
        val project = context.project
        val manager = PsiManager.getInstance(project)

        directory?.findFileByRelativePath(name)?.let { return manager.findFile(it) }

        if (DumbService.isDumb(project)) return null

        val candidates = nameVariants(name)
            .flatMap { FilenameIndex.getVirtualFilesByName(it, GlobalSearchScope.allScope(project)) }
            .distinct()
        if (candidates.isEmpty()) return null

        val includerPath = context.originalFile.viewProvider.virtualFile.path
        return candidates
            .maxByOrNull { sharedPrefixLength(includerPath, it.path) }
            ?.let(manager::findFile)
    }

    /** FPC assumes `.pp` when an include names no extension; `.inc` is the prevailing convention. */
    private fun nameVariants(name: String): List<String> =
        if (name.contains('.')) listOf(name) else listOf("$name.inc", "$name.pp", name)

    private fun sharedPrefixLength(one: String, other: String): Int =
        one.commonPrefixWith(other).length

    /**
     * The unit a file belongs to: itself when it declares one, otherwise whoever includes it.
     *
     * A fragment has no header, so the only way to say which unit exports its declarations is to walk
     * the include edges upwards. The walk is bounded and stops at the first file that names a unit,
     * which for the RTL is two hops: `sysstrh.inc` ← `sysutilh.inc` ← `sysutils.pp`.
     *
     * When a fragment is included by more than one unit the first is taken. §20.5 records that
     * ambiguity as inherent to includes; picking one is what lets the common case work, and the common
     * case is a fragment with a single includer.
     */
    fun declaringUnit(file: PsiFile): PascalFile? {
        var current: PsiFile = file
        repeat(MAX_DEPTH) {
            // By extension, not by looking for a `unit` header: finding the header means loading the
            // file's AST, and this walk runs while the user is typing. `.inc` is what a fragment is
            // called, and it is the distinction the walk actually needs.
            if (!isFragment(current)) return current as? PascalFile
            current = includerOf(current) ?: return null
        }
        return null
    }

    private fun isFragment(file: PsiFile): Boolean =
        file.viewProvider.virtualFile?.extension.equals("inc", ignoreCase = true)

    /** Any file whose include directives name [file]. */
    private fun includerOf(file: PsiFile): PsiFile? {
        val project = file.project
        if (DumbService.isDumb(project)) return null

        val virtualFile = file.originalFile.viewProvider.virtualFile
        val manager = PsiManager.getInstance(project)
        val scope = GlobalSearchScope.allScope(project)

        // Both spellings: the directive may or may not have written the extension.
        return listOf(virtualFile.name.lowercase(), virtualFile.nameWithoutExtension.lowercase())
            .asSequence()
            .flatMap { key ->
                FileBasedIndex.getInstance()
                    .getContainingFiles(PascalIncludeIndex.NAME, key, scope)
                    .asSequence()
            }
            .filter { it != virtualFile }
            .mapNotNull(manager::findFile)
            .firstOrNull()
    }
}
