package com.activemind.intellij.pascal.hierarchy

import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.ide.hierarchy.HierarchyNodeDescriptor
import com.intellij.ide.hierarchy.HierarchyTreeStructure
import com.intellij.openapi.project.Project

/**
 * How deep any of these walks may go before it decides the code is cyclic.
 *
 * A cycle is illegal Pascal that the parser still accepts, because it does not resolve: `TA =
 * class(TB)` beside `TB = class(TA)` is a file halfway through being edited, not a file to crash on.
 * The same bound, for the same reason, as `PascalMembers.inheritedMembers`.
 */
private const val MAX_DEPTH = 20

/** The ancestors of a type, upwards. */
internal class PascalSupertypesHierarchyTreeStructure(
    project: Project,
    declaration: PascalTypeDecl,
) : HierarchyTreeStructure(project, PascalHierarchyNodeDescriptor(project, null, declaration, true)) {

    override fun buildChildren(descriptor: HierarchyNodeDescriptor): Array<Any> {
        val declaration = (descriptor as? PascalHierarchyNodeDescriptor)?.typeDeclaration
            ?: return emptyArray()

        return PascalClassGraph.getInstance(myProject)
            .supertypesOf(declaration)
            // Only ancestors that resolved can be expanded. An unresolvable one is reported by the
            // diagram, which can draw a leaf; a tree row that expands into nothing is just a dead end.
            .mapNotNull { it.supertype.declaration }
            .distinct()
            .map { PascalHierarchyNodeDescriptor(myProject, descriptor, it, false) }
            .toTypedArray()
    }
}

/** The types that derive from a type, downwards. */
internal class PascalSubtypesHierarchyTreeStructure(
    project: Project,
    declaration: PascalTypeDecl,
) : HierarchyTreeStructure(project, PascalHierarchyNodeDescriptor(project, null, declaration, true)) {

    override fun buildChildren(descriptor: HierarchyNodeDescriptor): Array<Any> {
        val declaration = (descriptor as? PascalHierarchyNodeDescriptor)?.typeDeclaration
            ?: return emptyArray()

        return PascalClassGraph.getInstance(myProject)
            .subtypesOf(declaration)
            .map { PascalHierarchyNodeDescriptor(myProject, descriptor, it, false) }
            .toTypedArray()
    }
}

/**
 * The combined view: the chain up to the root ancestor, then everything below the target.
 *
 * The same shape Java's Class Hierarchy has, and it is the shape that answers the question people
 * actually open this for — "where does this sit?" — because it shows the context above and the
 * consequences below in one tree.
 *
 * The chain is computed once, when the structure is built, from the target upwards. Rebuilding it per
 * node would re-resolve the same ancestors on every expansion.
 */
internal class PascalTypeHierarchyTreeStructure private constructor(
    project: Project,
    root: PascalTypeDecl,
    private val chain: List<PascalTypeDecl>,
    private val target: PascalTypeDecl,
) : HierarchyTreeStructure(project, PascalHierarchyNodeDescriptor(project, null, root, root == target)) {

    override fun buildChildren(descriptor: HierarchyNodeDescriptor): Array<Any> {
        val declaration = (descriptor as? PascalHierarchyNodeDescriptor)?.typeDeclaration
            ?: return emptyArray()

        val graph = PascalClassGraph.getInstance(myProject)

        // Above the target the tree is a single line — the ancestors it actually has — so showing every
        // sibling subtype of every ancestor would bury the target in a tree about other people's code.
        val indexInChain = chain.indexOfFirst { it == declaration }
        val children = if (indexInChain >= 0 && indexInChain < chain.size - 1) {
            listOf(chain[indexInChain + 1])
        } else {
            graph.subtypesOf(declaration)
        }

        return children
            .map { PascalHierarchyNodeDescriptor(myProject, descriptor, it, it == target) }
            .toTypedArray()
    }

    companion object {
        fun of(project: Project, target: PascalTypeDecl): PascalTypeHierarchyTreeStructure {
            val chain = ancestorChainOf(project, target)
            return PascalTypeHierarchyTreeStructure(project, chain.first(), chain, target)
        }

        /**
         * From the topmost resolvable ancestor down to [target], inclusive.
         *
         * Stops at the first ancestor that does not resolve or is not in the project, which is where
         * the user's own code ends: `TObject` lives in the RTL and is deliberately outside
         * `projectScope`, so a chain that tried to include it would be a chain into a library the view
         * has nothing to say about.
         */
        private fun ancestorChainOf(project: Project, target: PascalTypeDecl): List<PascalTypeDecl> {
            val graph = PascalClassGraph.getInstance(project)
            val chain = ArrayDeque<PascalTypeDecl>()
            val visited = mutableSetOf<String>()
            var current: PascalTypeDecl? = target

            while (current != null && chain.size < MAX_DEPTH) {
                val key = current.name?.toPascalKey() ?: break
                if (!visited.add(key)) break
                chain.addFirst(current)
                current = graph.supertypesOf(current)
                    .firstOrNull { it.relation == PascalRelation.EXTENDS || it.relation == PascalRelation.EXTENDS_INTERFACE }
                    ?.supertype
                    ?.declaration
            }
            return chain.toList().ifEmpty { listOf(target) }
        }
    }
}
