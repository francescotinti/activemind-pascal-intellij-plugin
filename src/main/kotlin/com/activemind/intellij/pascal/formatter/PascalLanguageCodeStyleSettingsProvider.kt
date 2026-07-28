package com.activemind.intellij.pascal.formatter

import com.activemind.intellij.pascal.lang.PascalLanguage
import com.intellij.application.options.IndentOptionsEditor
import com.intellij.application.options.SmartIndentOptionsEditor
import com.intellij.lang.Language
import com.intellij.psi.codeStyle.CodeStyleSettingsCustomizable
import com.intellij.psi.codeStyle.CommonCodeStyleSettings
import com.intellij.psi.codeStyle.LanguageCodeStyleSettingsProvider

class PascalLanguageCodeStyleSettingsProvider : LanguageCodeStyleSettingsProvider() {

    override fun getLanguage(): Language = PascalLanguage

    override fun getCodeSample(settingsType: SettingsType): String = SAMPLE

    override fun getIndentOptionsEditor(): IndentOptionsEditor = SmartIndentOptionsEditor()

    override fun customizeSettings(consumer: CodeStyleSettingsCustomizable, settingsType: SettingsType) {
        if (settingsType == SettingsType.SPACING_SETTINGS) {
            consumer.showStandardOptions(
                "SPACE_AROUND_ASSIGNMENT_OPERATORS",
                "SPACE_AROUND_EQUALITY_OPERATORS",
                "SPACE_AROUND_RELATIONAL_OPERATORS",
                "SPACE_AROUND_ADDITIVE_OPERATORS",
                "SPACE_AROUND_MULTIPLICATIVE_OPERATORS",
                "SPACE_AFTER_COMMA",
                "SPACE_BEFORE_COMMA",
                "SPACE_AFTER_COLON",
                "SPACE_BEFORE_COLON",
            )
        }
    }

    /**
     * Replaces the deprecated `getDefaultCommonSettings()` override, which the Plugin Verifier
     * flags. Two-space indentation is the prevailing convention in Free Pascal and Lazarus code.
     */
    override fun customizeDefaults(
        commonSettings: CommonCodeStyleSettings,
        indentOptions: CommonCodeStyleSettings.IndentOptions,
    ) {
        // The platform's default is Java's, where `?:` wants a space on both sides. In Pascal a colon
        // separates a name from its type and is written tight: `Name: Integer`, never `Name : Integer`.
        commonSettings.SPACE_BEFORE_COLON = false
        commonSettings.SPACE_AFTER_COLON = true

        indentOptions.INDENT_SIZE = 2
        indentOptions.CONTINUATION_INDENT_SIZE = 4
        indentOptions.TAB_SIZE = 2
        indentOptions.USE_TAB_CHARACTER = false
    }

    private companion object {
        val SAMPLE = """
            unit Demo;

            interface

            const
              Max = 100;

            type
              TPerson = class
                Name: string;
                function Describe: string;
              end;

            implementation

            function TPerson.Describe: string;
            begin
              Result := Name + ' (' + IntToStr(Max) + ')';
            end;

            end.
        """.trimIndent()
    }
}
