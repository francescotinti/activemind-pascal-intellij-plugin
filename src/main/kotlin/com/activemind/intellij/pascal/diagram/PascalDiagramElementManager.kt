package com.activemind.intellij.pascal.diagram

import com.activemind.intellij.pascal.hierarchy.PascalClassGraph
import com.activemind.intellij.pascal.navigation.PascalStructureIcons
import com.activemind.intellij.pascal.navigation.PascalStructureText
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.types.PascalMembers
import com.intellij.diagram.AbstractDiagramElementManager
import com.intellij.diagram.DiagramBuilder
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.openapi.application.ReadAction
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
 *
 * Two kinds of method live here. The ones that take a `DiagramBuilder` are called by the canvas **while it
 * paints** (2026.3 forbids the lock there) and answer from the model's [PascalDiagramPresentation] through
 * `builder.dataModel`, exactly as JetBrains' `JavaUmlElementManager` reads `JavaUmlDataModel`. The ones
 * without a builder — [getNodeItems], [labelFor], [iconFor], [getElementTitle] — are the live computation:
 * what the cache is filled from, and what the tests check.
 */
internal class PascalDiagramElementManager : AbstractDiagramElementManager<PsiElement>() {

    override fun findInDataContext(context: DataContext): PsiElement? {
        val selected = context.getData(CommonDataKeys.PSI_ELEMENT)
        typeOf(selected)?.let { return it }

        val file = context.getData(CommonDataKeys.PSI_FILE) as? PascalFile ?: return null
        val editor = context.getData(CommonDataKeys.EDITOR)
            ?: return firstClassOf(file)

        val atCaret = file.findElementAt(editor.caretModel.offset)
        return typeOf(atCaret) ?: firstClassOf(file)
    }

    override fun findElementsInDataContext(context: DataContext): Collection<PsiElement> =
        listOfNotNull(findInDataContext(context))

    override fun isAcceptableAsNode(element: Any?): Boolean {
        val declaration = element as? PascalTypeDecl ?: return false
        return PascalClassGraph.getInstance(declaration.project).isClassLike(declaration)
    }

    override fun getNodeItems(parent: PsiElement?): Array<Any> = liveNodeItems(parent).toTypedArray<Any>()

    /** The paint-time form: the members the model recorded, never a walk of the body. */
    override fun getNodeItems(parent: PsiElement?, builder: DiagramBuilder): Array<Any> =
        cacheOf(builder)?.nodeOf(parent)?.items?.toTypedArray<Any>()
            ?: PascalDiagramPresentation.whenReadable { getNodeItems(parent) }
            ?: emptyArray()

    override fun getElementTitle(element: PsiElement?): String? = (element as? PascalNamedElement)?.name

    /** The paint-time form, reached from `DiagramNodeBase.computePresentableTitle`. */
    override fun getElementTitle(element: PsiElement?, builder: DiagramBuilder): String? =
        cacheOf(builder)?.nodeOf(element)?.name
            ?: PascalDiagramPresentation.whenReadable { getElementTitle(element) }

    /**
     * Called with whatever the mouse is over, which is usually a **member** and not the node's type.
     *
     * `DiagramNodeQuickDocHintManager` reaches this through the erased interface, so a type declaration
     * is only one of the things that arrive. A member gets the label the canvas already draws for it;
     * only a type gets the qualified name, because only a type has one.
     *
     * Under its own read action: the platform asks on `mouseMoved`, an AWT handler that holds no lock
     * since 2026.1 (CLAUDE.md 0-bis 5), and on 2026.3 the stub index read inside `fqnOf` threw out of the
     * mouse handler — «Unhandled exception in ExecutionInitiator(USER)», twice per hover. A hover is not a
     * paint, so taking the lock here is allowed; `PsiDiagramNode.getElement` does the same.
     */
    override fun getNodeTooltip(element: PsiElement?): String? = ReadAction.computeBlocking<String?, RuntimeException> {
        when (element) {
            null -> null
            is PascalTypeDecl -> PascalClassGraph.getInstance(element.project).fqnOf(element)
            else -> labelFor(element)
        }
    }

    override fun getItemName(
        nodeElement: PsiElement?,
        item: Any?,
        builder: DiagramBuilder,
    ): SimpleColoredText? {
        val label = cacheOf(builder)?.itemOf(item)?.label
            ?: PascalDiagramPresentation.whenReadable { labelFor(item) }
            ?: return null
        return SimpleColoredText(label, SimpleTextAttributes.REGULAR_ATTRIBUTES)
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
        nodeElement: PsiElement?,
        item: Any?,
        builder: DiagramBuilder?,
    ): SimpleColoredText? = null

    override fun getItemIcon(
        nodeElement: PsiElement?,
        item: Any?,
        builder: DiagramBuilder?,
    ): Icon? = cacheOf(builder)?.itemOf(item)?.icon
        ?: PascalDiagramPresentation.whenReadable { iconFor(item) }

    /** The documentation popup on a member goes to the member, which is a PSI element already. */
    override fun getItemDocOwner(element: Any?, builder: DiagramBuilder): PsiElement? = element as? PsiElement

    /**
     * Nothing collapses.
     *
     * Collapsing is for nodes that contain other nodes — a package holding classes. A Pascal unit could
     * play that role, and might one day, but a unit is not a node here and pretending a class contains
     * its members would make the member filters meaningless.
     */
    override fun canCollapse(element: PsiElement?): Boolean = false

    override fun isContainerFor(container: PsiElement?, element: PsiElement?): Boolean = false

    /** The cache of the diagram being drawn, or null when there is no builder or it is not ours. */
    private fun cacheOf(builder: DiagramBuilder?): PascalDiagramPresentation? =
        (builder?.dataModel as? PascalDiagramDataModel)?.presentation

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

    companion object {
        /**
         * The members a node shows, computed from the body: the one definition, used by the live
         * [getNodeItems] and by [PascalDiagramPresentation.record]. Needs read access.
         */
        fun liveNodeItems(parent: PsiElement?): List<PsiElement> {
            val body = (parent as? PascalTypeDecl)?.typeRef?.classType ?: return emptyList()
            return PascalMembers.declaredMembersOf(body)
        }
    }
}
