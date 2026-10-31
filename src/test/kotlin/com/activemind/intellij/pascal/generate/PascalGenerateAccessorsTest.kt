package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Generation of getters, setters and properties.
 *
 * The feature exists because hand-written accessors in the project it was designed against were wrong
 * in sixteen cases out of twenty — bodies left empty, one setter assigning its parameter to itself. So
 * the first test here pins the whole generated text, not a substring: a getter that compiles but
 * returns nothing is exactly the defect being prevented, and only the full text catches it.
 */
class PascalGenerateAccessorsTest : BasePlatformTestCase() {

    // ---------------------------------------------------------------- the required output

    fun testTheGeneratedTextIsExactlyWhatTheProjectWrites() {
        val result = generate(
            PascalAccessorKind.GETTERS_SETTERS_PROPERTIES,
            """
            unit UFattura;
            interface
            type TFattura = class(TObject)
              private
                FImporto: Currency;
              protected
                function GetAltro: Integer;
              public
                constructor Create();
            end;
            implementation
              function TFattura.GetAltro: Integer;
              begin
                Result := 0;
              end;
            end.
            """.trimIndent(),
        )

        assertEquals(
            """
            unit UFattura;
            interface
            type TFattura = class(TObject)
              private
                FImporto: Currency;
              protected
                function GetAltro: Integer;
                function GetImporto: Currency;
                procedure SetImporto(Importo: Currency);
              public
                constructor Create();
                property Importo: Currency read GetImporto write SetImporto;
            end;
            implementation
              function TFattura.GetAltro: Integer;
              begin
                Result := 0;
              end;

              function TFattura.GetImporto: Currency;
              begin
                Result := FImporto;
              end;

              procedure TFattura.SetImporto(Importo: Currency);
              begin
                FImporto := Importo;
              end;
            end.
            """.trimIndent(),
            result,
        )
    }

    fun testTheSetterParameterIsNamedAfterThePropertyNotValue() {
        val text = generate(PascalAccessorKind.SETTERS, simpleUnit())
        assertTrue("the parameter follows the project's convention:\n$text",
            text.contains("procedure SetImporto(Importo: Currency);"))
        assertFalse("and is never called Value:\n$text", text.contains("Value"))
    }

    fun testTheBodiesAreCompleteNotEmpty() {
        val text = generate(PascalAccessorKind.GETTERS_AND_SETTERS, simpleUnit())
        assertTrue("the getter returns the field:\n$text", text.contains("Result := FImporto;"))
        assertTrue("the setter assigns it:\n$text", text.contains("FImporto := Importo;"))
        assertFalse("no body is left empty:\n$text", Regex("begin\\s+end;").containsMatchIn(text))
    }

    fun testTheFieldCasingIsUsedVerbatim() {
        // The hand-written file had `Result := FPartitaIva` against a field declared `FPartitaIVA`.
        // Pascal does not care, but a generator that normalises casing makes every diff noisy.
        val text = generate(
            PascalAccessorKind.GETTERS,
            simpleUnit(field = "FPartitaIVA", type = "String"),
        )
        assertTrue("the declaration's own casing survives:\n$text", text.contains("Result := FPartitaIVA;"))
    }

    // ---------------------------------------------------------------- the four options

    fun testGettersOnly() {
        val text = generate(PascalAccessorKind.GETTERS, simpleUnit())
        assertTrue(text.contains("function GetImporto: Currency;"))
        assertFalse("no setter:\n$text", text.contains("SetImporto"))
        assertFalse("no property:\n$text", text.contains("property"))
    }

    fun testSettersOnly() {
        val text = generate(PascalAccessorKind.SETTERS, simpleUnit())
        assertTrue(text.contains("procedure SetImporto(Importo: Currency);"))
        assertFalse("no getter:\n$text", text.contains("GetImporto"))
    }

    fun testPropertiesComeOnlyWithTheFourthOption() {
        assertFalse(generate(PascalAccessorKind.GETTERS_AND_SETTERS, simpleUnit()).contains("property"))
        assertTrue(generate(PascalAccessorKind.GETTERS_SETTERS_PROPERTIES, simpleUnit()).contains("property"))
    }

    // ---------------------------------------------------------------- only what is missing

