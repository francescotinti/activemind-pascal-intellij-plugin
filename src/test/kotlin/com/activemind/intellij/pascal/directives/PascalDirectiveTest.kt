package com.activemind.intellij.pascal.directives

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Directive decomposition (CLAUDE.md §20.4, §20.5). Pure text analysis, so no platform is needed. */
class PascalDirectiveTest {

    @Test
    fun parsesNameAndArgument() {
        val directive = PascalDirective.parse("{\$IFDEF DEBUG}")
        assertEquals("IFDEF", directive?.name)
        assertEquals("DEBUG", directive?.argument)
        assertEquals(PascalDirectiveKind.IF_DEFINED, directive?.kind)
    }

    @Test
    fun parsesTheParenthesisedForm() {
        val directive = PascalDirective.parse("(*\$DEFINE FLAG*)")
        assertEquals(PascalDirectiveKind.DEFINE, directive?.kind)
        assertEquals("FLAG", directive?.argument)
    }

    @Test
    fun parsesADirectiveWithNoArgument() {
        assertEquals(PascalDirectiveKind.END_IF, PascalDirective.parse("{\$ENDIF}")?.kind)
        assertEquals("", PascalDirective.parse("{\$ENDIF}")?.argument)
    }

    @Test
    fun bothSpellingsOfIncludeAreRecognised() {
        assertEquals(PascalDirectiveKind.INCLUDE, PascalDirective.parse("{\$I other.inc}")?.kind)
        assertEquals(PascalDirectiveKind.INCLUDE, PascalDirective.parse("{\$INCLUDE other.inc}")?.kind)
    }

    @Test
    fun directiveNamesAreCaseInsensitive() {
        assertEquals(PascalDirectiveKind.IF_DEFINED, PascalDirective.parse("{\$ifdef X}")?.kind)
        assertEquals(PascalDirectiveKind.IF_DEFINED, PascalDirective.parse("{\$IfDef X}")?.kind)
    }

    @Test
    fun anUnknownDirectiveIsPreservedAsOther() {
        val directive = PascalDirective.parse("{\$WARN 5023 OFF}")
        assertEquals("WARN", directive?.name)
        assertEquals(PascalDirectiveKind.OTHER, directive?.kind)
    }

    @Test
    fun aCommentIsNotADirective() {
        assertNull(PascalDirective.parse("{ an ordinary comment }"))
        assertNull(PascalDirective.parse("// a line comment"))
    }
}
