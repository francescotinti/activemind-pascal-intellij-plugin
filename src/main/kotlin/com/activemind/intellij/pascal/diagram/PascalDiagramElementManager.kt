package com.activemind.intellij.pascal.diagram

import com.activemind.intellij.pascal.hierarchy.PascalClassGraph
import com.activemind.intellij.pascal.navigation.PascalStructureIcons
import com.activemind.intellij.pascal.navigation.PascalStructureText
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.types.PascalMembers
import com.intellij.diagram.AbstractDiagramElementManager
import com.intellij.diagram.DiagramBuilder
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.ui.SimpleColoredText
import com.intellij.ui.SimpleTextAttributes
import javax.swing.Icon

/**
 * What may be a node, and what a node contains.
 *
 * Labels and icons come from [PascalStructureText] and [PascalStructureIcons] — the same two objects the
 * Structure View renders with. That is the point: a field called `FImporto: Currency` reads identically
 * in the tree and on the canvas, and the formatting rules (a property truncated at its accessors, a
 * method's `override` kept, a type labelled `(class)`) exist once instead of twice.
 *
 * Members are the ones **declared** on the class, not the inherited ones. A diagram that repeated every
 * ancestor's members in every node would say the same thing in a dozen places and hide what each class
 * actually adds — which is the question a hierarchy diagram is for. The inheritance arrow already says
 * where the rest comes from.
 */
internal class PascalDiagramElementManager : AbstractDiagramElementManager<PascalTypeDecl>() {

    override fun findInDataContext(context: DataContext): PascalTypeDecl? {
        val selected = context.getData(CommonDataKeys.PSI_ELEMENT)
        typeOf(selected)?.let { return it }

        val file = context.getData(CommonDataKeys.PSI_FILE) as? PascalFile ?: return null
        val editor = context.getData(CommonDataKeys.EDITOR)
            ?: return firstClassOf(file)

        val atCaret = file.findElementAt(editor.caretModel.offset)
        return typeOf(atCaret) ?: firstClassOf(file)
    }

    override fun findElementsInDataContext(context: DataContext): Collection<PascalTypeDecl> =
        listOfNotNull(findInDataContext(context))

    override fun isAcceptableAsNode(element: Any?): Boolean {
        val declaration = element as? PascalTypeDecl ?: return false
        return PascalClassGraph.getInstance(declaration.project).isClassLike(declaration)
    }

    override fun getNodeItems(parent: PascalTypeDecl?): Array<Any> {
        val body = parent?.typeRef?.classType ?: return emptyArray()
        return PascalMembers.declaredMembersOf(body).toTypedArray()
    }

    override fun getElementTitle(element: PascalTypeDecl?): String? = element?.name

    override fun getNodeTooltip(element: PascalTypeDecl?): String? =
        element?.let { PascalClassGraph.getInstance(it.project).fqnOf(it) }

    override fun getItemName(
        nodeElement: PascalTypeDecl?,
        item: Any?,
        builder: DiagramBuilder,
    ): SimpleColoredText? = labelFor(item)?.let {
        SimpleColoredText(it, SimpleTextAttributes.REGULAR_ATTRIBUTES)
    }

    /**
     * The label the canvas draws for a member, split out so it can be tested.
     *
     * `getItemName` takes a `DiagramBuilder`, and a light test cannot build one — the same obstacle
     * that keeps the whole hierarchy in `PascalClassGraph`. Rather than leave the label untested, or
     * test a reimplementation of it, the decision lives here and the override is a wrapper.
     */
    fun labelFor(item: Any?): String? = (item as? PsiElement)?.let { PascalStructureText.describe(it) }

    /** The member icon, split out from [getItemIcon] for the same reason as [labelFor]. */
    fun iconFor(item: Any?): Icon? = (item as? PsiElement)?.let { PascalStructureIcons.forDeclaration(it) }

    /**
     * Always null, deliberately.
     *
     * A UML node usually splits a member into a name and a type column, but
     * `PascalStructureText.describe` already renders `FImporto: Currency` as one piece, and splitting it
     * here would mean a second parser for declaration heads that could disagree with the first. One
     * label, formatted in one place.
     */
    override fun getItemType(
        nodeElement: PascalTypeDecl?,
        item: Any?,
        builder: DiagramBuilder?,
    ): SimpleColoredText? = null

    override fun getItemIcon(
        nodeElement: PascalTypeDecl?,
        item: Any?,
        builder: DiagramBuilder?,
    ): Icon? = iconFor(item)

    /** The documentation popup on a member goes to the member, which is a PSI element already. */
    override fun getItemDocOwner(element: Any?, builder: DiagramBuilder): PsiElement? = element as? PsiElement

    /**
     * Nothing collapses.
     *
     * Collapsing is for nodes that contain other nodes — a package holding classes. A Pascal unit could
     * play that role, and might one day, but a unit is not a node here and pretending a class contains
     * its members would make the member filters meaningless.
     */
    override fun canCollapse(element: PascalTypeDecl?): Boolean = false

    override fun isContainerFor(container: PascalTypeDecl?, element: PascalTypeDecl?): Boolean = false

    private fun typeOf(element: PsiElement?): PascalTypeDecl? {
        if (element == null) return null
        val declaration = element as? PascalTypeDecl
            ?: PsiTreeUtil.getParentOfType(element, PascalTypeDecl::class.java)
            ?: return null
        return declaration.takeIf { isAcceptableAsNode(it) }
    }

    /**
     * Opening the diagram from a file with the caret nowhere useful still has to work.
     *
     * `Show Diagram` can be invoked from the project view, where there is no editor and no caret at
     * all, and refusing would make the action look broken on the commonest way of reaching it.
     */
    private fun firstClassOf(file: PascalFile): PascalTypeDecl? =
        PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java).firstOrNull { isAcceptableAsNode(it) }
}
