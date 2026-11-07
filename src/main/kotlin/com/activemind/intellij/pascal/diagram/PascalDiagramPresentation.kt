package com.activemind.intellij.pascal.diagram

import com.activemind.intellij.pascal.navigation.PascalStructureIcons
import com.activemind.intellij.pascal.navigation.PascalStructureText
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.types.PascalVisibility
import com.intellij.diagram.DiagramCategory
import com.intellij.diagram.VisibilityLevel
import com.intellij.openapi.application.ApplicationManager
import com.intellij.psi.PsiElement
import java.util.IdentityHashMap
import javax.swing.Icon

/**
 * Everything the canvas asks about a node or a member, computed once and read many times.
 *
 * IntelliJ IDEA 2026.3 forbids the read/write lock inside `paint()`, and the Diagrams plugin builds its node
 * components inside the paint (`DefaultUmlRenderer.tuneNode → DiagramNodeContainer.<init>`). From there it
 * asks the provider for the node's icon and title, for each member's label, icon, category and visibility —
 * and in 1.44.0 every one of those answers was computed from the PSI on the spot. On 2026.3 that read stubs
 * and indices without the lock: a hundred «Plugin to blame» errors per diagram, and a canvas with nothing on
 * it (`docs/HISTORY.md`, 1.44.1).
 *
 * This is the same shape JetBrains' own Java diagram has: `JavaUmlDataModel` precomputes a `JavaUmlNodeItems`
 * per node in `refreshDataModel`, and `JavaUmlElementManager` reads it back through `builder.dataModel`. The
 * rule is one line long: **[record] runs under the read action the model already holds when it rebuilds;
 * [nodeOf] and [itemOf] touch nothing but two maps.**
 *
 * Keyed by PSI identity. A PSI element is one instance for as long as its tree lives, and a reparse is
 * followed by `refreshDataModel`, which throws every node away and records everything again — so a lookup
 * miss means the canvas is asking about something the model never built, and the answer is "nothing", not a
 * read. [whenReadable] is the one concession: a miss is answered live **only** where a read is allowed
 * (tests, actions), never where it is not (the paint).
 */
internal class PascalDiagramPresentation {

    /** A class or interface on the canvas, as the canvas draws it. */
    class Node(
        val fqn: String,
        val name: String,
        val icon: Icon,
        val visibility: VisibilityLevel?,
        val items: List<PsiElement>,
    )

    /** One row inside a node, as the canvas draws it. */
    class Item(
        val label: String?,
        val icon: Icon?,
        val category: DiagramCategory?,
        val visibility: VisibilityLevel?,
    )

    private val nodes = IdentityHashMap<PsiElement, Node>()
    private val items = IdentityHashMap<PsiElement, Item>()

    /**
     * Computes and keeps the presentation of [declaration] and of every member it declares.
     *
     * Must be called with read access: it reads the stub for the name, the AST for the members, and
     * `PascalClassGraph` for the qualified name — all the things the paint may not.
     */
    fun record(declaration: PascalTypeDecl, fqn: String): Node {
        val node = describe(declaration, fqn)
        nodes[declaration] = node
        node.items.forEach { items[it] = describeItem(it) }
        return node
    }

    fun nodeOf(element: Any?): Node? = (element as? PsiElement)?.let { nodes[it] }

    fun itemOf(item: Any?): Item? = (item as? PsiElement)?.let { items[it] }

    fun clear() {
        nodes.clear()
        items.clear()
    }

    companion object {

        /**
         * The node's presentation, from the same three objects the Structure View renders with.
         *
         * `PascalStructureIcons`, `PascalStructureText` and `PascalVisibility` are the single definitions of
         * icon, label and visibility; this only decides *when* they run.
         */
        fun describe(declaration: PascalTypeDecl, fqn: String): Node = Node(
            fqn = fqn,
            name = declaration.name.orEmpty(),
            icon = PascalStructureIcons.forDeclaration(declaration),
            visibility = PascalDiagramVisibilityManager.levelOf(PascalVisibility.of(declaration)),
            items = PascalDiagramElementManager.liveNodeItems(declaration),
        )

        fun describeItem(item: PsiElement): Item = Item(
            label = PascalStructureText.describe(item),
            icon = PascalStructureIcons.forDeclaration(item),
            category = PascalDiagramCategories.categoryOf(item),
            visibility = PascalDiagramVisibilityManager.levelOf(PascalVisibility.of(item)),
        )

        /**
         * [compute] where a read is allowed, null where it is not.
         *
         * Inside the 2026.3 paint the lock is forbidden and `isReadAccessAllowed` is false, so a cache miss
         * there yields null — the platform draws the row without an icon or a label, as it does for its own
         * Java diagram when `JavaUmlDataModel.getItemIcon` finds nothing — instead of a logged error.
         */
        fun <T> whenReadable(compute: () -> T): T? =
            if (ApplicationManager.getApplication().isReadAccessAllowed) compute() else null
    }
}
