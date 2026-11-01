package com.activemind.intellij.pascal.completion.postfix

import com.intellij.codeInsight.template.postfix.templates.PostfixTemplate
import com.intellij.codeInsight.template.postfix.templates.PostfixTemplateProvider
import com.intellij.openapi.editor.Editor
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiFile

/**
 * Postfix completion for Object Pascal: `Done.if` → `if Done then`.
 *
 * The platform's own machinery (`codeInsight.template.postfixTemplateProvider`), not a branch in the
 * completion contributor. It already does key detection, expansion on Tab, the lookup items in the
 * popup that member completion opens, and the *Settings | Editor | General | Postfix Completion* page;
 * a contributor branch would rebuild all of that, inside a class that is shared with member completion.
 *
 * Of the classes involved, `PostfixTemplateProvider`, `PostfixTemplate`, `StringBasedPostfixTemplate`
 * and the selector base are clean at class level (verified with `javap` on 2026.2.0.1). Three *members*
 * are `@ApiStatus.Experimental` — `prepareCopyForModCommand`, `createModExpander`,
 * `isApplicableForModCommand` — and are not overridden here.
 */
class PascalPostfixTemplateProvider : PostfixTemplateProvider {

    private val templates: Set<PostfixTemplate> = PascalPostfixTemplateSet.of(this)

    override fun getTemplates(): Set<PostfixTemplate> = templates

    override fun isTerminalSymbol(currentChar: Char): Boolean = currentChar == '.'

    override fun preExpand(file: PsiFile, editor: Editor) = Unit

    override fun afterExpand(file: PsiFile, editor: Editor) = Unit

    /**
     * The platform checks applicability on a **copy** of the file with the key removed, so `Done.if`
     * followed by `Next;` on the next line becomes `Done Next;` — two statements with no separator, and
     * an error element the selector's filter rejects. A `;` is inserted into the copy when the next
     * significant text is not already a separator or a block end, which is the same repair the Java
     * provider makes. The real file is untouched: the template text is what replaces the statement.
     */
    override fun preCheck(copyFile: PsiFile, realEditor: Editor, currentOffset: Int): PsiFile {
        val document = copyFile.viewProvider.document ?: return copyFile
        if (!needsSeparator(document.charsSequence, currentOffset)) return copyFile

        document.insertString(currentOffset, ";")
        PsiDocumentManager.getInstance(copyFile.project).commitDocument(document)
        return copyFile
    }

    private fun needsSeparator(text: CharSequence, offset: Int): Boolean {
        var i = offset
        while (i < text.length && text[i].isWhitespace()) i++
        if (i >= text.length) return false
        if (text[i] == ';' || text[i] == ')' || text[i] == ']' || text[i] == ',') return false

        val word = buildString {
            var j = i
            while (j < text.length && (text[j].isLetterOrDigit() || text[j] == '_')) append(text[j++])
        }.lowercase()
        return word !in BLOCK_ENDS
    }

    private companion object {
        val BLOCK_ENDS = setOf("end", "else", "until", "except", "finally")
    }
}
