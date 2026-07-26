package com.activemind.intellij.pascal.documentation

import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.intellij.model.Pointer
import com.intellij.platform.backend.documentation.DocumentationResult
import com.intellij.platform.backend.documentation.DocumentationTarget
import com.intellij.platform.backend.documentation.PsiDocumentationTargetProvider
import com.intellij.platform.backend.presentation.TargetPresentation
import com.intellij.psi.PsiElement
import com.intellij.psi.createSmartPointer

/**
 * Quick Documentation through the current Documentation Target API — not the deprecated
 * `DocumentationProvider` (verified in docs/VERIFICATION.md §4).
 *
 * Nothing here runs FPC or touches the network, so hovering stays instant (CLAUDE.md §13.4).
 */
class PascalDocumentationTargetProvider : PsiDocumentationTargetProvider {

    override fun documentationTarget(element: PsiElement, originalElement: PsiElement?): DocumentationTarget? =
        (element as? PascalNamedElement)?.let { PascalDocumentationTarget(it as PsiElement) }
}

private class PascalDocumentationTarget(private val element: PsiElement) : DocumentationTarget {

    /** Targets must survive PSI invalidation, hence a smart pointer rather than a hard reference. */
    override fun createPointer(): Pointer<out DocumentationTarget> {
        val pointer = element.createSmartPointer()
        return Pointer { pointer.element?.let(::PascalDocumentationTarget) }
    }

    override fun computePresentation(): TargetPresentation =
        TargetPresentation.builder((element as? PascalNamedElement)?.name ?: "?").presentation()

    override fun computeDocumentation(): DocumentationResult =
        DocumentationResult.documentation(PascalDocumentationRenderer.render(element))
}
