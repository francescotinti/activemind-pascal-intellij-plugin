package com.activemind.intellij.pascal.hierarchy

import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.ide.hierarchy.HierarchyBrowserManager
import com.intellij.ide.hierarchy.HierarchyNodeDescriptor
import com.intellij.ide.hierarchy.HierarchyTreeStructure
import com.intellij.ide.hierarchy.TypeHierarchyBrowserBase
import com.intellij.ide.util.treeView.AlphaComparator
import com.intellij.ide.util.treeView.NodeDescriptor
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiElement
import javax.swing.JPanel
import javax.swing.JTree

/**
 * The `Ctrl+H` browser for Object Pascal types.
 *
 * Everything it knows comes from [PascalClassGraph]; this class only chooses which of the three tree
 * shapes to build and answers the questions the platform asks about the element. That split is what
 * makes the hierarchy testable at all — a browser cannot be instantiated in a light test, a tree
 * structure can.
 *
 * `TypeHierarchyPopupMenu` is the platform's own group, declared in `idea/LangActions.xml`, so the
 * right-click menu and the toolbar come for free and look like every other hierarchy view.
 */
internal class PascalTypeHierarchyBrowser(
    project: Project,
    declaration: PascalTypeDecl,
) : TypeHierarchyBrowserBase(project, declaration) {

    override fun isInterface(psiElement: PsiElement): Boolean =
        (psiElement as? PascalTypeDecl)?.let {
            PascalClassGraph.getInstance(myProject).refOf(it).kind ==
                com.activemind.intellij.pascal.types.PascalTypeKind.INTERFACE
        } ?: false

    /**
     * Deletion is not offered.
     *
     * The platform would wire up a Safe Delete that this plugin does not implement — `docs/ROADMAP.md` lists
     * it as unbuilt — and an action that deletes a type without finding its usages first is the kind of
     * help nobody asked for.
     */
    override fun canBeDeleted(psiElement: PsiElement?): Boolean = false

    override fun getQualifiedName(psiElement: PsiElement?): String =
        (psiElement as? PascalTypeDecl)?.let { PascalClassGraph.getInstance(myProject).fqnOf(it) } ?: ""

    override fun isApplicableElement(element: PsiElement): Boolean =
        element is PascalTypeDecl && PascalClassGraph.getInstance(myProject).isClassLike(element)

    override fun getElementFromDescriptor(descriptor: HierarchyNodeDescriptor): PsiElement? =
        (descriptor as? PascalHierarchyNodeDescriptor)?.typeDeclaration

    override fun createTrees(trees: MutableMap<in String, in JTree>) {
        createTreeAndSetupCommonActions(trees, "TypeHierarchyPopupMenu")
    }

    override fun createHierarchyTreeStructure(type: String, psiElement: PsiElement): HierarchyTreeStructure? {
        val declaration = psiElement as? PascalTypeDecl ?: return null
        return when (type) {
            getSupertypesHierarchyType() -> PascalSupertypesHierarchyTreeStructure(myProject, declaration)
            getSubtypesHierarchyType() -> PascalSubtypesHierarchyTreeStructure(myProject, declaration)
            getTypeHierarchyType() -> PascalTypeHierarchyTreeStructure.of(myProject, declaration)
            else -> null
        }
    }

    override fun getComparator(): java.util.Comparator<NodeDescriptor<*>>? =
        if (HierarchyBrowserManager.getSettings(myProject).SORT_ALPHABETICALLY) {
            AlphaComparator.getInstance()
        } else {
            null
        }

    /**
     * No legend.
     *
     * Java's legend explains italics for abstract classes and a separate colour for interfaces. This
     * view draws neither — the icon already says class or interface — so a legend would be a panel
     * explaining distinctions that are not being made.
     */
    override fun createLegendPanel(): JPanel? = null
}