    fun testAnExistingDeclarationIsNotDuplicated() {
        val text = generate(
            PascalAccessorKind.GETTERS_AND_SETTERS,
            """
            unit U;
            interface
            type TThing = class(TObject)
              private
                FImporto: Currency;
              protected
                function GetImporto: Currency;
            end;
            implementation
            end.
            """.trimIndent(),
        )
        assertEquals("the declaration is written once:\n$text",
            1, Regex("function GetImporto: Currency;").findAll(text).count())
        assertTrue("and the setter is still added:\n$text", text.contains("procedure SetImporto"))
    }

    fun testAnExistingImplementationIsNotDuplicated() {
        val text = generate(
            PascalAccessorKind.GETTERS,
            """
            unit U;
            interface
            type TThing = class(TObject)
              private
                FImporto: Currency;
            end;
            implementation
              function TThing.GetImporto: Currency;
              begin
                Result := FImporto;
              end;
            end.
            """.trimIndent(),
        )
        assertEquals("the body is not written again:\n$text",
            1, Regex("function TThing\\.GetImporto").findAll(text).count())
        assertTrue("but the missing declaration is added:\n$text",
            text.contains("    function GetImporto: Currency;"))
    }

    fun testExistingAccessorsAreMatchedCaseInsensitively() {
        val text = generate(
            PascalAccessorKind.GETTERS,
            """
            unit U;
            interface
            type TThing = class(TObject)
              private
                FImporto: Currency;
              protected
                function getimporto: Currency;
            end;
            implementation
            end.
            """.trimIndent(),
        )
        assertFalse("Pascal is case-insensitive, so this is the same method:\n$text",
            text.contains("function GetImporto"))
    }

    fun testAnAccessorOfAnotherClassDoesNotCount() {
        // Name-only matching would see TOther.GetImporto and decide TThing already had its body.
        val text = generate(
            PascalAccessorKind.GETTERS,
            """
            unit U;
            interface
            type TOther = class(TObject)
              public
                function GetImporto: Currency;
            end;
            type TThing = class(TObject)
              private
                FImporto: Currency;
            end;
            implementation
              function TOther.GetImporto: Currency;
              begin
                Result := 0;
              end;
            end.
            """.trimIndent(),
            className = "TThing",
        )
        assertTrue("TThing gets its own body:\n$text", text.contains("function TThing.GetImporto"))
    }

    fun testNothingIsGeneratedWhenEverythingExists() {
        val file = configure(
            """
            unit U;
            interface
            type TThing = class(TObject)
              private
                FImporto: Currency;
              protected
                function GetImporto: Currency;
            end;
            implementation
              function TThing.GetImporto: Currency;
              begin
                Result := FImporto;
              end;
            end.
            """.trimIndent(),
        )
        val plan = PascalGenerateAccessors.plan(fieldsOf(file), PascalAccessorKind.GETTERS)
        assertTrue("there is nothing left to write", plan.isEmpty)
    }

    // ---------------------------------------------------------------- the sections

    fun testAProtectedSectionIsCreatedBetweenPrivateAndPublic() {
        val text = generate(
            PascalAccessorKind.GETTERS,
            """
            unit U;
            interface
            type TThing = class(TObject)
              private
                FImporto: Currency;
              public
                constructor Create();
            end;
            implementation
            end.
            """.trimIndent(),
        )
        val protectedAt = text.indexOf("  protected")
        val privateAt = text.indexOf("  private")
        val publicAt = text.indexOf("  public")
        assertTrue("a protected section is created:\n$text", protectedAt > 0)
        assertTrue("after private and before public:\n$text", privateAt < protectedAt && protectedAt < publicAt)
        assertTrue("and holds the accessor:\n$text",
            text.indexOf("function GetImporto") in protectedAt..publicAt)
    }

    fun testAccessorsJoinAnExistingProtectedSection() {
        val text = generate(
            PascalAccessorKind.GETTERS,
            """
            unit U;
            interface
            type TThing = class(TObject)
              private
                FImporto: Currency;
              protected
                function GetAltro: Integer;
            end;
            implementation
            end.
            """.trimIndent(),
        )
        assertEquals("no second protected section:\n$text",
            1, Regex("(?m)^\\s*protected$").findAll(text).count())
        assertTrue("the existing member is untouched:\n$text", text.contains("function GetAltro: Integer;"))
    }

    fun testAnEmptyProtectedSectionIsFilled() {
        val text = generate(
            PascalAccessorKind.GETTERS,
            """
            unit U;
            interface
            type TThing = class(TObject)
              private
                FImporto: Currency;
              protected
              public
                constructor Create();
            end;
            implementation
            end.
            """.trimIndent(),
        )
        val protectedAt = text.indexOf("protected")
        val publicAt = text.indexOf("public")
        assertTrue("the accessor lands in the empty section:\n$text",
            text.indexOf("function GetImporto") in protectedAt..publicAt)
    }

