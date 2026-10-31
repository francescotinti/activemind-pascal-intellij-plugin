package com.activemind.intellij.pascal.diagram

import com.activemind.intellij.pascal.hierarchy.PascalClassGraph
import com.activemind.intellij.pascal.navigation.PascalStructureIcons
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.diagram.DiagramProvider
import com.intellij.diagram.PsiDiagramNode
import com.intellij.psi.PsiElement
import javax.swing.Icon

/**
 * One class or interface on the canvas.
 *
 * `PsiDiagramNode` is the right base rather than `DiagramNodeBase` because it holds its element through
 * a lazy holder: a diagram outlives the PSI it was built from — every edit reparses the file — and a
 * node that captured a `PascalTypeDecl` directly would be pointing at a dead tree after the first
 * keystroke.
 *
 * Typed on `PsiElement` rather than `PascalTypeDecl` for the reason recorded on
 * [PascalDiagramElementManager]: the diagram API erases its type parameter and hands these methods
 * whatever the user is pointing at. The constructor still only ever receives a type declaration.
 *
 * `getFQN()` is deliberately not overridden: it is `@ApiStatus.Internal` on `DiagramNodeBase`. The
 * public `getQualifiedName()` answers the same question and is what the diagram actually calls.
 */
internal class PascalDiagramNode(
    declaration: PascalTypeDecl,
    provider: DiagramProvider<PsiElement>,
) : PsiDiagramNode<PsiElement>(declaration, provider) {

    override fun getTooltip(): String = qualifiedName

    override fun getIcon(): Icon = PascalStructureIcons.forDeclaration(identifyingElement)

    override fun getQualifiedName(): String {
        val declaration = identifyingElement as? PascalTypeDecl ?: return ""
        return PascalClassGraph.getInstance(declaration.project).fqnOf(declaration)
    }
}
