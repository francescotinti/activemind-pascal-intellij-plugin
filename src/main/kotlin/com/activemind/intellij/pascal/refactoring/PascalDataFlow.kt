package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.psi.PascalArgumentList
import com.activemind.intellij.pascal.psi.PascalAssignmentOrCall
import com.activemind.intellij.pascal.psi.PascalExpr
import com.activemind.intellij.pascal.psi.PascalForStatement
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalParameter
import com.activemind.intellij.pascal.psi.PascalPostfixExpr
import com.activemind.intellij.pascal.psi.PascalReferenceExpr
import com.activemind.intellij.pascal.psi.PascalRepeatStatement
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.activemind.intellij.pascal.psi.PascalWhileStatement
import com.activemind.intellij.pascal.resolve.PascalMemberResolution
import com.activemind.intellij.pascal.resolve.PascalOverloads
import com.activemind.intellij.pascal.resolve.PascalScopes
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiPolyVariantReference
import com.intellij.psi.util.PsiTreeUtil

/** A variable the selection touches, and what the new routine has to do about it. */
data class PascalFlowVariable(
    val name: String,
    val declaration: PascalNamedElement,
    val role: Role,
) {
    enum class Role {
        /** Read only: passed by value. */
        INPUT,

        /** Written, and the rest of the body still needs the value: passed by `var`. */
        VAR,

        /** Written before being read, and never needed again: a local of the new routine. */
        LOCAL,
    }
}

/**
 * Which variables a selection reads and writes, and what each becomes.
 *
 * Deliberately not a data-flow analysis in the compiler's sense: there is no control flow here, only the
 * **order of occurrence** in the selection and whether the variable is used elsewhere in the body. That
 * is enough to be right in the common cases and conservative in the rest — a `var` parameter where a
 * value would have done costs nothing; a value parameter where `var` was needed silently drops a write.
 *
 * Occurrences are the heads of reference chains (`X` in `X.Field[i]`) and the control variable of a
 * `for`, resolved through the scope so that a shadowing local is told from its namesake. Only
 * declarations **inside the enclosing routine and outside the selection** matter: unit-level names, the
 * owner's members (the implicit `Self`), imported symbols and builtins are visible to the new routine as
 * they are to the old one.
 */
object PascalDataFlow {

    private enum class Access { READ, WRITE }

    /**
     * The variables of [container] that [selection] touches, in order of first occurrence.
     *
     * [container] is the routine (or a program's main block) the selection sits in; [insideLoop] says
     * whether a loop encloses the selection within it, in which case any use outside the selection may
     * follow it on the next iteration and counts as "used afterwards".
     */
    fun classify(
        selection: List<PsiElement>,
        container: PsiElement,
        insideLoop: Boolean,
    ): List<PascalFlowVariable> {
        val selectionStart = selection.first().textRange.startOffset
        val selectionEnd = selection.last().textRange.endOffset
        val accesses = LinkedHashMap<String, MutableList<Access>>()
        val declarations = HashMap<String, PascalNamedElement>()

        occurrencesIn(selection).forEach { (identifier, access) ->
            val declaration = declarationOf(identifier, container, selectionStart, selectionEnd) ?: return@forEach
            val key = identifier.text.toPascalKey()
            declarations.putIfAbsent(key, declaration)
            accesses.getOrPut(key) { mutableListOf() }.add(access)
        }

        return accesses.map { (key, history) ->
            val declaration = declarations.getValue(key)
            val usedElsewhere = usedOutside(key, declaration, container, selectionStart, selectionEnd, insideLoop)
            val writes = history.any { it == Access.WRITE }
            val writtenFirst = history.first() == Access.WRITE
            val role = when {
                !writes -> PascalFlowVariable.Role.INPUT
                usedElsewhere -> PascalFlowVariable.Role.VAR
                writtenFirst -> PascalFlowVariable.Role.LOCAL
                else -> PascalFlowVariable.Role.INPUT
            }
            PascalFlowVariable(nameAsDeclared(declaration, key), declaration, role)
        }
    }

    // ---------------------------------------------------------------- occurrences

    private class Occurrence(val identifier: PsiElement, val access: Access, val order: Int)

    /**
     * Every occurrence, in **evaluation** order rather than textual order: in `Total := Total + I` the
     * right side is read before the left side is written, so the write sorts at the end of the statement.
     * An argument passed by `var` is both read and written — the callee may do either — and a builtin
     * such as `Inc(X)` certainly does both.
     */
    private fun occurrencesIn(selection: List<PsiElement>): List<Pair<PsiElement, Access>> {
        val result = mutableListOf<Occurrence>()
        selection.forEach { root ->
            PsiTreeUtil.processElements(root) { element ->
                when (element) {
                    is PascalReferenceExpr -> result += occurrencesOf(element)
                    is PascalForStatement -> element.qualifiedName?.node?.findChildByType(PascalTypes.IDENTIFIER)?.psi
                        ?.let { result += Occurrence(it, Access.WRITE, it.textRange.startOffset) }
                }
                true
            }
        }
        return result.sortedBy { it.order }.map { it.identifier to it.access }
    }