    fun testStrictPrivateDoesNotConfuseTheSectionWalk() {
        // `strict private` is two markers, and `fromMarkerText("strict")` alone returns null. An
        // anchor that treated `strict` as a member could split the pair.
        val text = generate(
            PascalAccessorKind.GETTERS,
            """
            unit U;
            interface
            type TThing = class(TObject)
              strict private
                FImporto: Currency;
              public
                constructor Create();
            end;
            implementation
            end.
            """.trimIndent(),
        )
        assertTrue("the pair survives:\n$text", text.contains("strict private"))
        assertTrue("and the accessor is generated:\n$text", text.contains("function GetImporto"))
    }

    fun testAPublicSectionIsCreatedForThePropertyWhenMissing() {
        val text = generate(
            PascalAccessorKind.GETTERS_SETTERS_PROPERTIES,
            """
            unit U;
            interface
            type TThing = class(TObject)
              private
                FImporto: Currency;
            end;
            implementation
            end.
            """.trimIndent(),
        )
        assertTrue("a public section appears:\n$text", Regex("(?m)^\\s*public$").containsMatchIn(text))
        assertTrue("the property is in it:\n$text",
            text.indexOf("property Importo") > text.indexOf("public"))
        assertTrue("and the accessors precede it under protected:\n$text",
            text.indexOf("function GetImporto") < text.indexOf("property Importo"))
    }

    // ---------------------------------------------------------------- what is refused

    fun testAFieldWithoutTheFPrefixIsSkippedWithAReason() {
        val file = configure(
            """
            unit U;
            interface
            type TThing = class(TObject)
              private
                Importo: Currency;
            end;
            implementation
            end.
            """.trimIndent(),
        )
        val plan = PascalGenerateAccessors.plan(fieldsOf(file), PascalAccessorKind.GETTERS_SETTERS_PROPERTIES)
        assertTrue("nothing is generated", plan.isEmpty)
        assertEquals("and the reason is reported", 1, plan.skipped.size)
        assertTrue("worded from the bundle: ${plan.skipped}", plan.skipped.single().contains("Importo"))
    }

    fun testEveryNameOfAMultiNameDeclarationGetsAccessors() {
        // `FA, FB: String;` is one fieldDecl whose `name` is only `FA`.
        val text = generate(
            PascalAccessorKind.GETTERS_SETTERS_PROPERTIES,
            """
            unit U;
            interface
            type TThing = class(TObject)
              private
                FA, FB: String;
            end;
            implementation
            end.
            """.trimIndent(),
        )
        for (expected in listOf("GetA", "GetB", "SetA", "SetB", "property A", "property B")) {
            assertTrue("$expected is generated:\n$text", text.contains(expected))
        }
        assertEquals("both bodies exist:\n$text", 2, Regex("function TThing\\.Get").findAll(text).count())
    }

    fun testARecordFieldIsNotEligible() {
        val file = configure(
            """
            unit U;
            interface
            type TThing = record
                FImporto: Currency;
            end;
            implementation
            end.
            """.trimIndent(),
        )
        assertFalse("records are out of scope for now",
            fieldsOf(file).any { PascalGenerateAccessors.isEligible(it) })
    }

    fun testAClassVarIsNotEligible() {
        val file = configure(
            """
            unit U;
            interface
            type TThing = class(TObject)
              private
                class var FShared: Integer;
            end;
            implementation
            end.
            """.trimIndent(),
        )
        assertFalse("a class var would need class accessors",
            fieldsOf(file).any { PascalGenerateAccessors.isEligible(it) })
    }

    fun testAUnitLevelVariableIsNotEligible() {
        val file = configure(
            """
            unit U;
            interface
            var Importo: Currency;
            implementation
            end.
            """.trimIndent(),
        )
        assertFalse("only class fields are offered",
            PsiTreeUtil.findChildrenOfType(file, PascalFieldDecl::class.java)
                .any { PascalGenerateAccessors.isEligible(it) })
    }

    // ---------------------------------------------------------------- where the bodies go

