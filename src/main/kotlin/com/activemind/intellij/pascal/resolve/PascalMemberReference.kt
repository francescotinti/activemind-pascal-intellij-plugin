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
        return PascalMembers.findMember(type, memberName, receiver)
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

    /** The type of an arbitrary expression, or null when it cannot be worked out. Public entry point. */
    fun typeOfExpressionOrNull(expression: PsiElement): PascalType? = typeOfReceiver(expression)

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
            // `TBox<Int32>.Create`, `TBox<>.Create`: the receiver is a specialization, and the name that types
            // it is inside its qualified name. Only a plain name: a unit-qualified one is not typed here.
            ?: receiver.takeIf { it.node?.elementType == PascalTypes.SPECIALIZE_EXPR }
                ?.node?.findChildByType(PascalTypes.QUALIFIED_NAME)
                ?.getChildren(null)?.singleOrNull { it.elementType == PascalTypes.IDENTIFIER }?.psi
            ?: return null

        // In a chain `a.b.c` the receiver of `.c` is the leaf `b`, which is a MEMBER of `a` and
        // not a name in the lexical scope. Type it through its own receiver first; only fall back
        // to the scope chain when there is no preceding dot.
        precedingReceiverOf(identifier)?.let { outer ->
            val outerType = typeOfReceiver(outer, resolutionOrigin) ?: return null
            val member = PascalMembers.findMember(outerType, identifier.text, identifier) ?: return null
            return typeOfMemberIn(outerType, member as PsiElement)
                .takeUnless { it is PascalType.Unknown || it is PascalType.Error }
        }

        // Resolve from [resolutionOrigin], not from the receiver itself: for a `with` receiver the
        // origin is the scope OUTSIDE the with, otherwise typing the receiver would walk back into
        // the same with statement and recurse forever.
        val declaration = PascalScopes.resolve(resolutionOrigin, identifier.text) ?: return null
        val type = PascalTypeInference.typeOfDeclaration(declaration as PsiElement)
        return type.takeUnless { it is PascalType.Unknown || it is PascalType.Error }
    }

    /**
     * The type of [member] as seen through [receiverType].
     *
     * The declaration is shared by every specialization of a generic — `Item: T` exists once — so the
     * receiver's substitution is what makes `TBox<TPerson>.Item` a `TPerson` and
     * `TBox<TCar>.Item` a `TCar`. Applied here, at the single point where a member's type is
     * computed, rather than threaded through the whole member API.
     */
    fun typeOfMemberIn(receiverType: PascalType, member: PsiElement): PascalType {
        val declared = PascalTypeInference.typeOfDeclaration(member)
        val substitution = (receiverType as? PascalType.Specialized)?.substitution
            ?: return declared
        return substitution.apply(declared)
    }

    /**
     * The expression to the left of the dot that precedes [identifier], if any.
     *
     * `postfixOp` is a private grammar rule, so a chain is one flat `postfixExpr` whose children
     * are `receiver DOT IDENTIFIER DOT IDENTIFIER…`; the preceding receiver is therefore the
     * sibling before the dot that sits before this identifier.
     */
    private fun precedingReceiverOf(identifier: PsiElement): PsiElement? {
        val siblings = identifier.parent?.node?.getChildren(null) ?: return null
        val index = siblings.indexOfFirst { it.psi === identifier }
        if (index < 1 || siblings[index - 1].elementType != PascalTypes.DOT) return null
        // `F(x).b.c`, `a.F(x).b.c`: what stands before the dot is the argument list, and what types the receiver
        // is the name that is called — its declaration is the routine, whose type is what it returns.
        return siblings.take(index - 1).lastOrNull { it.psi != null && it.elementType != PascalTypes.ARGUMENT_LIST }?.psi
    }
}
