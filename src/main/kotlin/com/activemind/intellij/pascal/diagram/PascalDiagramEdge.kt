package com.activemind.intellij.pascal.diagram

import com.activemind.intellij.pascal.hierarchy.PascalRelation
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.diagram.DiagramEdgeBase
import com.intellij.diagram.DiagramNode
import com.intellij.diagram.DiagramRelationshipInfo
import com.intellij.diagram.DiagramRelationships

/**
 * One arrow between two classes.
 *
 * The three UML relationships Object Pascal needs already exist as platform constants, so nothing is
 * drawn by hand: a solid arrow with a hollow head for inheritance, a dashed one for implementing an
 * interface. A reader who knows UML reads this diagram without being taught anything, which is the
 * whole reason for using the platform's diagrams rather than painting boxes.
 *
 * `class(TBase, IStore)` is one flat clause in the grammar, so the distinction drawn here is the one
 * `PascalHeritageResolver` proved — never one inferred from an `I` prefix.
 */
internal class PascalDiagramEdge(
    source: DiagramNode<PascalTypeDecl>,
    target: DiagramNode<PascalTypeDecl>,
    relationship: DiagramRelationshipInfo,
) : DiagramEdgeBase<PascalTypeDecl>(source, target, relationship) {

    companion object {
        fun relationshipFor(relation: PascalRelation): DiagramRelationshipInfo = when (relation) {
            PascalRelation.EXTENDS -> DiagramRelationships.GENERALIZATION
            PascalRelation.EXTENDS_INTERFACE -> DiagramRelationships.INTERFACE_GENERALIZATION
            PascalRelation.IMPLEMENTS -> DiagramRelationships.REALIZATION
            // Not inheritance: the ancestor could not be proved to be a class or an interface, and a
            // generalization arrow would assert a relation nobody checked. A dependency says "this
            // names that", which is all that is known.
            PascalRelation.UNCLASSIFIED -> DiagramRelationships.DEPENDENCY
        }
    }
}
