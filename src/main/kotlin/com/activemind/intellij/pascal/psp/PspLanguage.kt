package com.activemind.intellij.pascal.psp

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.lang.PascalIcons
import com.activemind.intellij.pascal.lang.PascalLanguage
import com.intellij.lang.Language
import com.intellij.openapi.fileTypes.LanguageFileType
import com.intellij.psi.templateLanguages.TemplateLanguage
import javax.swing.Icon

/**
 * The Pascal of a Pascal Server Page (`.psp`): HTML with `<% statements %>`, `<%= expression %>` and
 * `<%! declarations %>`, which the server translates into **one** Pascal Script program per page.
 *
 * A dialect of [PascalLanguage]: the tree is made of the same elements, so resolution, completion,
 * folding and the rest apply without knowing a page exists. What a page does differently — its lexer, its
 * root, no formatter — is registered for this language in `pascal-psp.xml`.
 */
object PspLanguage : Language(PascalLanguage, "Pascal Server Pages"), TemplateLanguage {
    override fun isCaseSensitive(): Boolean = false

    private fun readResolve(): Any = PspLanguage
}

object PspFileType : LanguageFileType(PspLanguage) {
    override fun getName(): String = "Pascal Server Page"
    override fun getDescription(): String = PascalBundle.message("filetype.psp.description")
    override fun getDefaultExtension(): String = "psp"
    override fun getIcon(): Icon = PascalIcons.FILE
}
