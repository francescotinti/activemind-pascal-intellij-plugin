package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalRecordType
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.types.PascalMembers
import com.activemind.intellij.pascal.types.PascalType
import com.activemind.intellij.pascal.types.PascalTypeInference
import com.activemind.intellij.pascal.types.PascalVisibility
import com.intellij.openapi.util.RecursionManager
import com.intellij.psi.PsiElement
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import com.intellij.psi.util.PsiModificationTracker
import com.intellij.psi.util.PsiTreeUtil

/**
 * The implicit `Self`: which type a method body belongs to, and which of its members it may name.
 *
 * `procedure TFoo.Bar;` in the implementation section has the unit above it, not the class, so the
 * lexical scope walk never meets `TFoo`'s members. Pascal nevertheless puts them in scope — after the
 * routine's own parameters and locals, before the rest of the unit — and this is where that rule lives.
 * It applies only to a routine whose heading is **qualified**: a heading written inside the class body
 * already has the body as a lexical ancestor, and a plain routine has no `Self` at all.
 */
object PascalMethodOwners {

    /** The type named by the qualifier of [routine]'s heading, or null when the heading is not qualified. */
    fun ownerTypeOf(routine: PascalRoutineDecl): PascalType.Named? =
        CachedValuesManager.getCachedValue(routine) {
            CachedValueProvider.Result.create(computeOwnerType(routine), PsiModificationTracker.MODIFICATION_COUNT)
        }

    private fun computeOwnerType(routine: PascalRoutineDecl): PascalType.Named? {
        // The reference on a routine declaration is exactly the owner segment of a qualified name
        // (`PascalTypeNameReferences.ownerSegmentOf`); an unqualified heading has none.
        val declaration = routine.reference?.resolve() as? PascalTypeDecl ?: return null
        return PascalTypeInference.namedTypeOf(declaration) as? PascalType.Named
    }

    /** The innermost method that [element] sits in: a routine with an owner, or null outside any. */
    fun enclosingMethodOf(element: PsiElement): PascalRoutineDecl? {
        var routine = PsiTreeUtil.getParentOfType(element.hostElement(), PascalRoutineDecl::class.java, false)
        while (routine != null) {
            if (ownerTypeOf(routine) != null) return routine
            routine = PsiTreeUtil.getParentOfType(routine, PascalRoutineDecl::class.java, true)
        }
        return null
    }

    /**
     * The members of [routine]'s owner that its body may name without a receiver.
     *
     * Everything the owner declares itself, whatever its visibility. From an ancestor: everything but
     * `strict private`, and `private` only when the ancestor is declared in the same unit — which is the
     * Pascal rule, and differs from the "from outside" filter used for `Obj.Member`. Nothing when
     * [origin] is the routine itself or sits in its heading: resolving the owner's name goes through
     * this very scope walk, and injecting there would recurse.
     */
    fun membersVisibleIn(routine: PascalRoutineDecl, origin: PsiElement): List<PascalNamedElement> {
        if (origin === routine) return emptyList()
        val heading = routine.routineHeading
        if (PsiTreeUtil.isAncestor(heading, origin, false)) return emptyList()

        return RecursionManager.doPreventingRecursion(routine, false) {
            val owner = ownerTypeOf(routine) ?: return@doPreventingRecursion emptyList()
            val ownerBody = owner.body
            val ownerFile = owner.declaration.containingFile

            PascalMembers.membersOf(owner, origin).filter { member ->
                val declaringBody = PsiTreeUtil.getParentOfType(
                    member as PsiElement,
                    PascalClassType::class.java,
                    PascalRecordType::class.java,
                )
                when {
                    declaringBody == null || declaringBody == ownerBody -> true
                    else -> when (PascalVisibility.of(member)) {
                        PascalVisibility.STRICT_PRIVATE -> false
                        PascalVisibility.PRIVATE -> member.containingFile == ownerFile
                        else -> true
                    }
                }
            }
        } ?: emptyList()
    }
}
