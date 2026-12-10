package com.activemind.intellij.pascal.editor.highlighting

import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.Annotator
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.psi.PsiComment
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiWhiteSpace

/**
 * Colours the words that are keywords only where they stand (CLAUDE.md §8.6, §13.5).
 *
 * `private`, `public` and their companions are **contextual** keywords: Free Pascal lets them be
 * ordinary identifiers, and a field or a variable may legitimately be called `Public`. The lexer is
 * therefore right to emit them as identifiers, and the syntax highlighter — which sees tokens and no
 * structure — is right not to colour them. The result was still wrong for the reader: a visibility
 * marker looked like a field name.
 *
 * An annotator is the place this can be decided, because it sees the tree. A word is coloured as a
 * keyword only when the parser has already concluded it introduces a visibility section, so
 *
 *     Public: Integer;
 *
 * — a field with an unfortunate name — stays an identifier, while
 *
 *     public
 *       procedure Run;
 *
 * does not.
 */
class PascalContextualKeywordAnnotator : Annotator {

    override fun annotate(element: PsiElement, holder: AnnotationHolder) {
        if (element.node?.elementType != PascalTypes.IDENTIFIER) return
        if (!isVisibilityWord(element) && !isBlaiseWord(element)) return

        // Two annotations because a keyword's colour and its style are separate keys — the same pair
        // the syntax highlighter maps a reserved word to, so a contextual keyword ends up looking
        // exactly like a reserved one instead of merely similar.
        listOf(PascalSyntaxHighlighter.KEYWORD, PascalSyntaxHighlighter.KEYWORD_STYLE).forEach { key ->
            holder.newSilentAnnotation(HighlightSeverity.INFORMATION)
                .range(element)
                .textAttributes(key)
                .create()
        }
    }

    private fun isVisibilityWord(element: PsiElement): Boolean =
        element.parent?.node?.elementType == PascalTypes.VISIBILITY_SECTION && element.text.toPascalKey() in VISIBILITY_WORDS

    /**
     * Blaise's contextual words, where the parser read them as one: `static` before a member (its own node),
     * `reference` before `to`, and the `Weak` that opens a capture list. The parser only reads them so in a
     * Blaise file, so nothing here asks for the dialect; anywhere else each is the name it looks like.
     */
    private fun isBlaiseWord(element: PsiElement): Boolean {
        val parent = element.parent?.node ?: return false
        return when (element.text.toPascalKey()) {
            "static" -> parent.elementType == PascalTypes.STATIC_MODIFIER
            "reference" -> nextCodeLeaf(element)?.elementType == PascalTypes.TO
            "weak" -> parent.elementType == PascalTypes.CAPTURE_LIST && prevCodeLeaf(element)?.elementType == PascalTypes.LBRACKET
            else -> false
        }
    }

    private fun nextCodeLeaf(element: PsiElement) =
        generateSequence(element.node.treeNext) { it.treeNext }.firstOrNull { it.psi !is PsiWhiteSpace && it.psi !is PsiComment }

    private fun prevCodeLeaf(element: PsiElement) =
        generateSequence(element.node.treePrev) { it.treePrev }.firstOrNull { it.psi !is PsiWhiteSpace && it.psi !is PsiComment }

    private companion object {
        /**
         * `strict` is included: `strict private` is two markers to the parser, and colouring only the
         * second would look like a mistake rather than a distinction.
         */
        val VISIBILITY_WORDS = setOf(
            "private", "protected", "public", "published", "automated", "strict",
        )
    }
}
