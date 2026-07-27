package com.activemind.intellij.pascal.directives

import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import com.intellij.psi.PsiReference
import com.intellij.psi.PsiReferenceBase
import com.intellij.psi.PsiReferenceContributor
import com.intellij.psi.PsiReferenceProvider
import com.intellij.psi.PsiReferenceRegistrar
import com.intellij.psi.filters.ElementFilter
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.util.ProcessingContext

/**
 * Makes `{$I file.inc}` navigable (CLAUDE.md §20.5 phase 1).
 *
 * Navigation only. §20.5 is explicit that composing an include's declarations into the including unit is a
 * later phase, and that an include must **never** be implemented by pasting its text into the document —
 * the same fragment can be included from several units with different meanings, and one of them would win.
 */
class PascalIncludeReferenceContributor : PsiReferenceContributor() {

    override fun registerReferenceProviders(registrar: PsiReferenceRegistrar) {
        registrar.registerReferenceProvider(
            com.intellij.patterns.PlatformPatterns.psiElement()
                .withElementType(com.intellij.psi.tree.TokenSet.create(PascalTypes.COMPILER_DIRECTIVE)),
            object : PsiReferenceProvider() {
                override fun getReferencesByElement(
                    element: PsiElement,
                    context: ProcessingContext,
                ): Array<PsiReference> = PascalIncludeReference.forDirective(element)
            },
        )
    }
}

/**
 * The path inside an include directive.
 *
 * The reference range covers the path only, so the `{$I ` prefix stays plain text and a click lands where
 * the user aimed.
 */
class PascalIncludeReference(
    element: PsiElement,
    range: TextRange,
    private val path: String,
) : PsiReferenceBase<PsiElement>(element, range) {

    override fun resolve(): PsiElement? {
        val containingFile = element.containingFile?.originalFile ?: return null
        val directory = containingFile.virtualFile?.parent ?: return null

        // Relative to the including file, which is what FPC does before consulting its include paths.
        // Those paths live in the toolchain configuration and are not consulted here: a wrong guess would
        // navigate to the wrong file, which is worse than not navigating at all.
        val target = directory.findFileByRelativePath(path) ?: return null
        return PsiManager.getInstance(element.project).findFile(target)
    }

    companion object {
        fun forDirective(element: PsiElement): Array<PsiReference> {
            val directive = PascalDirective.parse(element.text) ?: return PsiReference.EMPTY_ARRAY
            if (directive.kind != PascalDirectiveKind.INCLUDE) return PsiReference.EMPTY_ARRAY

            val path = directive.argument.trim().trim('\'')
            // `{$I+}` and `{$I-}` are the I/O-checking switch, not an include. They share the letter.
            if (path.isEmpty() || path == "+" || path == "-") return PsiReference.EMPTY_ARRAY

            val start = element.text.indexOf(path)
            if (start < 0) return PsiReference.EMPTY_ARRAY

            return arrayOf(
                PascalIncludeReference(element, TextRange(start, start + path.length), path)
            )
        }
    }
}
