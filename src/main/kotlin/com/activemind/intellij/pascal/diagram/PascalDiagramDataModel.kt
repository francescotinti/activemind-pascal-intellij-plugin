package com.activemind.intellij.pascal.diagram

import com.activemind.intellij.pascal.hierarchy.PascalClassGraph
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.diagram.DiagramDataModel
import com.intellij.diagram.DiagramEdge
import com.intellij.diagram.DiagramNode
import com.intellij.diagram.DiagramProvider
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.ModificationTracker
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiModificationTracker

/**
 * The nodes and edges on the canvas, which is all this class is.
 *
 * Every decision about *what* the hierarchy contains belongs to [PascalClassGraph]; this is the
 * adapter that hands the answer to the Diagrams plugin. The split is not tidiness: a `DiagramDataModel`
 * cannot be built in a light test, and logic living here would be logic that ships untested.
 *
 * The model seeds itself with **every class of the project**, which is what was asked for — the view
 * exists to answer "what is in here and how does it fit together" about a codebase nobody has read
 * yet. Nodes are keyed by the same fully qualified name a saved diagram persists, so adding a class
 * twice — by refreshing, or by the user dropping it on the canvas — cannot produce two nodes for one
 * declaration.
 *
 * `getRemovedElements()` and `getRemovedEdges()` are left alone on purpose: both are
 * `@ApiStatus.Experimental`, which CLAUDE.md §0 rule 5 rules out.
 */
internal class PascalDiagramDataModel(
    project: Project,
    provider: DiagramProvider<PsiElement>,
    private val seed: PascalTypeDecl?,
) : DiagramDataModel<PsiElement>(project, provider) {

    private val nodes = LinkedHashMap<String, PascalDiagramNode>()
    private val edges = mutableListOf<PascalDiagramEdge>()

    /**
     * What the canvas reads while it paints, filled by [rebuild] under the read action the platform holds
     * then, and never computed at paint time — see [PascalDiagramPresentation] for why that matters on
     * 2026.3. The element manager reaches it through `builder.dataModel`, the visibility manager is handed
     * it below, the content manager asks [isCollapsed].
     */
    val presentation = PascalDiagramPresentation()

    /**
     * Classes whose members are hidden, by fully qualified name.
     *
     * Keyed by name and not by node so the choice survives [rebuild], which throws every node away and
     * builds new ones on each refresh. Collapsing a class and then typing a character would otherwise
     * expand it again.
     */
    private val collapsed = mutableSetOf<String>()

    /**
     * Whether a class added *after* a "collapse all" starts collapsed too.
     *
     * Without it, "collapse all" would be undone by the next refresh for every node the rebuild
     * recreates — which is all of them.
     */
    private var collapseByDefault = false

    init {
        // The visibility manager is created per model by the platform (`provider.createVisibilityManager()`)
        // and asked for a member's level inside the paint; the same hand-over the platform does for the
        // content manager with `setDataModel`.
        (visibilityManager as? PascalDiagramVisibilityManager)?.presentation = presentation
        rebuild()
    }

    /** Whether [element]'s members are currently hidden. */
    fun isCollapsed(element: PsiElement?): Boolean {
        val fqn = fqnOf(element) ?: return false
        return fqn in collapsed
    }

    fun setCollapsed(element: PsiElement?, value: Boolean) {
        val fqn = fqnOf(element) ?: return
        if (value) collapsed += fqn else collapsed -= fqn
    }

    /**
     * The qualified name the canvas is asking about, **from the cache**.
     *
     * `isInCategory` reaches here from inside `paint()` for every row of every node; computing the name
     * there reads a stub and an index without the lock, which is the 2026.3 error storm. A declaration the
     * model never recorded is answered live only where a read is allowed.
     */
    private fun fqnOf(element: PsiElement?): String? {
        val declaration = element as? PascalTypeDecl ?: return null
        presentation.nodeOf(declaration)?.let { return it.fqn }
        return PascalDiagramPresentation.whenReadable { graph().fqnOf(declaration) }
    }

    fun collapseAll() {
        collapseByDefault = true
        collapsed += nodes.keys
    }

    fun expandAll() {
        collapseByDefault = false
        collapsed.clear()
    }

    /** True when every class on the canvas is collapsed, which is what a toggle's state reflects. */
    val isEverythingCollapsed: Boolean
        get() = nodes.isNotEmpty() && collapsed.containsAll(nodes.keys)

    override fun getNodes(): Collection<PascalDiagramNode> = nodes.values

    override fun getEdges(): Collection<DiagramEdge<PsiElement>> = edges

    override fun getNodeName(node: DiagramNode<PsiElement>): String =
        (node as? PascalDiagramNode)?.name
            ?: PascalDiagramPresentation.whenReadable { (node.identifyingElement as? PascalNamedElement)?.name }.orEmpty()

    /**
     * Only a class-like type declaration becomes a node, whatever is dropped on the canvas.
     *
     * The parameter is `PsiElement` because the diagram API erases its type parameter — see
     * [PascalDiagramElementManager] — so this is reachable with a member or a file.
     */
    override fun addElement(element: PsiElement?): DiagramNode<PsiElement>? {
        val declaration = element as? PascalTypeDecl ?: return null
        if (!graph().isClassLike(declaration)) return null
        return nodeFor(declaration)
    }

    override fun refreshDataModel() {
        rebuild()
    }

    /**
     * A PSI change is exactly what invalidates this diagram, and the only thing that does.
     *
     * Renaming a class, adding a field, changing a heritage clause — all of them bump this counter, and
     * nothing else needs to be tracked, so the diagram refreshes when the code changes and never
     * because of anything else.
     */
    override fun getModificationTracker(): ModificationTracker =
        PsiModificationTracker.getInstance(project)

    override fun dispose() {
        nodes.clear()
        edges.clear()
    }

    private fun rebuild() {
        nodes.clear()
        edges.clear()
        presentation.clear()
        if (DumbService.isDumb(project)) return

        val graph = graph()
        val classes = graph.classesOf().toMutableList()
        // The class the diagram was opened on comes first and is kept even if it is somehow outside the
        // enumeration — a type in a file that is open but not yet indexed, for instance. Opening a
        // diagram on a class and not finding it there would be the one unambiguous bug.
        seed?.takeIf { graph.isClassLike(it) && classes.none { other -> other == it } }?.let { classes.add(0, it) }

        classes.forEach { nodeFor(it) }

        classes.forEach { declaration ->
            val source = nodes[graph.fqnOf(declaration)] ?: return@forEach
            graph.supertypesOf(declaration).forEach { edge ->
                val targetDeclaration = edge.supertype.declaration ?: return@forEach
                val target = nodes[graph.fqnOf(targetDeclaration)] ?: return@forEach
                edges += PascalDiagramEdge(source, target, PascalDiagramEdge.relationshipFor(edge.relation))
            }
        }
    }

    private fun nodeFor(declaration: PascalTypeDecl): PascalDiagramNode {
        val fqn = graph().fqnOf(declaration)
        if (collapseByDefault) collapsed += fqn
        return nodes.getOrPut(fqn) { PascalDiagramNode(declaration, provider, presentation.record(declaration, fqn)) }
    }

    private fun graph(): PascalClassGraph = PascalClassGraph.getInstance(project)
}
