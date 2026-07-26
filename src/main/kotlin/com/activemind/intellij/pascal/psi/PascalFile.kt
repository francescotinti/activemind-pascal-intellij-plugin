package com.activemind.intellij.pascal.psi

import com.activemind.intellij.pascal.lang.PascalFileType
import com.activemind.intellij.pascal.lang.PascalLanguage
import com.intellij.extapi.psi.PsiFileBase
import com.intellij.psi.FileViewProvider

/**
 * Root PSI element of an Object Pascal file.
 *
 * Deliberately does no project scanning and caches nothing derivable from the PSI
 * (CLAUDE.md §9.6).
 */
class PascalFile(viewProvider: FileViewProvider) : PsiFileBase(viewProvider, PascalLanguage) {

    override fun getFileType() = PascalFileType

    override fun toString(): String = "Object Pascal File"
}
