package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.psi.PascalConstDecl
import com.activemind.intellij.pascal.psi.PascalEnumMember
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalParameter
import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalTypeParam
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.activemind.intellij.pascal.psi.PascalWithStatement
import com.activemind.intellij.pascal.util.toPascalKey
import com.activemind.intellij.pascal.directives.PascalInactiveRanges
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil

/**
 * Name resolution walking outwards from the reference (CLAUDE.md §12.3).
 *
 * Order: names introduced by the innermost node (parameters, locals, nested routines) first, then
 * the enclosing routine(s), then the type being declared, then the whole file. Cross-unit
 * resolution through `uses` is layered on top by [PascalUnitResolver].
 *
 * Every comparison is case-insensitive via `toPascalKey()`, never by `equals`.
 */
object PascalScopes {

    /** All declarations visible from [origin], innermost first. */
    fun visibleDeclarations(origin: PsiElement): Sequence<PascalNamedElement> = sequence {
        var scope: PsiElement? = origin
        // The access site the visibility checks below are made for: the origin, or — past a debugger
        // fragment's end — the context element of the real file (1.43.0).
        var current = origin
        var hopped = false
        while (scope != null) {
            yieldAll(declarationsDirectlyIn(scope, stopAt = current))

            // `with Expr do ...` injects the members of Expr's type into the scope. Enclosing
            // `with` statements are handled because this runs at every level of the walk.
            if (scope is PascalWithStatement) {
                yieldAll(membersInjectedBy(scope, current))
            }

            // A method body sees the members of its class — the implicit `Self` — after its own
            // parameters and locals (yielded just above) and before anything further out. Without this
            // `FCount := 1` inside `procedure TFoo.Bar;` resolved to nothing (1.21.0).
            if (scope is PascalRoutineDecl) {
                yieldAll(PascalMethodOwners.membersVisibleIn(scope, current))
            }

            // The file is the outermost Pascal scope. Climbing past it reaches the PsiDirectory, whose
            // children are the sibling FILES — and `declarationsDirectlyIn` asks each child for its
            // element type, which loads its AST. Resolving one unresolved name therefore parsed every
            // Pascal file in the directory. Anything beyond the file comes from `uses`, through the
            // indices, not from the tree. One exception: a debugger fragment continues at its context
            // element in the real file, once (1.43.0) — nothing reads `getContext()`, so the hop is here.
            if (scope is PsiFile) {
                val host = (scope as? PascalFile)?.fragmentContext
                if (host != null && !hopped) {
                    hopped = true
                    current = host
                    scope = host
                    continue
                }
                // A file whose compiler is not the project's — a page, compiled by Pascal Script — has that
                // compiler's declarations around it: the server's objects, after everything the page declares.
                (scope as? PascalFile)?.ownCompiler?.let { yieldAll(it.declarations(scope.project)) }
                break
            }
            scope = scope.parent
        }
    }

    /**
     * Members brought into scope by a `with` statement.
     *
     * Multiple receivers (`with A, B do`) are searched right-to-left, which is the Pascal rule:
     * the last receiver wins when both expose the same name.
     */
    private fun membersInjectedBy(
        withStatement: PascalWithStatement,
        accessSite: PsiElement,
    ): List<PascalNamedElement> =
        withStatement.exprList.reversed().flatMap { receiver ->
            val outerScope = withStatement.parent ?: return@flatMap emptyList()
            PascalMemberResolution.membersOfExpression(receiver, accessSite, outerScope)
        }

    fun resolve(origin: PsiElement, name: String): PascalNamedElement? {
        // Matched against EVERY name the declaration introduces: `A, B: Integer` is one element declaring
        // two names, and comparing its single `getName()` let only one of them resolve.
        // All matches, not the first: `TShape = class;` precedes `TShape = class(TObject) … end;` in the same
        // section, and the complete declaration is the one to answer with (PascalForwardDeclarations).
        PascalForwardDeclarations.preferComplete(
            visibleDeclarations(origin).filter { PascalDeclaredNames.declares(it as PsiElement, name) }.toList(),
        ).firstOrNull()?.let { return it }

        // Nothing local matched: fall back to the public declarations of the units in `uses`.
        // This comes last so a local name always shadows an imported one (CLAUDE.md §12.3).
        return PascalImportedSymbols.resolve(origin, name)
    }

    /**
     * Declarations introduced directly by [scope].
     *
     * A `varDecl`/`fieldDecl` can declare several names at once (`A, B: Integer`), so each
     * identifier of the list is surfaced through a lightweight view rather than only the first.
     */
    private fun declarationsDirectlyIn(scope: PsiElement, stopAt: PsiElement): List<PascalNamedElement> {
        val found = mutableListOf<PascalNamedElement>()

        scope.children.forEach { child ->
            // A declaration in a conditional branch the configuration proves dead does not exist, in the
            // file any more than in the indices (§20.4). Checked here, where the PSI path enumerates, so
            // the walk and the stubs answer the same.
            if (PascalInactiveRanges.isInactive(child)) return@forEach
            when (child) {
                is PascalConstDecl, is PascalTypeDecl, is PascalRoutineDecl,
                is PascalPropertyDecl, is PascalEnumMember, is PascalParameter,
                is PascalTypeParam,
                -> found += child as PascalNamedElement

                is PascalVarDecl, is PascalFieldDecl -> found += child as PascalNamedElement

                else -> {
                    // Sections (const/type/var/interface/implementation) and the grammar-only
                    // `declaration` wrapper are transparent: their contents belong to this scope.
                    if (child.isTransparentForScope()) {
                        found += declarationsDirectlyIn(child, stopAt)
                    }
                }
            }
        }
        return found
    }

    private fun PsiElement.isTransparentForScope(): Boolean {
        val type = node?.elementType ?: return false
        return type == PascalTypes.DECLARATION ||
            type == PascalTypes.CONST_SECTION ||
            type == PascalTypes.TYPE_SECTION ||
            type == PascalTypes.VAR_SECTION ||
            type == PascalTypes.THREAD_VAR_SECTION ||
            type == PascalTypes.RESOURCE_STRING_SECTION ||
            type == PascalTypes.INTERFACE_SECTION ||
            type == PascalTypes.IMPLEMENTATION_SECTION ||
            // Blaise's `var N: T := …;` among statements (ADR-0005): the declaration belongs to the statement
            // list it stands in. Only these two wrappers are see-through — a nested block or an `if` is not —
            // so a name declared in an inner block is not seen from outside it.
            type == PascalTypes.STATEMENT ||
            type == PascalTypes.INLINE_VAR_STATEMENT ||
            type == PascalTypes.PARAMETER_LIST ||
            type == PascalTypes.ROUTINE_HEADING ||
            type == PascalTypes.CLASS_TYPE ||
            type == PascalTypes.RECORD_TYPE ||
            // A generic's parameters belong to the scope of the type/routine that declares them,
            // so both wrappers are see-through on the way out.
            type == PascalTypes.TYPE_PARAM_LIST ||
            type == PascalTypes.TYPE_PARAM_GROUP
    }

    /** Declarations a completion contributor can offer at [origin], de-duplicated by name. */
    fun completionCandidates(origin: PsiElement): List<PascalNamedElement> {
        val seen = mutableSetOf<String>()
        return (visibleDeclarations(origin) + PascalImportedSymbols.importedDeclarations(origin))
            .filter { element ->
                // De-duplicate on the FIRST name only: a declaration list is one candidate, offered once.
                // Every one of its names is still reachable, through `PascalDeclaredNames`.
                element.name?.let { seen.add(it.toPascalKey()) } == true
            }
            .toList()
    }
}
