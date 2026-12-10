package com.activemind.intellij.pascal.directives

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.index.PascalIncludeIndex
import com.activemind.intellij.pascal.lang.PascalDialect
import com.activemind.intellij.pascal.util.PascalIdentifiers
import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.Annotator
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile

/**
 * The directives Blaise reads, and what to say about the ones it does not (owner's decision 2026-12-10,
 * ADR-0005 point 10).
 *
 * **Measured on 0.16.2**, one program per form (`work/dialect/dir/`): the compiler knows `IFDEF`, `IFNDEF`,
 * `ELSE`, `ENDIF`, `DEFINE` and `UNDEF`, written in braces. `{$IF}`, `{$IFOPT}`, `{$ELSEIF}`, `{$IFEND}`, the
 * Mac spellings (`IFC`, `ELSEC`, `ENDC`, `DEFINEC`, `UNDEFC`), `{$MODE}`, `{$I file}` and anything written
 * `(*$…*)` are passed over in silence — no error, not even for an include that does not exist. Being passed
 * over is not the same as being true: the `{$ENDIF}` meant for an `{$IF}` closes whatever `{$IFDEF}` is open,
 * and an `{$ELSE}` left without an opener turns the text off up to the next `{$ENDIF}`.
 * [PascalConditionalBranches] follows exactly that, so the editor greys what the compiler does not compile;
 * the annotator below says so on the directive, because a file that compiles and means something else is
 * the worst of the outcomes. Blaise's later grammar makes these directives errors.
 */
object BlaiseDirectives {

    private val READ = setOf("ifdef", "ifndef", "else", "endif", "define", "undef")

    /** The kinds a reader takes for a conditional or a definition: the ones worth a warning when ignored. */
    private val MEANINGFUL = setOf(
        PascalDirectiveKind.IF_DEFINED, PascalDirectiveKind.IF_NOT_DEFINED, PascalDirectiveKind.IF_EXPRESSION,
        PascalDirectiveKind.IF_OPTION, PascalDirectiveKind.ELSE_IF, PascalDirectiveKind.ELSE_BRANCH,
        PascalDirectiveKind.END_IF, PascalDirectiveKind.DEFINE, PascalDirectiveKind.UNDEFINE,
    )

    fun reads(token: PascalDirectiveToken): Boolean = token.braces && token.directive.name.lowercase() in READ

    /** What to tell the user about [token], or null when Blaise reads it or nobody would expect it to matter. */
    fun warningFor(token: PascalDirectiveToken): String? {
        val directive = token.directive
        return when {
            reads(token) -> null
            PascalIncludeIndex.includedNameOf(directive) != null ->
                PascalBundle.message("directive.blaise.include", "{$" + directive.name + "}")
            directive.kind !in MEANINGFUL -> null
            !token.braces -> PascalBundle.message("directive.blaise.comment")
            else -> PascalBundle.message("directive.blaise.ignored", "{$" + directive.name.uppercase() + "}")
        }
    }
}

/**
 * Marks, in a Blaise project, each directive the compiler passes over. Once per file, on the file element,
 * from one lexing pass — like [PascalInactiveBranchAnnotator]; a directive inside a branch that is already
 * dead is not read by anybody and is left alone.
 */
class BlaiseIgnoredDirectiveAnnotator : Annotator {

    override fun annotate(element: PsiElement, holder: AnnotationHolder) {
        val file = element as? PsiFile ?: return
        if (PascalIdentifiers.dialectOf(file) != PascalDialect.BLAISE) return
        val inactive = PascalInactiveRanges.of(file)
        PascalConditionalBranches.directivesIn(file.viewProvider.contents).forEach { token ->
            val range = TextRange(token.startOffset, token.endOffset)
            if (PascalInactiveRanges.covers(inactive, range)) return@forEach
            val message = BlaiseDirectives.warningFor(token) ?: return@forEach
            holder.newAnnotation(HighlightSeverity.WARNING, message).range(range).create()
        }
    }
}
