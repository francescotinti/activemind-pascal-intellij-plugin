package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.lexer.PascalLexerAdapter
import com.activemind.intellij.pascal.psi.PascalConstDecl
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalParameter
import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTokenSets
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.intellij.lang.HelpID
import com.intellij.lang.cacheBuilder.DefaultWordsScanner
import com.intellij.lang.cacheBuilder.WordsScanner
import com.intellij.lang.findUsages.FindUsagesProvider
import com.intellij.psi.PsiElement
import com.intellij.psi.tree.TokenSet

class PascalFindUsagesProvider : FindUsagesProvider {

    /**
     * Words are taken from identifiers only. Comments and strings are scanned separately by the
     * platform's "search in comments and strings" option, so they never count as real usages
     * (CLAUDE.md §14.2).
     */
    override fun getWordsScanner(): WordsScanner = DefaultWordsScanner(
        PascalLexerAdapter(),
        TokenSet.create(PascalTypes.IDENTIFIER),
        PascalTokenSets.COMMENTS,
        PascalTokenSets.STRINGS,
    )

    override fun canFindUsagesFor(psiElement: PsiElement): Boolean = psiElement is PascalNamedElement

    override fun getHelpId(psiElement: PsiElement): String = HelpID.FIND_OTHER_USAGES

    override fun getType(element: PsiElement): String = when (element) {
        is PascalRoutineDecl -> "routine"
        is PascalTypeDecl -> "type"
        is PascalConstDecl -> "constant"
        is PascalVarDecl -> "variable"
        is PascalFieldDecl -> "field"
        is PascalPropertyDecl -> "property"
        is PascalParameter -> "parameter"
        else -> "declaration"
    }

    override fun getDescriptiveName(element: PsiElement): String =
        (element as? PascalNamedElement)?.name ?: element.text.take(40)

    override fun getNodeText(element: PsiElement, useFullName: Boolean): String =
        getDescriptiveName(element)
}
