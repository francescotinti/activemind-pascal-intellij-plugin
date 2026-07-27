package com.activemind.intellij.pascal.editor

import com.activemind.intellij.pascal.lang.PascalFileType
import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.codeInsight.editorActions.enter.EnterHandlerDelegate
import com.intellij.codeInsight.editorActions.enter.EnterHandlerDelegateAdapter
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.openapi.editor.Editor
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.codeStyle.CodeStyleManager
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.psi.util.elementType

/**
 * Pressing Enter after `begin` writes the matching `end;` (CLAUDE.md §10.2).
 *
 * The same bargain a bracket-closing editor makes, and the same obligation: it must be silent when it
 * would be wrong. Two cases matter — a `begin` that is already closed, where a second `end` breaks the
 * unit, and a `begin` inside a comment or a string, where inserting code is vandalism. Both are decided
 * from the token the caret sits after, not from the line's text, so the word `begin` in prose is never
 * mistaken for the keyword.
 */
class PascalAutoEndHandler : EnterHandlerDelegateAdapter() {

    override fun postProcessEnter(
        file: PsiFile,
        editor: Editor,
        dataContext: DataContext,
    ): EnterHandlerDelegate.Result {
        if (file.fileType != PascalFileType) return EnterHandlerDelegate.Result.Continue

        val documentManager = PsiDocumentManager.getInstance(file.project)
        val document = editor.document
        documentManager.commitDocument(document)

        val begin = beginBeforeCaret(file, editor.caretModel.offset)
            ?: return EnterHandlerDelegate.Result.Continue
        if (isClosed(begin)) return EnterHandlerDelegate.Result.Continue

        val caret = editor.caretModel.offset
        val lineStart = document.getLineStartOffset(document.getLineNumber(begin.textRange.startOffset))
        val indent = document.charsSequence
            .subSequence(lineStart, begin.textRange.startOffset)
            .takeWhile { it == ' ' || it == '\t' }
            .toString()

        document.insertString(caret, "\n${indent}end;")
        documentManager.commitDocument(document)

        // Indent the now-empty body line the way the formatter would, rather than guessing a width.
        CodeStyleManager.getInstance(file.project).adjustLineIndent(file, caret)
        editor.caretModel.moveToOffset(lineEndOffsetOf(editor, caret))

        return EnterHandlerDelegate.Result.Stop
    }

    /** The `begin` keyword immediately before the caret, ignoring the whitespace Enter just inserted. */
    private fun beginBeforeCaret(file: PsiFile, caret: Int): PsiElement? {
        var element = file.findElementAt(caret - 1) ?: return null
        while (element.elementType == com.intellij.psi.TokenType.WHITE_SPACE) {
            element = file.findElementAt(element.textRange.startOffset - 1) ?: return null
        }
        return element.takeIf { it.elementType == PascalTypes.BEGIN }
    }

    /**
     * Whether this `begin` already has its `end`.
     *
     * Asked of the PSI rather than counted in the text: the parser has already decided where the block
     * ends, and a block that is closed has an `end` inside the same element.
     */
    private fun isClosed(begin: PsiElement): Boolean {
        val block = begin.parent ?: return false
        return block.node.getChildren(null).any { it.elementType == PascalTypes.END }
    }

    private fun lineEndOffsetOf(editor: Editor, offset: Int): Int {
        val document = editor.document
        return document.getLineEndOffset(document.getLineNumber(offset))
    }
}