    private fun occurrencesOf(reference: PascalReferenceExpr): List<Occurrence> {
        val head = outermostChain(reference)
        val identifier = reference.identifier
        val at = identifier.textRange.startOffset

        // `X := …`, `X[i] := …`, `X^.F := …`: the head of the left side is written, after the right side
        // is evaluated. `X[i] := …` also reads X to find the slot, so a partial write is read-then-write.
        val assignment = head.parent as? PascalAssignmentOrCall
        if (assignment != null && assignment.exprList.size == 2 && assignment.exprList[0] === head &&
            assignment.node.findChildByType(com.activemind.intellij.pascal.psi.PascalTokenSets.ASSIGNMENT_OPERATORS) != null
        ) {
            val write = Occurrence(identifier, Access.WRITE, assignment.textRange.endOffset)
            return if (head === reference) listOf(write) else listOf(Occurrence(identifier, Access.READ, at), write)
        }

        // An argument: read, and written too when the parameter it lands on is `var` or `out`.
        val list = head.parent as? PascalArgumentList
        if (list != null && parameterIsWritable(list, list.exprList.indexOf(head))) {
            return listOf(Occurrence(identifier, Access.READ, at), Occurrence(identifier, Access.WRITE, list.textRange.endOffset))
        }
        return listOf(Occurrence(identifier, Access.READ, at))
    }

    /** `X` → `X.Field[i]^`: the expression that this reference is the head of, as the parent sees it. */
    private fun outermostChain(reference: PascalReferenceExpr): PsiElement {
        var current: PsiElement = reference
        while (true) {
            val parent = current.parent
            val transparent = parent is PascalExpr && parent !is PascalArgumentList &&
                parent.firstChild === current && parent.node.getChildren(null).count { it.psi is PascalExpr } == 1
            if (!transparent) return current
            current = parent
        }
    }

    private fun parameterIsWritable(list: PascalArgumentList, index: Int): Boolean {
        var leaf = PsiTreeUtil.prevVisibleLeaf(list)
        if (leaf?.node?.elementType == PascalTypes.LPAREN) leaf = PsiTreeUtil.prevVisibleLeaf(leaf)
        val callee = leaf?.takeIf { it.node.elementType == PascalTypes.IDENTIFIER } ?: return true
        val key = callee.text.toPascalKey()

        if (key in WRITES_FIRST_ARGUMENT) return index == 0
        if (key in READ_ONLY_BUILTINS) return false

        val routines = resolveCallee(callee).filterIsInstance<PascalRoutineDecl>()
        if (routines.isEmpty()) return true // unresolved: assume the worst
        return routines.any { routine ->
            val parameters = routine.routineHeading.parameterList?.parameterList.orEmpty()
            var position = 0
            parameters.any { parameter ->
                val names = PascalChangeSignature.namesOf(parameter).size
                val hit = index in position until position + names
                position += names
                hit && parameter.node.getChildren(null).any { it.elementType == PascalTypes.VAR || it.elementType == PascalTypes.OUT }
            }
        }
    }

    private fun resolveCallee(callee: PsiElement): List<PsiElement> {
        val owner = callee.parent ?: return emptyList()
        if (owner is PascalReferenceExpr) {
            val candidates = PascalOverloads.candidates(owner, callee.text)
            return PascalOverloads.filterByCallSite(candidates, owner).map { it as PsiElement }
        }
        if (owner is PascalPostfixExpr) {
            // `Obj.Method(x)`: the identifier after the last dot, resolved against the receiver.
            val reference = owner.reference ?: return emptyList()
            return (reference as? PsiPolyVariantReference)?.multiResolve(false)?.mapNotNull { it.element }
                ?: listOfNotNull(reference.resolve())
        }
        return emptyList()
    }

    // ---------------------------------------------------------------- declarations

    /**
     * The local variable or parameter [identifier] names, or null when the name is something the new
     * routine will see anyway (or nothing at all).
     */
    private fun declarationOf(identifier: PsiElement, container: PsiElement, start: Int, end: Int): PascalNamedElement? {
        val declaration = PascalScopes.resolve(identifier, identifier.text) ?: return null
        if (declaration !is PascalVarDecl && declaration !is PascalParameter) return null
        if (!PsiTreeUtil.isAncestor(container, declaration, true)) return null
        val offset = declaration.textRange.startOffset
        if (offset in start until end) return null // declared inside the selection: stays with it
        return declaration
    }

    private fun usedOutside(key: String, declaration: PascalNamedElement, container: PsiElement, start: Int, end: Int, insideLoop: Boolean): Boolean =
        PsiTreeUtil.findChildrenOfType(container, PascalReferenceExpr::class.java).any { use ->
            val offset = use.textRange.startOffset
            val outside = offset >= end || (insideLoop && offset < start)
            outside && use.identifier.text.toPascalKey() == key &&
                PascalScopes.resolve(use, use.identifier.text) === declaration
        }

    /** The name as the declaration spells it; for `A, B: Integer` the one that matches [key]. */
    private fun nameAsDeclared(declaration: PascalNamedElement, key: String): String {
        val names = com.activemind.intellij.pascal.resolve.PascalDeclaredNames.of(declaration as PsiElement)
        return names.firstOrNull { it.toPascalKey() == key } ?: names.firstOrNull() ?: declaration.name.orEmpty()
    }

    /** Where an enclosing loop would carry a value from the end of the selection back to its start. */
    fun isInsideLoop(selectionStart: PsiElement, container: PsiElement): Boolean {
        var current = selectionStart.parent
        while (current != null && current !== container) {
            if (current is PascalForStatement || current is PascalWhileStatement || current is PascalRepeatStatement) return true
            current = current.parent
        }
        return false
    }

    /** Builtins whose first argument is written: `Inc(X)`, `SetLength(A, n)`, `Val(S, X, Code)` and friends. */
    private val WRITES_FIRST_ARGUMENT = setOf(
        "inc", "dec", "setlength", "include", "exclude", "str", "val", "read", "readln",
        "insert", "delete", "fillchar", "new", "dispose", "finalize", "initialize", "getmem", "freemem",
    )

    private val READ_ONLY_BUILTINS = setOf(
        "writeln", "write", "length", "copy", "pos", "concat", "ord", "chr", "abs", "sqr", "sqrt",
        "round", "trunc", "high", "low", "sizeof", "assigned", "pred", "succ", "odd", "upcase", "lowercase",
    )
}
