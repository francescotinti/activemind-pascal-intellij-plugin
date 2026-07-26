package com.activemind.intellij.pascal.editor.colors

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.editor.highlighting.PascalSyntaxHighlighter
import com.activemind.intellij.pascal.lang.PascalIcons
import com.intellij.openapi.editor.colors.TextAttributesKey
import com.intellij.openapi.fileTypes.SyntaxHighlighter
import com.intellij.openapi.options.colors.AttributesDescriptor
import com.intellij.openapi.options.colors.ColorDescriptor
import com.intellij.openapi.options.colors.ColorSettingsPage
import javax.swing.Icon

class PascalColorSettingsPage : ColorSettingsPage {

    override fun getIcon(): Icon = PascalIcons.FILE

    override fun getHighlighter(): SyntaxHighlighter = PascalSyntaxHighlighter()

    override fun getDemoText(): String = """
        {${'$'}mode objfpc}
        unit Demo;

        interface

        uses
          SysUtils, Classes;

        const
          MaxItems = 100;
          Greeting = 'Hello, world';

        type
          TPerson = class
            Name: string;
            function Describe: string;
          end;

        implementation

        // Returns a printable description
        function TPerson.Describe: string;
        begin
          Result := Name + ' (' + IntToStr(MaxItems) + ')';
        end;

        (* block comment *)

        end.
    """.trimIndent()

    override fun getAdditionalHighlightingTagToDescriptorMap(): MutableMap<String, TextAttributesKey>? = null

    override fun getAttributeDescriptors(): Array<AttributesDescriptor> = DESCRIPTORS

    override fun getColorDescriptors(): Array<ColorDescriptor> = ColorDescriptor.EMPTY_ARRAY

    override fun getDisplayName(): String = PascalBundle.message("colors.page.title")

    companion object {
        private val DESCRIPTORS = arrayOf(
            AttributesDescriptor(PascalBundle.message("colors.keyword"), PascalSyntaxHighlighter.KEYWORD),
            AttributesDescriptor(PascalBundle.message("colors.identifier"), PascalSyntaxHighlighter.IDENTIFIER),
            AttributesDescriptor(PascalBundle.message("colors.number"), PascalSyntaxHighlighter.NUMBER),
            AttributesDescriptor(PascalBundle.message("colors.string"), PascalSyntaxHighlighter.STRING),
            AttributesDescriptor(PascalBundle.message("colors.line.comment"), PascalSyntaxHighlighter.LINE_COMMENT),
            AttributesDescriptor(PascalBundle.message("colors.block.comment"), PascalSyntaxHighlighter.BLOCK_COMMENT),
            AttributesDescriptor(PascalBundle.message("colors.directive"), PascalSyntaxHighlighter.COMPILER_DIRECTIVE),
            AttributesDescriptor(PascalBundle.message("colors.operator"), PascalSyntaxHighlighter.OPERATOR),
            AttributesDescriptor(PascalBundle.message("colors.punctuation"), PascalSyntaxHighlighter.PUNCTUATION),
            AttributesDescriptor(PascalBundle.message("colors.bad.character"), PascalSyntaxHighlighter.BAD_CHARACTER),
        )
    }
}
