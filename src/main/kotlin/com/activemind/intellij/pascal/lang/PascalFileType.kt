package com.activemind.intellij.pascal.lang

import com.activemind.intellij.pascal.PascalBundle
import com.intellij.openapi.fileTypes.LanguageFileType
import javax.swing.Icon

/**
 * File type for Object Pascal sources.
 *
 * Registered in plugin.xml via `fieldName="INSTANCE"`: a Kotlin `object` compiles to a static
 * `INSTANCE` field, which is how the platform resolves this singleton.
 */
object PascalFileType : LanguageFileType(PascalLanguage) {

    override fun getName(): String = "Object Pascal"

    override fun getDescription(): String = PascalBundle.message("filetype.description")

    override fun getDefaultExtension(): String = "pas"

    override fun getIcon(): Icon = PascalIcons.FILE
}
