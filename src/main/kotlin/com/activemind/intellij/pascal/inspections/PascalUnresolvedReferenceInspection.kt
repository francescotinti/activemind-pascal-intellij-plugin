package com.activemind.intellij.pascal.inspections

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalReferenceExpr
import com.activemind.intellij.pascal.psi.PascalSimpleType
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.toolchain.PascalCompilerDriver
import com.intellij.codeInspection.LocalInspectionTool
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil

/**
 * A name that resolves to nothing (CLAUDE.md §17.1 point 1).
 *
 * This is the inspection §17.1 lists first and the one held back longest, because until §12.7's builtin
 * table existed it would have underlined `WriteLn`, `Integer` and `Result` in every correct program.
 *
 * It is still the inspection with the most ways to be wrong, so it declines to speak whenever the
 * evidence is incomplete. It stays silent when:
 *
 *  - the name is a compiler builtin ([PascalBuiltins]);
 *  - the file contains a parse error, since a broken tree makes every scope unreliable and the parser has
 *    already told the user (§17.2: do not duplicate an error the parser reports);
 *  - the file contains a compiler directive, because conditional compilation is not evaluated yet
 *    (§20.4) and a name declared in an inactive branch is not really missing;
 *  - the name is qualified (`Foo.Bar`), where the receiver's type drives resolution and an unknown member
 *    is a different diagnostic.
 *
 * Each of those is a place where a false positive would be worse than silence (§17.2, §34).
 */
class PascalUnresolvedReferenceInspection : LocalInspectionTool() {

    override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): PsiElementVisitor =
        object : PsiElementVisitor() {
            override fun visitElement(element: PsiElement) {
                if (element !is PascalReferenceExpr && element !is PascalSimpleType) return
                // A Pascal Server Page: its names are registered by the server at run time, in no source.
                if (element.containingFile is com.activemind.intellij.pascal.psp.PspFile) return
                if (!fileIsTrustworthy(element)) return

                val identifier = element.node.findChildByType(PascalTypes.IDENTIFIER)?.psi
                    ?: lastIdentifierOf(element)
                    ?: return
                val name = identifier.text ?: return

                if (PascalCompilerDriver.forProject(element.project).builtins.isBuiltin(name)) return
                if (isQualified(element)) return
                if (element.reference?.resolve() != null) return

                // Offer the units that actually declare this name. The list comes from the stub indices,
                // so suggesting an import costs a keyed lookup rather than a project scan (§12.5).
                // No "add unit to uses" in a debugger fragment (1.43.0): the problem stays, the fix would write
                // a `uses` into the Evaluate field.
                val fixes = (element.containingFile as? com.activemind.intellij.pascal.psi.PascalFile)
                    ?.takeIf { !it.isDebuggerFragment }
                    ?.let { file -> PascalUnitProvider.unitsDeclaring(name, file) }
                    .orEmpty()
                    .map { PascalAddUnitToUsesFix(it) }
                    .toTypedArray()

                holder.registerProblem(
                    identifier,
                    PascalBundle.message("inspection.unresolved.message", name),
                    ProblemHighlightType.LIKE_UNKNOWN_SYMBOL,
                    *fixes,
                )
            }
        }

    /**
     * Whether the file is complete enough to judge.
     *
     * A parse error anywhere makes the scope chain unreliable, and an unevaluated `{$IFDEF}` can hide the
     * declaration entirely. Both are checked per file rather than per element: a single broken
     * declaration invalidates the scopes around it, not merely itself.
     */
    private fun fileIsTrustworthy(element: PsiElement): Boolean {
        val file = element.containingFile ?: return false
        if (PsiTreeUtil.findChildOfType(file, PsiErrorElement::class.java) != null) return false
        return PsiTreeUtil.findChildrenOfType(file, PsiElement::class.java)
            .none { it.node?.elementType == PascalTypes.COMPILER_DIRECTIVE }
    }

    /** `Foo.Bar` — resolution goes through the receiver's type, which is a different diagnostic. */
    private fun isQualified(element: PsiElement): Boolean {
        val previous = element.prevSibling?.let { sibling ->
            generateSequence(sibling) { it.prevSibling }
                .firstOrNull { it !is com.intellij.psi.PsiWhiteSpace }
        }
        return previous?.node?.elementType == PascalTypes.DOT
    }

    private fun lastIdentifierOf(element: PsiElement): PsiElement? =
        element.node.findChildByType(PascalTypes.QUALIFIED_NAME)
            ?.getChildren(null)
            ?.lastOrNull { it.elementType == PascalTypes.IDENTIFIER }
            ?.psi
}
