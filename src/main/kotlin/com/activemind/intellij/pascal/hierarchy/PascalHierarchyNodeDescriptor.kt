package com.activemind.intellij.pascal.hierarchy

import com.activemind.intellij.pascal.navigation.PascalStructureIcons
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.ide.hierarchy.HierarchyNodeDescriptor
import com.intellij.ide.util.treeView.NodeDescriptor
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ui.util.CompositeAppearance
import com.intellij.psi.PsiElement

/**
 * One row of the hierarchy tree: a type, with the unit that declares it as a grey comment.
 *
 * `update()` has to be overridden, not inherited. `HierarchyNodeDescriptor.update()` only recomputes
 * the background colour and delegates to `SmartElementDescriptor`; it never touches
 * `myHighlightedText`, which is the only thing `HierarchyNodeRenderer` reads. Inheriting it renders a
 * tree of empty rows.
 *
 * The icon comes from [PascalStructureIcons], so a class, an interface and a record look the same here
 * as they do in the Structure View. Two views of the same declaration drawing it differently is the
 * kind of detail that makes a plugin feel like two plugins.
 */
internal class PascalHierarchyNodeDescriptor(
    project: Project,
    parent: NodeDescriptor<*>?,
    element: PsiElement,
    isBase: Boolean,
) : HierarchyNodeDescriptor(project, parent, element, isBase) {

    val typeDeclaration: PascalTypeDecl? get() = psiElement as? PascalTypeDecl

    override fun update(): Boolean {
        val changed = super.update()
        val declaration = typeDeclaration

        val appearance = when {
            // A type whose file was edited away keeps the name it had, struck through by the platform.
            // Rendering it as empty would leave a blank row with no clue what it used to be.
            declaration == null || !declaration.isValid ->
                CompositeAppearance.invalid(myHighlightedText.text)

            else -> {
                val name = declaration.name ?: ""
                val unit = PascalClassGraph.getInstance(project).fqnOf(declaration).substringBeforeLast('.', "")
                // `textComment` is what the platform's own hierarchies use for "name (where it lives)",
                // so the second half is rendered as a comment and does not compete with the name.
                if (unit.isEmpty()) CompositeAppearance.single(name) else CompositeAppearance.textComment(name, unit)
            }
        }

        declaration?.let { installIcon(PascalStructureIcons.forDeclaration(it), changed) }

        if (appearance != myHighlightedText) {
            myHighlightedText = appearance
            return true
        }
        return changed
    }
}
