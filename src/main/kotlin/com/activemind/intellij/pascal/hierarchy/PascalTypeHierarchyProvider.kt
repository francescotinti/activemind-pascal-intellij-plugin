package com.activemind.intellij.pascal.hierarchy

import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.ide.hierarchy.HierarchyBrowser
import com.intellij.ide.hierarchy.HierarchyProvider
import com.intellij.ide.hierarchy.TypeHierarchyBrowserBase
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil

/**
 * `Ctrl+H` on an Object Pascal type.
 *
 * The surface that costs nothing: `com.intellij.ide.hierarchy` is platform-lang, carries no
 * `@Internal` or `@Experimental` on anything used here, and needs no plugin dependency — so the
 * hierarchy is available in every IDE and under every licence, including where the Diagrams plugin
 * that draws the class diagram is not.
 *
 * Finding the target deliberately looks at the caret's declaration **and** at a selected element,
 * because the two entry points supply different things: the editor gives `PSI_ELEMENT` only when the
 * caret is on a reference, while a tool window gives it directly.
 */
class PascalTypeHierarchyProvider : HierarchyProvider {

    override fun getTarget(dataContext: DataContext): PsiElement? {
        val selected = dataContext.getData(CommonDataKeys.PSI_ELEMENT)
        typeDeclarationOf(selected)?.let { return it }

        val file = dataContext.getData(CommonDataKeys.PSI_FILE) as? PascalFile ?: return null
        val editor = dataContext.getData(CommonDataKeys.EDITOR) ?: return null
        val atCaret = file.findElementAt(editor.caretModel.offset) ?: return null

        // A reference under the caret names a type declared somewhere else, and `Ctrl+H` on
        // `TFattura` in `var F: TFattura` should open TFattura's hierarchy, not the variable's.
        val referenced = file.findReferenceAt(editor.caretModel.offset)?.resolve()
        return typeDeclarationOf(referenced) ?: typeDeclarationOf(atCaret)
    }

    override fun createHierarchyBrowser(target: PsiElement): HierarchyBrowser =
        PascalTypeHierarchyBrowser(target.project, target as PascalTypeDecl)

    override fun browserActivated(hierarchyBrowser: HierarchyBrowser) {
        (hierarchyBrowser as PascalTypeHierarchyBrowser)
            .changeView(TypeHierarchyBrowserBase.getTypeHierarchyType())
    }

    /** The enclosing type declaration, but only when it is a class or an interface. */
    private fun typeDeclarationOf(element: PsiElement?): PascalTypeDecl? {
        if (element == null) return null
        val declaration = element as? PascalTypeDecl
            ?: PsiTreeUtil.getParentOfType(element, PascalTypeDecl::class.java)
            ?: return null
        return declaration.takeIf { PascalClassGraph.getInstance(it.project).isClassLike(it) }
    }
}
