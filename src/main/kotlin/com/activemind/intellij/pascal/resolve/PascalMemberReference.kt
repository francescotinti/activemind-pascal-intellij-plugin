package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.types.PascalMembers
import com.activemind.intellij.pascal.types.PascalType
import com.activemind.intellij.pascal.types.PascalTypeInference
import com.intellij.psi.PsiElement

/**
 * Resolution of `receiver.member`.
 *
 * The receiver's type is inferred, then the member is looked up on that type (including inherited
 * members). Returns null rather than guessing when the type is unknown, so an unresolved member is
 * reported honestly instead of pointing at the wrong declaration.
 */
object PascalMemberResolution {

    /** Resolves [memberName] against the type of [receiver]. */
    fun resolveMember(receiver: PsiElement, memberName: String): PascalNamedElement? {
        val type = typeOfReceiver(receiver) ?: return null
        // Resolve to the member even when it is private, so Ctrl+Click still explains the code the
        // user is reading; visibility is what filters COMPLETION, where offering an inaccessible
        // member would suggest code that cannot compile.
        return PascalMembers.findMember(type, memberName)
    }

    fun membersOfReceiver(receiver: PsiElement): List<PascalNamedElement> {
        val type = typeOfReceiver(receiver) ?: return emptyList()
        return PascalMembers.accessibleMembersOf(type, receiver)
    }

    /**
     * Accessible members of an arbitrary expression, used by `with`.
     *
     * [accessSite] decides visibility, so a `with` inside the declaring type still sees private
     * members while one outside does not.
     */
    fun membersOfExpression(
        expression: PsiElement,
        accessSite: PsiElement,
        resolutionOrigin: PsiElement = expression,
    ): List<PascalNamedElement> {
        val type = typeOfReceiver(expression, resolutionOrigin) ?: return emptyList()
        return PascalMembers.accessibleMembersOf(type, accessSite)
    }

    /**
     * The type of an expression used as a receiver.
     *
     * Only the shapes member access actually needs: a plain identifier (resolved through the
     * scope chain, then typed from its declaration) and a dereference.
     */
    private fun typeOfReceiver(
        receiver: PsiElement,
        resolutionOrigin: PsiElement = receiver,
    ): PascalType? {
        val identifier = receiver.node
            ?.getChildren(null)
            ?.lastOrNull { it.elementType == PascalTypes.IDENTIFIER }
            ?.psi
            ?: receiver.takeIf { it.node?.elementType == PascalTypes.IDENTIFIER }
            ?: return null

        // Resolve from [resolutionOrigin], not from the receiver itself: for a `with` receiver the
        // origin is the scope OUTSIDE the with, otherwise typing the receiver would walk back into
        // the same with statement and recurse forever.
        val declaration = PascalScopes.resolve(resolutionOrigin, identifier.text) ?: return null
        val type = PascalTypeInference.typeOfDeclaration(declaration as PsiElement)
        return type.takeUnless { it is PascalType.Unknown || it is PascalType.Error }
    }
}
