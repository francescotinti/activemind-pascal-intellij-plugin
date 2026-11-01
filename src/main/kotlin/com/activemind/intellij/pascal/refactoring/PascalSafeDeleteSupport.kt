package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalConstDecl
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalQualifiedName
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.activemind.intellij.pascal.resolve.PascalDeclaredNames
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.openapi.module.Module
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.refactoring.safeDelete.NonCodeUsageSearchInfo
import com.intellij.refactoring.safeDelete.SafeDeleteProcessor
import com.intellij.refactoring.safeDelete.SafeDeleteProcessorDelegateBase
import com.intellij.usageView.UsageInfo
import com.intellij.util.containers.MultiMap

/**
 * Which declarations Safe Delete is offered on, and what else must go with each.
 *
 * Offered on a routine (either half), a type, a constant, a property, and a variable or field that
 * declares **one** name. `A, B: Integer` is a single declaration element, and every usage of `B`
 * resolves to the element that also declares `A`: the platform could neither search for one name nor
 * remove one of the two, so the user splits the declaration first. A parameter is not offered either:
 * removing one is Change Signature, because every call site has an argument to lose.
 */
internal object PascalSafeDeleteSupport {

    fun isAvailable(element: PsiElement): Boolean = when (element) {
        is PascalRoutineDecl, is PascalTypeDecl, is PascalConstDecl, is PascalPropertyDecl -> true
        is PascalVarDecl, is PascalFieldDecl -> PascalDeclaredNames.of(element).size == 1
        else -> false
    }

    /** The other half of a routine; for a class, every method body that names it as owner. */
    fun companions(element: PsiElement): List<PsiElement> = when (element) {
        is PascalRoutineDecl -> PascalRoutinePairs.counterpartsOf(element)
        is PascalTypeDecl -> methodBodiesOf(element)
        else -> emptyList()
    }

    /**
     * Properties of the enclosing class whose `read`, `write` or `stored` clause names [member].
     *
     * An accessor target is not a `PsiReference` today — `propertyAccessor` is a private rule and its
     * names are bare `qualifiedName` children of the property — so a usage search does not see it, and
     * without this a field could be deleted from under the property that reads it. Direct children
     * only, for the reason `PascalPropertyRouting` gives: the type sits one level down in a `typeRef`,
     * so the `qualifiedName`s at this level are the accessor targets and nothing else.
     */
    fun propertiesUsing(member: PascalNamedElement): List<PascalPropertyDecl> {
        val key = member.name?.toPascalKey() ?: return emptyList()
        val classType = PsiTreeUtil.getParentOfType(member, PascalClassType::class.java) ?: return emptyList()
        return PsiTreeUtil.findChildrenOfType(classType, PascalPropertyDecl::class.java)
            .filter { property ->
                property.children.any { it is PascalQualifiedName && it.text.trim().toPascalKey() == key }
            }
    }

    private fun methodBodiesOf(type: PascalTypeDecl): List<PsiElement> {
        val owner = type.name?.toPascalKey() ?: return emptyList()
        val file = type.containingFile ?: return emptyList()
        return PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java)
            .filter { it.block != null && PascalRoutinePairs.ownerOf(it)?.toPascalKey() == owner }
            .filter { !PsiTreeUtil.isAncestor(type, it, false) }
    }
}

/**
 * Safe Delete for Object Pascal, on the platform's processor.
 *
 * The processor does the search (`ReferencesSearch`, case-insensitively, because `PascalLanguage` says
 * so), shows the usages that would break, and deletes with `PsiElement.delete()`; this delegate tells it
 * what to search for, what else to delete, and the one kind of use the search cannot see.
 *
 * The two `findConflicts` overloads that take no `MultiMap` are deprecated and left alone; the
 * four-argument one is the one `preprocessUsages` calls.
 */
class PascalSafeDeleteProcessorDelegate : SafeDeleteProcessorDelegateBase() {

    override fun handlesElement(element: PsiElement): Boolean = PascalSafeDeleteSupport.isAvailable(element)

    /** A reference to either half of a routine is a reference to the routine. */
    override fun getElementsToSearch(
        element: PsiElement,
        module: Module?,
        allElementsToDelete: Collection<PsiElement>,
    ): Collection<PsiElement> = listOf(element) + PascalSafeDeleteSupport.companions(element)

    /**
     * The other half goes too, and a class takes its method bodies along: left behind, `TGone.Run`
     * would be a body whose owner no longer exists, reported as a usage of the type by its own
     * qualifier.
     */
    override fun getAdditionalElementsToDelete(
        element: PsiElement,
        allElementsToDelete: Collection<PsiElement>,
        askUser: Boolean,
    ): Collection<PsiElement> = PascalSafeDeleteSupport.companions(element).filter { it !in allElementsToDelete }

    override fun findUsages(
        element: PsiElement,
        allElementsToDelete: Array<PsiElement>,
        result: MutableList<in UsageInfo>,
    ): NonCodeUsageSearchInfo {
        // References from inside the deleted set — a recursive call, a body naming its own owner — are
        // skipped by the platform's inside-deleted condition, so they never block.
        SafeDeleteProcessor.findGenericElementUsages(element, result, allElementsToDelete)
        return NonCodeUsageSearchInfo(SafeDeleteProcessor.getDefaultInsideDeletedCondition(allElementsToDelete), element)
    }

    override fun findConflicts(
        element: PsiElement,
        allElementsToDelete: Array<PsiElement>,
        usages: Array<UsageInfo>,
        conflicts: MultiMap<PsiElement, String>,
    ) {
        val member = element as? PascalNamedElement ?: return
        PascalSafeDeleteSupport.propertiesUsing(member)
            .filter { it !in allElementsToDelete }
            .forEach { property ->
                conflicts.putValue(
                    property,
                    PascalBundle.message("refactoring.safeDelete.conflict.property", member.name.orEmpty(), property.name.orEmpty()),
                )
            }
    }

    override fun preprocessUsages(project: Project, usages: Array<UsageInfo>): Array<UsageInfo> = usages

    override fun prepareForDeletion(element: PsiElement) = Unit

    override fun isToSearchInComments(element: PsiElement): Boolean = false

    override fun setToSearchInComments(element: PsiElement, enabled: Boolean) = Unit

    override fun isToSearchForTextOccurrences(element: PsiElement): Boolean = false

    override fun setToSearchForTextOccurrences(element: PsiElement, enabled: Boolean) = Unit
}
