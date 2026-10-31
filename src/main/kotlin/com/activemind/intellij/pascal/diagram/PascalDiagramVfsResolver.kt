package com.activemind.intellij.pascal.diagram

import com.activemind.intellij.pascal.hierarchy.PascalClassGraph
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.diagram.DiagramVfsResolver
import com.intellij.openapi.project.Project

/**
 * How a saved diagram finds its classes again.
 *
 * A `.uml` file stores strings, not PSI, so this is the identity the diagram persists by. It is
 * `Unit.TType` rather than a file path and offset: a path breaks when the unit is renamed by the
 * refactoring this plugin already ships, and an offset breaks on the next keystroke.
 *
 * Both halves go through [PascalClassGraph], which answers from stubs, so reopening a diagram of a
 * hundred nodes does not parse a hundred files.
 */
internal class PascalDiagramVfsResolver : DiagramVfsResolver<PascalTypeDecl> {

    override fun getQualifiedName(element: PascalTypeDecl?): String? =
        element?.let { PascalClassGraph.getInstance(it.project).fqnOf(it) }

    override fun resolveElementByFQN(fqn: String, project: Project): PascalTypeDecl? =
        PascalClassGraph.getInstance(project).declarationFor(fqn)
}
