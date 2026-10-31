package com.activemind.intellij.pascal.diagram

import com.activemind.intellij.pascal.hierarchy.PascalClassGraph
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.diagram.DiagramVfsResolver
import com.intellij.psi.PsiElement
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
internal class PascalDiagramVfsResolver : DiagramVfsResolver<PsiElement> {

    /**
     * Null for anything that is not a type declaration.
     *
     * The signature says `PsiElement` because the diagram API erases its type parameter and calls this
     * with whatever is selected — see [PascalDiagramElementManager]. A member has no place in a saved
     * diagram, so it has no qualified name here either.
     */
    override fun getQualifiedName(element: PsiElement?): String? =
        (element as? PascalTypeDecl)?.let { PascalClassGraph.getInstance(it.project).fqnOf(it) }

    override fun resolveElementByFQN(fqn: String, project: Project): PsiElement? =
        PascalClassGraph.getInstance(project).declarationFor(fqn)
}
