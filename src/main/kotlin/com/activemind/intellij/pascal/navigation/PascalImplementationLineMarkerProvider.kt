package com.activemind.intellij.pascal.navigation

import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.resolve.PascalImplementationMapping
import com.intellij.codeInsight.daemon.RelatedItemLineMarkerInfo
import com.intellij.codeInsight.navigation.NavigationGutterIconBuilder
import com.intellij.icons.AllIcons
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil

/**
 * Gutter icon linking a class member to the interface member it implements.
 *
 * Only implementation → contract is offered. The reverse direction would require finding every
 * class in the project that lists the interface, i.e. a project-wide scan, which CLAUDE.md §12.5
 * forbids without an index.
 */
class PascalImplementationLineMarkerProvider :
    com.intellij.codeInsight.daemon.RelatedItemLineMarkerProvider() {

    override fun collectNavigationMarkers(
        element: PsiElement,
        result: MutableCollection<in RelatedItemLineMarkerInfo<*>>,
    ) {
        // The platform requires markers to be anchored on a LEAF, never on a composite element.
        if (element.node?.elementType != PascalTypes.IDENTIFIER) return

        val member = PsiTreeUtil.getParentOfType(element, PascalNamedElement::class.java) ?: return
        if (member.nameIdentifier !== element) return

        val contracts = PascalImplementationMapping.interfaceMembersImplementedBy(member)
        if (contracts.isEmpty()) return

        result.add(
            NavigationGutterIconBuilder.create(AllIcons.Gutter.ImplementingMethod)
                .setTargets(contracts.map { it as PsiElement })
                .setTooltipText("Implements interface member")
                .createLineMarkerInfo(element)
        )
    }
}
