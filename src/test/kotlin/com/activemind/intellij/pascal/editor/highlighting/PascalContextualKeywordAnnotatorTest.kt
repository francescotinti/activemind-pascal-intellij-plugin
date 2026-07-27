package com.activemind.intellij.pascal.editor.highlighting

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Visibility markers read as keywords (CLAUDE.md §8.6, §13.5).
 *
 * They cannot be keywords to the lexer — Free Pascal allows them as identifiers — so the test asserts
 * what the reader actually sees: the highlighting the annotator produces, and the absence of it where
 * the same word is a name.
 */
class PascalContextualKeywordAnnotatorTest : BasePlatformTestCase() {

    private fun keywordRangesIn(text: String): List<String> {
        myFixture.configureByText("T.pas", text)
        val expectedKey = PascalSyntaxHighlighter.KEYWORD.externalName
        return myFixture.doHighlighting()
            .filter { it.forcedTextAttributesKey?.externalName == expectedKey }
            .map { myFixture.file.text.substring(it.startOffset, it.endOffset) }
    }

    fun testVisibilityMarkersAreHighlightedAsKeywords() {
        val highlighted = keywordRangesIn(
            """
            unit U;
            interface
            type
              TThing = class
              private
                FValue: Integer;
              protected
                procedure Guard;
              public
                procedure Run;
              published
                property Value: Integer;
              end;
            implementation
            end.
            """.trimIndent()
        )

        assertTrue("private must read as a keyword, got $highlighted", highlighted.contains("private"))
        assertTrue("protected must read as a keyword, got $highlighted", highlighted.contains("protected"))
        assertTrue("public must read as a keyword, got $highlighted", highlighted.contains("public"))
        assertTrue("published must read as a keyword, got $highlighted", highlighted.contains("published"))
    }

    /** `strict private` is two markers; colouring one and not the other would look like a bug. */
    fun testStrictIsHighlightedToo() {
        val highlighted = keywordRangesIn(
            """
            unit U;
            interface
            type
              TThing = class
              strict private
                FValue: Integer;
              end;
            implementation
            end.
            """.trimIndent()
        )

        assertTrue("strict must read as a keyword, got $highlighted", highlighted.contains("strict"))
        assertTrue("private must read as a keyword, got $highlighted", highlighted.contains("private"))
    }

    /**
     * The reason this is an annotator and not a lexer change: the same word is a perfectly good name,
     * and colouring it there would be a lie about the code.
     */
    fun testAFieldNamedPublicIsNotAKeyword() {
        val highlighted = keywordRangesIn(
            """
            unit U;
            interface
            type
              TThing = class
                Public: Integer;
                Private: AnsiString;
              end;
            implementation
            end.
            """.trimIndent()
        )

        assertTrue("a field name must stay a name, got $highlighted",
            highlighted.none { it.equals("Public", ignoreCase = true) })
        assertTrue("a field name must stay a name, got $highlighted",
            highlighted.none { it.equals("Private", ignoreCase = true) })
    }
}