    fun testTheBodyFollowsThatClassesLastMethod() {
        val text = generate(
            PascalAccessorKind.GETTERS,
            """
            unit U;
            interface
            type TThing = class(TObject)
              private
                FImporto: Currency;
              public
                procedure Primo();
            end;
            type TOther = class(TObject)
              public
                procedure Ultimo();
            end;
            implementation
              procedure TThing.Primo();
              begin
              end;

              procedure TOther.Ultimo();
              begin
              end;
            end.
            """.trimIndent(),
            className = "TThing",
        )
        assertTrue("the new body follows TThing.Primo, not the end of the section:\n$text",
            text.indexOf("function TThing.GetImporto") in
                text.indexOf("procedure TThing.Primo")..text.indexOf("procedure TOther.Ultimo"))
    }

    fun testTheBodyGoesAtTheEndWhenTheClassHasNoMethodYet() {
        val text = generate(PascalAccessorKind.GETTERS, simpleUnit())
        assertTrue("the body is written:\n$text", text.contains("function TThing.GetImporto: Currency;"))
        assertTrue("before the unit's end:\n$text",
            text.indexOf("function TThing.GetImporto") < text.lastIndexOf("end."))
    }

    // ---------------------------------------------------------------- the whole operation

    fun testAllInsertionsAreOneUndoableCommand() {
        val file = configure(simpleUnit())
        // The document, not the PSI: an undo writes to the document, and the PSI only catches up at
        // the next commit. Comparing `file.text` would report a stale tree as a failed undo.
        val document = file.fileDocument
        val before = document.text
        val plan = PascalGenerateAccessors.plan(fieldsOf(file), PascalAccessorKind.GETTERS_SETTERS_PROPERTIES)
        PascalAccessorWriter.apply(project, file, plan)
        assertTrue("something was generated", document.text != before)

        // `TextEditorProvider` would be the obvious handle on the FileEditor, but it lives in an
        // `impl` package, which §4.5 rules out even in tests. `FileEditorManager` is public and
        // answers the same question.
        val editor = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project)
            .getSelectedEditor(file.virtualFile)
        val undo = com.intellij.openapi.command.undo.UndoManager.getInstance(project)
        assertTrue("the generation is undoable at all", undo.isUndoAvailable(editor))
        undo.undo(editor)

        // ONE undo, not three: this is the whole assertion. The stack is not checked for depth —
        // the fixture's own setup of the file sits on it too, so an empty stack was never ours to
        // expect.
        assertEquals("one undo restores the whole file", before, document.text)
    }

    fun testReformattingTheGeneratedFileChangesNothing() {
        // Pins the agreement between the hard-coded indents and the formatter. If either moves, this
        // fails instead of the generated code quietly disagreeing with Reformat Code.
        //
        // The fixture is written the way the formatter wants it — `type` indented inside `interface`,
        // which is also how the project this feature was designed against writes it. An unformatted
        // fixture would make this test measure the indentation of the EXISTING lines instead.
        val file = configure(
            """
            unit U;
            interface
              type TThing = class(TObject)
              private
                FImporto: Currency;
              end;
            implementation
            end.
            """.trimIndent(),
        )
        PascalAccessorWriter.apply(
            project,
            file,
            PascalGenerateAccessors.plan(fieldsOf(file), PascalAccessorKind.GETTERS_SETTERS_PROPERTIES),
        )
        val generated = file.text

        com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project) {
            com.intellij.psi.codeStyle.CodeStyleManager.getInstance(project).reformat(file)
        }
        assertEquals("Reformat Code is a no-op on generated code", generated, file.text)
    }

    // ---------------------------------------------------------------- helpers

    private fun simpleUnit(field: String = "FImporto", type: String = "Currency"): String =
        """
        unit U;
        interface
        type TThing = class(TObject)
          private
            $field: $type;
        end;
        implementation
        end.
        """.trimIndent()

    private fun configure(text: String): PascalFile =
        myFixture.configureByText("u.pas", text) as PascalFile

    private fun fieldsOf(file: PascalFile, className: String? = null): List<PascalFieldDecl> =
        PsiTreeUtil.findChildrenOfType(file, PascalFieldDecl::class.java)
            .filter { className == null || it.text.let { _ -> ownerNameOf(it) == className } }
            .toList()

    private fun ownerNameOf(field: PascalFieldDecl): String? =
        PsiTreeUtil.getParentOfType(field, com.activemind.intellij.pascal.psi.PascalTypeDecl::class.java)?.name

    private fun generate(
        kind: PascalAccessorKind,
        text: String,
        className: String? = null,
    ): String {
        val file = configure(text)
        PascalAccessorWriter.apply(project, file, PascalGenerateAccessors.plan(fieldsOf(file, className), kind))
        return file.text
    }
}
