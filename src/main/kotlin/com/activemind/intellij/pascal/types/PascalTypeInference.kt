package com.activemind.intellij.pascal.types

import com.activemind.intellij.pascal.psi.PascalArrayType
import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalParameter
import com.activemind.intellij.pascal.psi.PascalPointerType
import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalRecordType
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalSimpleType
import com.activemind.intellij.pascal.psi.PascalSpecializedType
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalTypeParam
import com.activemind.intellij.pascal.psi.PascalTypeRef
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil

/**
 * Works out the type of a declaration or expression.
 *
 * Deliberately shallow: it covers what member access needs (declared types, aliases, pointers,
 * arrays) and returns [PascalType.Unknown] elsewhere rather than guessing (CLAUDE.md §20.3).
 */
object PascalTypeInference {

    /** The primitive types of the compiler [element]'s project builds with (ADR-0005). */
    private fun primitivesOf(element: PsiElement): PascalPrimitiveTypes =
        com.activemind.intellij.pascal.toolchain.PascalCompilerDriver.forProject(element.project).primitives

    /** The type of what a declaration declares. */
    fun typeOfDeclaration(declaration: PsiElement): PascalType = when (declaration) {
        is PascalVarDecl -> declaration.typeRef?.let(::typeOfTypeRef) ?: PascalType.Unknown
        is PascalFieldDecl -> declaration.typeRef?.let(::typeOfTypeRef) ?: PascalType.Unknown
        // Without a type only in a lambda (Blaise): the closure type it is assigned to says what it is.
        is PascalParameter -> declaration.typeRef?.let(::typeOfTypeRef) ?: PascalLambdaParameters.typeOf(declaration)
        is PascalPropertyDecl -> declaration.typeRef?.let(::typeOfTypeRef) ?: PascalType.Unknown

        // For a function the interesting type is what it returns.
        is PascalRoutineDecl ->
            declaration.routineHeading?.typeRef?.let(::typeOfTypeRef) ?: PascalType.Unknown

        // `type TAlias = TOther;` — resolve through the alias.
        is PascalTypeDecl -> declaration.typeRef?.let(::typeOfTypeRef) ?: PascalType.Unknown

        else -> PascalType.Unknown
    }

    /**
     * The type an expression produces (CLAUDE.md §20.3).
     *
     * Deliberately narrow: a literal, a name, and a member-access chain. Everything else returns
     * [PascalType.Unknown], and callers are expected to treat that as "decline" rather than "guess" —
     * Introduce Variable, for instance, refuses to write a declaration it cannot type correctly.
     *
     * Arithmetic is not folded (`A + B` is Unknown even when both are Integer): the result type of an
     * operator depends on operand promotion rules and on operator overloads, and a plausible-looking answer
     * would be wrong exactly where it matters.
     */
    fun typeOfExpression(expression: PsiElement): PascalType? {
        literalTypeOf(expression)?.let { return it }

        val identifiers = expression.node.getChildren(null)
            .filter { it.elementType == PascalTypes.IDENTIFIER }
        // A single bare name, or the tail of a member chain: both are answered by member resolution, which
        // already knows how to walk `a.b.c`.
        if (identifiers.isNotEmpty() || expression.node.elementType == PascalTypes.IDENTIFIER) {
            com.activemind.intellij.pascal.resolve.PascalMemberResolution
                .typeOfExpressionOrNull(expression)
                ?.let { return it }
        }

        val onlyChild = expression.children.singleOrNull() ?: return PascalType.Unknown
        return typeOfExpression(onlyChild)
    }

    /** A literal types itself, which is the one case that needs no resolution at all. */
    private fun literalTypeOf(expression: PsiElement): PascalType? {
        val text = expression.text.trim()
        val single = expression.node.getChildren(null).singleOrNull()?.elementType
            ?: expression.node.elementType
        return when (single) {
            PascalTypes.INTEGER_LITERAL -> PascalType.Primitive(primitivesOf(expression).integerLiteral)
            PascalTypes.REAL_LITERAL -> PascalType.Primitive(primitivesOf(expression).realLiteral)
            PascalTypes.STRING_LITERAL ->
                // A one-character literal is a Char in Pascal, not a string.
                if (text.length == 3 && text.startsWith("'")) PascalType.Primitive(primitivesOf(expression).characterLiteral)
                else PascalType.Primitive("string")
            PascalTypes.CHAR_CODE_LITERAL -> PascalType.Primitive(primitivesOf(expression).characterLiteral)
            else -> null
        }
    }

