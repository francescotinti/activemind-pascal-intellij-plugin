package com.activemind.intellij.pascal.parser

import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The constructs that used to be tokenized but not parsed (docs/GRAMMAR-COVERAGE.md tranche E).
 *
 * Every fixture was compiled with fpc 3.2.3 first, so a failure means the plugin disagrees with the
 * compiler rather than with an assumption.
 */
class PascalRemainingConstructsTest : BasePlatformTestCase() {

    private fun assertParses(text: String) {
        val file = myFixture.configureByText("t.pas", text)
        val errors = PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java)
            .map { "${it.errorDescription} at '${it.text.take(16)}'" }
        assertEquals("unexpected parse errors", emptyList<String>(), errors)
    }

    fun testOperatorOverloading() = assertParses(
        """
        program O;
        type
          TV = record
            X: Integer;
          end;
        operator + (const A, B: TV): TV;
        begin
        end;
        operator := (const A: Integer): TV;
        begin
        end;
        begin
        end.
        """.trimIndent()
    )

    /**
     * An operator may name its result instead of using `Result` (§3.3).
     *
     * `operator + (const A, B: TV) R: TV;` — the name sits between the parameter list and the return
     * type. Both forms compile with fpc 3.2.3; the corpus found the named one 346 times in
     * `packages/rtl-extra/src/inc/matrix.pp` alone, where every conversion operator uses it.
     */
    fun testOperatorWithANamedResult() = assertParses(
        """
        program O;
        type
          TV = record
            X: Integer;
          end;
          TW = record
            Y: Integer;
          end;
        operator + (const A, B: TV) R: TV;
        begin
          R.X := A.X + B.X;
        end;
        operator := (const V: TV) W: TW;
        begin
          W.Y := V.X;
        end;
        begin
        end.
        """.trimIndent()
    )

    /**
     * Class methods and class variables (§3.3 "static").
     *
     * `class function`, `class procedure`, `class constructor` and `class var` — all compiled with fpc
     * 3.2.3 before this fixture was written. Found by surveying what the parser trips over across the
     * Free Pascal sources: 570 files use one of these forms, which made it the largest gap left.
     */
    fun testClassMethodsAndClassVariables() = assertParses(
        """
        unit U;
        interface
        type
          TFoo = class
            class var Count: Integer;
            class function Make: TFoo; static;
            class procedure Reset;
            class constructor Init;
          end;
        implementation
        class function TFoo.Make: TFoo;
        begin
        end;
        class procedure TFoo.Reset;
        begin
        end;
        class constructor TFoo.Init;
        begin
        end;
        end.
        """.trimIndent()
    )

    /**
     * The same source, asserted **structurally**.
     *
     * "No error elements" was not enough: a member the parser cannot read is swallowed by the class
     * body's recovery, which reports nothing at all. Counting the declarations is what distinguishes a
     * construct that parses from one that merely fails quietly.
     */
    fun testClassMethodsProduceRoutineDeclarations() {
        myFixture.configureByText(
            "U.pas",
            """
            unit U;
            interface
            type
              TFoo = class
                class var Count: Integer;
                class function Make: TFoo; static;
                class procedure Reset;
              end;
            implementation
            class function TFoo.Make: TFoo;
            begin
            end;
            class procedure TFoo.Reset;
            begin
            end;
            end.
            """.trimIndent()
        )
        val routines = PsiTreeUtil.findChildrenOfType(
            myFixture.file,
            com.activemind.intellij.pascal.psi.PascalRoutineDecl::class.java,
        )
        assertEquals(
            "two declarations and two implementations: ${routines.map { it.name }}",
            4,
            routines.size,
        )
        assertEquals(
            "and they are named, not swallowed",
            listOf("Make", "Reset", "Make", "Reset"),
            routines.map { it.name },
        )
    }

    fun testExportsClause() = assertParses(
        """
        library L;
        procedure Foo;
        begin
        end;
        exports
          Foo, Foo name 'Bar';
        begin
        end.
        """.trimIndent()
    )

    fun testNumericAndIdentifierLabels() = assertParses(
        """
        program L;
        label
          1, Done;
        begin
          goto 1;
        1:
          goto Done;
        Done:
        end.
        """.trimIndent()
    )

    fun testEscapedIdentifier() = assertParses(
        """
        program E;
        var
          &begin: Integer;
        begin
          &begin := 1;
        end.
        """.trimIndent()
    )

    /** An escaped identifier must not be confused with an octal literal — both start with `&`. */
    fun testEscapedIdentifierAndOctalLiteralCoexist() = assertParses(
        """
        program E;
        var
          &end: Integer;
        begin
          &end := &777;
        end.
        """.trimIndent()
    )

    /**
     * `asm … end` parses as an opaque block.
     *
     * The plugin does not understand assembly and does not pretend to: the body is consumed token by
     * token, which is enough to know where the block ends and to keep the rest of the routine parsing.
     */
    fun testAsmBlock() = assertParses(
        """
        program A;
        begin
          asm
            nop
            mov eax, 1
          end;
          WriteLn('after');
        end.
        """.trimIndent()
    )

    /** The statement after an `asm` block must still parse — the point of knowing where it ends. */
    fun testCodeAfterAnAsmBlockStillParses() {
        val file = myFixture.configureByText(
            "t.pas",
            """
            program A;
            var
              Survivor: Integer;
            begin
              asm
                nop
              end;
              Survivor := 1;
            end.
            """.trimIndent()
        )
        assertTrue(
            "the assignment after the asm block must survive",
            PsiTreeUtil.findChildrenOfType(file, com.activemind.intellij.pascal.psi.PascalAssignmentOrCall::class.java)
                .any { it.text.contains("Survivor") },
        )
    }

    fun testAsmInsideARoutine() = assertParses(
        """
        program A;
        procedure Fast;
        begin
          asm
            nop
          end;
        end;
        begin
        end.
        """.trimIndent()
    )

    /**
     * `TA = class;` — a forward declaration, verified with fpc 3.2.3.
     *
     * Idiomatic wherever two classes refer to each other, and required whenever an array type is declared
     * over a class defined later. Requiring `END` made every one of them an error; in generated bindings
     * there are hundreds inside one `type` section, and the recovery cascade that followed is what made a
     * single RTL file dominate an entire corpus run.
     */
    fun testForwardClassDeclaration() = assertParses(
        """
        program F;
        type
          TA = class;
          TB = class;
          TAArray = Array of TA;
          TA = class
            Other: TB;
          end;
          TB = class
            Peer: TA;
          end;
        begin
        end.
        """.trimIndent()
    )

    /** Many forward declarations in one section must stay cheap, not merely correct. */
    fun testManyForwardDeclarationsInOneTypeSection() {
        val forwards = (1..300).joinToString("\n") { "  TFwd$it = class;" }
        val startedAt = System.nanoTime()
        assertParses("program F;\ntype\n$forwards\nbegin\nend.")
        val millis = (System.nanoTime() - startedAt) / 1_000_000
        assertTrue(
            "300 forward declarations took ${millis}ms; recovery is cascading again",
            millis < 10_000,
        )
    }

    /**
     * Constant aggregates: `(1, 2, 3)` for arrays, `(Field: value; Field: value)` for records.
     *
     * Verified with fpc 3.2.3. Found by the corpus: a generated codepage table in the FPC RTL — 256
     * record aggregates nested inside one array aggregate, in a file of only 543 lines — stalled a corpus
     * run indefinitely, because every inner aggregate failed and the outer one retried around each
     * failure. The cost was never in file size.
     */
    fun testConstantAggregates() = assertParses(
        """
        program A;
        type
          TItem = record
            Code: Integer;
            Flag: Integer;
          end;
        const
          Simple: array[0..2] of Integer = (1, 2, 3);
          Records: array[0..1] of TItem = (
            (Code: 15; Flag: 0),
            (Code: 16; Flag: 1)
          );
          Nested: array[0..1] of array[0..1] of Integer = ((1, 2), (3, 4));
        begin
        end.
        """.trimIndent()
    )

    /**
     * A large aggregate must be cheap, not merely correct — this is the shape that stalled the run.
     */
    fun testALargeRecordAggregateParsesQuickly() {
        val entries = (0..255).joinToString(",\n") { "    (Code: $it; Flag: 0)" }
        val startedAt = System.nanoTime()
        assertParses(
            """
            program A;
            type
              TItem = record
                Code: Integer;
                Flag: Integer;
              end;
            const
              Map: array[0..255] of TItem = (
            $entries
              );
            begin
            end.
            """.trimIndent()
        )
        val millis = (System.nanoTime() - startedAt) / 1_000_000
        assertTrue("256 record aggregates took ${millis}ms; backtracking is cascading again", millis < 5_000)
    }

    /** A parenthesised expression is still just that — one item, no separator. */
    fun testOrdinaryParenthesesStillParse() = assertParses(
        """
        program A;
        var
          X, Y: Integer;
        begin
          X := (Y + 1) * 2;
          if (X > 1) and (Y < 2) then
            WriteLn('ok');
        end.
        """.trimIndent()
    )

    /**
     * A long interface section must parse in reasonable time — the worst defect the corpus found.
     *
     * `routineBody` begins with `declaration*`, so before the guard it was attempted for every body-less
     * routine: each attempt swallowed the following declarations, failed to find `begin`, and backtracked,
     * and the next attempt repeated it one declaration further along. **Thirty** declarations were enough
     * to hang the parser indefinitely — and because the generated recursion guards were never reached, a
     * `ProgressIndicator` could not cancel it. In the IDE that is a frozen editor, not a slow one.
     *
     * Nearly every real unit has more than thirty declarations in its interface, so this was reachable by
     * simply opening ordinary Pascal code. It was invisible here because every fixture used a handful.
     */
    fun testALongInterfaceSectionParsesInReasonableTime() {
        val declarations = (1..300).joinToString("\n") {
            "function Routine$it(const A: Integer; var B: Integer): Boolean;"
        }
        val startedAt = System.nanoTime()
        assertParses(
            """
            unit Wide;
            interface
            $declarations
            implementation
            end.
            """.trimIndent()
        )
        val millis = (System.nanoTime() - startedAt) / 1_000_000
        assertTrue("300 interface declarations took ${millis}ms; the body guard has regressed", millis < 10_000)
    }

    /** The guard must not cost routines their bodies: locals, nested routines and plain bodies all parse. */
    fun testRoutineBodiesAreStillRecognised() = assertParses(
        """
        unit Bodies;
        interface
        procedure Declared;
        implementation
        procedure Declared;
        begin
        end;
        procedure WithLocals;
        var
          Counter: Integer;
        begin
          Counter := 1;
        end;
        procedure WithNested;
          procedure Inner;
          begin
          end;
        begin
          Inner;
        end;
        end.
        """.trimIndent()
    )

    /**
     * Nested record aggregates, with the trailing semicolon FPC allows.
     *
     * Verified with fpc 3.2.3: `(b0: $00; b1: $00;)` compiles — the semicolon terminates the last field,
     * as in a record type declaration — while `(1, 2, 3,)` with a trailing comma does **not**. Accepting
     * both would make the plugin agree with code the compiler refuses.
     *
     * These two shapes accounted for 115,458 of the 135,081 error elements in the RTL corpus: the
     * generated Unicode tables contain 4,065 nested aggregates each ending that way.
     */
    fun testNestedRecordAggregatesWithTrailingSemicolon() = assertParses(
        """
        program N;
        type
          TInner = record
            B0, B1: Byte;
          end;
          TOuter = record
            Code: Integer;
            Inner: TInner;
            Neg: Integer;
          end;
        const
          Items: array[0..1] of TOuter = (
            (Code: 232; Inner: (B0: ${'$'}00; B1: ${'$'}00;); Neg: -1),
            (Code: 200; Inner: (B0: ${'$'}01; B1: ${'$'}02;); Neg: -2)
          );
        begin
        end.
        """.trimIndent()
    )

    /**
     * Routine directives that carry arguments — `external 'lib' name 'symbol'`, `index N`.
     *
     * Verified with fpc 3.2.3: the probes that appeared to fail did so at link time and on a mismatched
     * calling convention, both semantic, with the syntax accepted.
     *
     * These words are CONTEXTUAL keywords — `external`, `stdcall`, `register` and the rest are ordinary
     * identifiers everywhere else — so they stay out of the lexer's keyword table and are recognised by
     * position. Found in the Win32 header conversions, where this one shape produced roughly 3,500 error
     * elements across a single family of files.
     */
    fun testRoutineDirectivesWithArguments() = assertParses(
        """
        library Ext;
        function A(X: LongInt): LongInt; stdcall; external 'gdi32';
        function B(X: LongInt): LongInt; external 'kernel32' name 'RealB';
        function C(X: LongInt): LongInt; external 'user32' index 7;
        procedure D; cdecl; external 'libc';
        procedure E; varargs; cdecl; external 'libc' name 'printf';
        procedure F; register;
        begin
        end;
        begin
        end.
        """.trimIndent()
    )

    /**
     * `try … except <statements> end` — an except part with no `on` handler at all.
     *
     * The commonest form there is, and it did not parse: the handler alternative accepted zero handlers,
     * so it matched by consuming `except` alone and left the statements after it stranded outside the
     * try. Found by a formatter test, which is a roundabout way to discover a parser bug and the reason
     * this one is pinned down here.
     */
    fun testExceptWithoutHandlers() = assertParses(
        """
        program E;
        begin
          try
            WriteLn('a');
          except
            WriteLn('b');
          end;
        end.
        """.trimIndent()
    )

    fun testExceptWithHandlersStillParses() = assertParses(
        """
        program E;
        begin
          try
            WriteLn('a');
          except
            on E: Exception do
              WriteLn('b');
          else
            WriteLn('c');
          end;
        end.
        """.trimIndent()
    )

    fun testExceptWithNothingAtAll() = assertParses(
        """
        program E;
        begin
          try
            WriteLn('a');
          except
          end;
        end.
        """.trimIndent()
    )

    /**
     * `default;` after an indexed property — the marker that makes it the class's default property.
     *
     * It is written after the property's own semicolon, so to the class body it is a separate member,
     * and an unrecognised member used to be fatal: `memberDecl*` stopped, `END` failed, and the body —
     * being optional — was abandoned whole. One line of a real unit erased its entire class, threw the
     * methods out into the interface section and broke the type declarations after it.
     */
    fun testIndexedPropertyWithDefaultMarker() = assertParses(
        """
        unit U;
        interface
        type
          generic TArchivio<T> = class(TObject)
          private
            FItems: array of T;
            function GetItem(AIndex: SizeInt): T;
            procedure SetItem(AIndex: SizeInt; const AValue: T);
          public
            property Items[AIndex: SizeInt]: T
              read GetItem
              write SetItem;
              default;
          end;
        implementation
        end.
        """.trimIndent()
    )

    /** The Delphi spelling, where `default` carries a value and sits inside the property. */
    fun testPropertyWithDefaultValue() = assertParses(
        """
        unit U;
        interface
        type
          TThing = class
            FColour: Integer;
            property Colour: Integer read FColour write FColour default 0;
          end;
        implementation
        end.
        """.trimIndent()
    )

    /**
     * A stray semicolon between members costs the semicolon, not the class.
     *
     * Tolerance rather than permission: §9.8 requires a broken declaration to leave the rest of the PSI
     * standing, and before this the body stopped dead at anything it could not start a member with.
     */
    fun testAStraySemicolonDoesNotDestroyTheClass() {
        val text = """
            unit U;
            interface
            type
              TThing = class
                A: Integer;
                ;
                procedure Run;
              end;
            implementation
            end.
        """.trimIndent()
        val file = myFixture.configureByText("t.pas", text)
        val classType = com.intellij.psi.util.PsiTreeUtil
            .findChildOfType(file, com.activemind.intellij.pascal.psi.PascalClassType::class.java)
        assertNotNull("the class must survive", classType)

        val members = com.intellij.psi.util.PsiTreeUtil
            .findChildrenOfType(classType, com.activemind.intellij.pascal.psi.PascalRoutineDecl::class.java)
        assertEquals("the method after the stray semicolon must still belong to the class", 1, members.size)
    }
}
