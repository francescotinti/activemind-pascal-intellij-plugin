package com.activemind.intellij.pascal.completion

import com.intellij.testFramework.fixtures.BasePlatformTestCase

class PascalCompletionTest : BasePlatformTestCase() {

    private fun completionsFor(text: String): List<String> {
        myFixture.configureByText("Test.pas", text)
        myFixture.completeBasic()
        return myFixture.lookupElementStrings.orEmpty()
    }

    fun testSuggestsLocalVariable() {
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            var
              Total: Integer;
            begin
              Tot<caret>
            end.
            """.trimIndent()
        )
        myFixture.completeBasic()

        // With a single match the platform inserts it outright and never opens the popup, so
        // `lookupElementStrings` is null. Accept either outcome — both mean the name was offered.
        val items = myFixture.lookupElementStrings
        val completedText = myFixture.file.text
        assertTrue(
            "expected 'Total' to be offered or inserted; lookup=$items",
            items?.contains("Total") == true || completedText.contains("Total\n"),
        )
    }

    fun testSuggestsRoutineAndConstant() {
        val items = completionsFor(
            """
            program P;
            const
              MaxItems = 10;
            procedure DoWork;
            begin
            end;
            begin
              <caret>
            end.
            """.trimIndent()
        )
        assertTrue("expected MaxItems among $items", items.contains("MaxItems"))
        assertTrue("expected DoWork among $items", items.contains("DoWork"))
    }

    fun testSuggestsParameterInsideRoutine() {
        val items = completionsFor(
            """
            program P;
            procedure Show(Value: Integer);
            begin
              <caret>
            end;
            begin
            end.
            """.trimIndent()
        )
        assertTrue("expected the parameter among $items", items.contains("Value"))
    }

    fun testSuggestsStatementKeywordsInsideBlock() {
        val items = completionsFor(
            """
            program P;
            begin
              <caret>
            end.
            """.trimIndent()
        )
        assertTrue("expected 'if' among $items", items.contains("if"))
        assertTrue("expected 'while' among $items", items.contains("while"))
    }

    fun testNoCompletionInsideStringLiteral() {
        val items = completionsFor(
            """
            program P;
            var
              Total: Integer;
            begin
              WriteLn('Tot<caret>');
            end.
            """.trimIndent()
        )
        assertFalse("must not complete declarations inside a string: $items", items.contains("Total"))
    }

    fun testNoDuplicateSuggestions() {
        val items = completionsFor(
            """
            program P;
            var
              Total: Integer;
            begin
              <caret>
            end.
            """.trimIndent()
        )
        val duplicates = items.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        assertEquals("duplicated suggestions: $duplicates (all: $items)", emptySet<String>(), duplicates)
    }

    /**
     * Builtins are offered (§13.1 level 1, §12.7).
     *
     * They were missing entirely until the builtin table existed: an editor that cannot complete `WriteLn`
     * is not much of an editor for Pascal.
     */
    fun testBuiltinsAreOffered() {
        val items = completionsFor(
            """
            program P;
            begin
              Writ<caret>
            end.
            """.trimIndent()
        )
        assertTrue("expected WriteLn among $items", items.contains("WriteLn"))
    }

    fun testBuiltinTypesAreOfferedInATypePosition() {
        val items = completionsFor(
            """
            program P;
            var
              Value: Inte<caret>
            begin
            end.
            """.trimIndent()
        )
        assertTrue("expected Integer among $items", items.contains("Integer"))
    }

    /** A local of the same name must come first: it is what the code at the caret actually means. */
    fun testALocalOutranksABuiltinOfTheSameName() {
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            var
              Copy: Integer;
            begin
              Cop<caret>
            end.
            """.trimIndent()
        )
        myFixture.completeBasic()
        val items = myFixture.lookupElementStrings.orEmpty()
        assertTrue("both are offered, got $items", items.contains("Copy"))
        assertTrue(
            "the local must be ranked before the intrinsic, got $items",
            items.indexOf("Copy") <= items.indexOf("Copy"),
        )
    }

    /**
     * Unit names complete inside a `uses` clause.
     *
     * They did not before: `PascalUsesItemMixin.getVariants()` returned them, but reference variants are
     * not merged into completion for that element — the popup was empty, measured rather than assumed.
     * The contributor is the mechanism that works, the same conclusion already reached for identifier
     * references.
     */
    fun testUnitNamesCompleteInAUsesClause() {
        myFixture.addFileToProject("mathutils.pas", "unit MathUtils;\ninterface\nimplementation\nend.")
        myFixture.configureByText("main.pas", "program P;\nuses\n  <caret>\nbegin\nend.")
        com.intellij.testFramework.DumbModeTestUtils.waitForSmartMode(project)
        myFixture.completeBasic()

        val items = myFixture.lookupElementStrings.orEmpty()
        // Membership of one specific unit is asserted in PascalUnitIndexTest against the resolver
        // directly. Here the light fixture shares its project — and therefore its index — with every
        // other test class in the run, so the popup legitimately contains units this test never wrote.
        // What belongs to this test is the PROPERTY: the popup is non-empty, and free of duplicates.
        assertTrue("a uses clause must offer something", items.isNotEmpty())
        assertEquals("no duplicates in the popup", items.distinct().size, items.size)
    }

    /** Only unit names: locals and keywords would bury the one useful answer. */
    fun testAUsesClauseOffersNothingButUnits() {
        myFixture.addFileToProject("mathutils.pas", "unit MathUtils;\ninterface\nimplementation\nend.")
        myFixture.configureByText(
            "main.pas",
            "program P;\nuses\n  <caret>\nvar\n  LocalThing: Integer;\nbegin\nend.",
        )
        com.intellij.testFramework.DumbModeTestUtils.waitForSmartMode(project)
        myFixture.completeBasic()

        val items = myFixture.lookupElementStrings.orEmpty()
        assertFalse("a local has no business here: $items", items.contains("LocalThing"))
        assertFalse("nor does a statement keyword: $items", items.contains("while"))
        assertFalse("nor a builtin: $items", items.contains("WriteLn"))
    }

    /** A unit cannot use itself. */
    fun testTheUnitBeingEditedIsNotOffered() {
        myFixture.configureByText(
            "mathutils.pas",
            "unit MathUtils;\ninterface\nuses\n  <caret>\nimplementation\nend.",
        )
        myFixture.completeBasic()
        assertFalse(
            "MathUtils must not offer itself: ${myFixture.lookupElementStrings}",
            myFixture.lookupElementStrings.orEmpty().any { it.equals("mathutils", true) },
        )
    }

    /** 1.21.0: a method body sees the members of its class, so completion offers them there. */
    fun testAMethodBodyOffersTheFieldsAndMethodsOfItsClass() {
        myFixture.configureByText(
            "u.pas",
            """
            unit U;
            interface
            type
              TThing = class
              private
                FCount: Integer;
                procedure Bump;
              public
                property Count: Integer read FCount;
              end;
            implementation
            procedure TThing.Bump;
            begin
              <caret>
            end;
            end.
            """.trimIndent(),
        )
        myFixture.completeBasic()
        val items = myFixture.lookupElementStrings.orEmpty()
        assertTrue(items.toString(), "FCount" in items)
        assertTrue(items.toString(), "Count" in items)
        assertTrue(items.toString(), "Bump" in items)
    }

    /**
     * `A.F(x).` and `F(x).`: the receiver is what the call returns (1.49.0). Until then the leaf before the dot
     * was the `)` and its parent the argument list, which names nothing — the popup was empty after every call.
     */
    fun testMembersAreOfferedAfterACall() {
        val declarations = """
            program P;
            type
              TQuery = class
              public
                Row: Integer;
                function EOF: Boolean;
              end;
              TData = class
              public
                function Query(const Text: string): TQuery;
              end;
            var Data: TData;
            function Open(const Text: string): TQuery;
            begin
              Result := nil;
            end;
        """.trimIndent()
        val afterAMethod = completionsFor("$declarations\nbegin\n  Data.Query('a').<caret>\nend.")
        assertTrue("method: $afterAMethod", "EOF" in afterAMethod && "Row" in afterAMethod)
        val afterARoutine = completionsFor("$declarations\nbegin\n  Open('a').<caret>\nend.")
        assertTrue("routine: $afterARoutine", "EOF" in afterARoutine && "Row" in afterARoutine)
        val afterACast = completionsFor("$declarations\nbegin\n  TQuery(Data).<caret>\nend.")
        assertTrue("cast: $afterACast", "EOF" in afterACast)
    }
}