    fun typeOfTypeRef(typeRef: PascalTypeRef): PascalType {
        typeRef.specializedType?.let { return typeOfSpecialization(it) }
        typeRef.pointerType?.let { pointer ->
            return PascalType.Pointer(pointer.typeRef?.let(::typeOfTypeRef) ?: PascalType.Unknown)
        }
        typeRef.arrayType?.let { array ->
            return PascalType.Array(array.typeRef?.let(::typeOfTypeRef) ?: PascalType.Unknown)
        }
        typeRef.classType?.let { return namedFromBody(it, "class") }
        typeRef.recordType?.let { return namedFromBody(it, "record") }
        typeRef.simpleType?.let { return typeOfSimpleType(it) }
        return PascalType.Unknown
    }

    private fun namedFromBody(body: PsiElement, kind: String): PascalType {
        // An anonymous class/record body: the enclosing typeDecl gives it a name when present.
        val owner = PsiTreeUtil.getParentOfType(body, PascalTypeDecl::class.java)
        val name = owner?.name ?: kind
        return PascalType.Named(name, owner ?: body, body)
    }

    private fun typeOfSimpleType(simpleType: PascalSimpleType): PascalType {
        val text = simpleType.text.trim()
        val key = text.substringAfterLast('.').toPascalKey()
        if (key in primitivesOf(simpleType).names) return PascalType.Primitive(text)

        // A type mention carries a reference; following it gives the declaration.
        val target = simpleType.reference?.resolve()
        if (target is PascalTypeParam) {
            return PascalType.TypeParameter(target.name ?: text, target)
        }
        val declaration = target as? PascalTypeDecl ?: return PascalType.UnresolvedNamed(text)
        return namedTypeOf(declaration)
    }

    /**
     * `specialize TList<Integer>` — the generic's declaration plus the bound arguments.
     *
     * Falls back to the bare generic when the name does not resolve, so incomplete code still offers
     * whatever is known instead of collapsing to Unknown.
     */
    fun typeOfSpecialization(specialized: PascalSpecializedType): PascalType {
        val arguments = specialized.typeArguments?.typeRefList.orEmpty().map(::typeOfTypeRef)
        val declaration = specialized.reference?.resolve() as? PascalTypeDecl
            ?: return PascalType.UnresolvedNamed(specialized.qualifiedName?.text?.trim().orEmpty())

        val generic = namedTypeOf(declaration) as? PascalType.Named
            ?: return PascalType.UnresolvedNamed(declaration.name.orEmpty())
        return PascalType.Specialized(
            generic = generic,
            substitution = PascalSubstitution.of(declaration, arguments),
            arguments = arguments,
        )
    }

    /** The [PascalType.Named] for a `typeDecl`, following aliases to the type that has members. */
    fun namedTypeOf(declaration: PascalTypeDecl, depth: Int = 0): PascalType {
        if (depth > MAX_ALIAS_DEPTH) return PascalType.Unknown // guards against cyclic aliases

        // Answer from the stub when it can be trusted to be complete: the declaration carries its own
        // body and inherits nothing, so its members are exactly the stub's children. Reading `typeRef`
        // below would load the file's AST, which is the parse this whole layer exists to avoid.
        // An alias must still be followed, and ancestors must still be walked, so both fall through.
        namedTypeFromStub(declaration)?.let { return it }

        val typeRef = declaration.typeRef ?: return PascalType.Unknown
        val body = typeRef.classType ?: typeRef.recordType
        if (body != null) {
            return PascalType.Named(declaration.name ?: "?", declaration, body)
        }

        // Alias: `type TId = Integer;` or `type TOther = TSomething;`
        val aliased = typeRef.simpleType?.let { simple ->
            val key = simple.text.trim().substringAfterLast('.').toPascalKey()
            if (key in primitivesOf(simple).names) return PascalType.Primitive(simple.text.trim())
            (simple.reference?.resolve() as? PascalTypeDecl)?.let { namedTypeOf(it, depth + 1) }
        }
        return aliased ?: PascalType.Named(declaration.name ?: "?", declaration, null)
    }

    private fun namedTypeFromStub(declaration: PascalTypeDecl): PascalType? {
        val stub = (declaration as? com.intellij.psi.StubBasedPsiElement<*>)?.stub
            as? com.activemind.intellij.pascal.stubs.PascalDeclarationStub<*> ?: return null
        if (!stub.declaresBody || stub.ancestorNames.isNotEmpty()) return null
        return PascalType.Named(stub.names.firstOrNull() ?: declaration.name ?: "?", declaration, null)
    }

    private const val MAX_ALIAS_DEPTH = 20
}
