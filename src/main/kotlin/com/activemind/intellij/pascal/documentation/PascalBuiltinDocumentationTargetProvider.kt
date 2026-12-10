package com.activemind.intellij.pascal.documentation

import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.resolve.BlaiseBuiltins
import com.activemind.intellij.pascal.resolve.PascalBuiltins
import com.activemind.intellij.pascal.toolchain.PascalCompilerDriver
import com.intellij.model.Pointer
import com.intellij.platform.backend.documentation.DocumentationResult
import com.intellij.platform.backend.documentation.DocumentationTarget
import com.intellij.platform.backend.documentation.DocumentationTargetProvider
import com.intellij.platform.backend.presentation.TargetPresentation
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiPolyVariantReference

/**
 * Documentation targets at an offset, for the builtins that no PSI element stands for (1.33.0).
 *
 * The PSI-based provider needs a resolved element; `WriteLn`, `Length`, `Inc` or `Integer` have none. This one
 * answers for the identifier under the caret when it is a builtin **and** does not resolve: once the FPC
 * sources are configured, `Abs` or `TObject` are real declarations and their own documentation wins.
 * Registered as `com.intellij.platform.backend.documentation.targetProvider`; the interface is public API
 * (`@OverrideOnly`), only its `EP_NAME` field is internal and is not used here.
 */
class PascalBuiltinDocumentationTargetProvider : DocumentationTargetProvider {

    override fun documentationTargets(file: PsiFile, offset: Int): List<DocumentationTarget> {
        if (file !is PascalFile) return emptyList()
        val identifier = identifierAt(file, offset) ?: return emptyList()
        val name = identifier.text
        // Each compiler has its own cards: the same name may mean something else (`Int` is a function to Free
        // Pascal and a type in Blaise), so a name is described by the compiler that provides it or not at all.
        val builtins = PascalCompilerDriver.forProject(file.project).builtins
        val html = when {
            !builtins.isBuiltin(name) -> null
            builtins === PascalBuiltins -> PascalBuiltinDocumentation.render(name)
            builtins === BlaiseBuiltins -> BlaiseBuiltinDocumentation.render(name)
            else -> null
        } ?: return emptyList()
        if (resolves(file, identifier)) return emptyList()
        return listOf(PascalBuiltinDocumentationTarget(builtins.presentable(name), html))
    }

    private fun identifierAt(file: PsiFile, offset: Int): PsiElement? {
        val at = file.findElementAt(offset)?.takeIf { it.node.elementType == PascalTypes.IDENTIFIER }
        return at ?: file.findElementAt(offset - 1)?.takeIf { offset > 0 && it.node.elementType == PascalTypes.IDENTIFIER }
    }

    private fun resolves(file: PsiFile, identifier: PsiElement): Boolean {
        val reference = file.findReferenceAt(identifier.textOffset) ?: return false
        val targets = (reference as? PsiPolyVariantReference)?.multiResolve(false)?.mapNotNull { it.element }
            ?: listOfNotNull(reference.resolve())
        return targets.isNotEmpty()
    }
}

private class PascalBuiltinDocumentationTarget(private val name: String, private val html: String) : DocumentationTarget {

    override fun createPointer(): Pointer<out DocumentationTarget> = Pointer.hardPointer(this)

    override fun computePresentation(): TargetPresentation =
        TargetPresentation.builder(name).presentation()

    override fun computeDocumentation(): DocumentationResult = DocumentationResult.documentation(html)
}
