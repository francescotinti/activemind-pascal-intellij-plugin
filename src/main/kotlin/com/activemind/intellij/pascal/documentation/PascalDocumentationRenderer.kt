package com.activemind.intellij.pascal.documentation

import com.activemind.intellij.pascal.psi.PascalConstDecl
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalParameter
import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTokenSets
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiWhiteSpace

/**
 * Builds the Quick Documentation HTML.
 *
 * Kept separate from the [DocumentationTarget] so the rendering can be tested directly, without
 * going through the platform's documentation plumbing.
 */
object PascalDocumentationRenderer {

    fun render(element: PsiElement): String = buildString {
        append("<div class='definition'><pre>")
        append(signatureOf(element).escapeHtml())
        append("</pre></div>")

        docCommentAbove(element)?.let { comment ->
            append("<div class='content'>")
            append(comment.escapeHtml().replace("\n", "<br/>"))
            append("</div>")
        }

        append("<table class='sections'>")
        append(row("Kind", kindOf(element)))
        element.containingFile?.name?.let { append(row("File", it)) }
        append("</table>")
    }

    private fun signatureOf(psi: PsiElement): String = when (psi) {
        is PascalRoutineDecl -> psi.routineHeading?.text?.collapse() ?: psi.text.firstLine()
        else -> psi.text.firstLine()
    }

    private fun kindOf(psi: PsiElement): String = when (psi) {
        is PascalRoutineDecl -> "routine"
        is PascalTypeDecl -> "type"
        is PascalConstDecl -> "constant"
        is PascalVarDecl -> "variable"
        is PascalFieldDecl -> "field"
        is PascalPropertyDecl -> "property"
        is PascalParameter -> "parameter"
        else -> "declaration"
    }

    /**
     * Comment lines immediately above the declaration, by convention its documentation.
     * A blank line breaks the association, and a compiler directive is never documentation.
     */
    private fun docCommentAbove(psi: PsiElement): String? {
        val collected = mutableListOf<String>()

        // The declaration is wrapped by grammar-only nodes (`declaration`, sections), so the
        // comment is a sibling of the wrapper, not of the declaration. Climb until there is a
        // previous sibling to inspect.
        var anchor: PsiElement = psi
        while (anchor.prevSibling == null) {
            anchor = anchor.parent ?: break
            if (anchor is com.intellij.psi.PsiFile) break
        }

        var previous = anchor.prevSibling
        while (previous != null) {
            when {
                previous is PsiWhiteSpace -> if (previous.text.count { it == '\n' } > 1) break
                PascalTokenSets.COMMENTS.contains(previous.node?.elementType) -> {
                    if (previous.node?.elementType == PascalTypes.COMPILER_DIRECTIVE) break
                    collected += previous.text.stripCommentMarkers()
                }
                else -> break
            }
            previous = previous.prevSibling
        }
        return collected.asReversed().joinToString("\n").ifBlank { null }
    }

    private fun String.stripCommentMarkers(): String = trim()
        .removePrefix("//").removePrefix("(*").removeSuffix("*)")
        .removePrefix("{").removeSuffix("}")
        .trim()

    private fun String.firstLine(): String = lineSequence().first().trim().removeSuffix(";")

    private fun String.collapse(): String = replace(Regex("\\s+"), " ").trim()

    private fun String.escapeHtml(): String =
        replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun row(label: String, value: String): String =
        "<tr><td valign='top' class='section'><p>$label:</p></td><td valign='top'>$value</td></tr>"
}
