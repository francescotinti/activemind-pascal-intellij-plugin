package com.activemind.intellij.pascal.psp

import com.intellij.lang.Language
import com.intellij.lang.LanguageParserDefinitions
import com.intellij.lang.html.HTMLLanguage
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.FileViewProvider
import com.intellij.psi.FileViewProviderFactory
import com.intellij.psi.MultiplePsiFilesPerDocumentFileViewProvider
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import com.intellij.psi.impl.source.PsiFileImpl
import com.intellij.psi.templateLanguages.TemplateLanguageFileViewProvider

/** One document, two trees: the Pascal of the blocks (the base) and the HTML around them. */
class PspFileViewProvider(manager: PsiManager, file: VirtualFile, eventSystemEnabled: Boolean) :
    MultiplePsiFilesPerDocumentFileViewProvider(manager, file, eventSystemEnabled), TemplateLanguageFileViewProvider {

    override fun getBaseLanguage(): Language = PspLanguage

    override fun getTemplateDataLanguage(): Language = HTMLLanguage.INSTANCE

    override fun getLanguages(): Set<Language> = setOf(PspLanguage, HTMLLanguage.INSTANCE)

    override fun cloneInner(fileCopy: VirtualFile): MultiplePsiFilesPerDocumentFileViewProvider =
        PspFileViewProvider(manager, fileCopy, false)

    override fun createFile(lang: Language): PsiFile? {
        val definition = LanguageParserDefinitions.INSTANCE.forLanguage(lang) ?: return null
        return when (lang) {
            PspLanguage -> definition.createFile(this)
            HTMLLanguage.INSTANCE -> definition.createFile(this).also { (it as PsiFileImpl).contentElementType = PspTokenTypes.HTML_DATA }
            else -> null
        }
    }
}

class PspFileViewProviderFactory : FileViewProviderFactory {
    override fun createFileViewProvider(file: VirtualFile, language: Language?, manager: PsiManager, eventSystemEnabled: Boolean): FileViewProvider =
        PspFileViewProvider(manager, file, eventSystemEnabled)
}
