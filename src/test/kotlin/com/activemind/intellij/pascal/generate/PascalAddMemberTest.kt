package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.types.PascalVisibility
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.psi.codeStyle.CodeStyleManager
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Adding a field, and adding a property with its accessors, to a class that does not have them.
 *
 * The first test pins the **whole file** for each of the two operations, for the reason
 * `PascalGenerateAccessorsTest` gives: a substring assertion passes on code that compiles and does the
 * wrong thing, and the defect this family of features exists to prevent is exactly that.
 *
 * The property is one plan on purpose, and `testAPropertyIsOneUndoableCommand` is the test that says
 * so. Doing it as a field followed by a second pass over the new PSI would be two commands and two
 * `Ctrl+Z` for one thing the user asked for once.
 */
class PascalAddMemberTest : BasePlatformTestCase() {

    // ---------------------------------------------------------------- the required output

    fun testTheGeneratedFieldIsExactlyWhatTheProjectWrites() {
        val result = add(
            PascalNewMemberKind.FIELD,
            PascalNewMemberRequest("FNumero", "Integer"),
            """
            unit U;
            interface
              type TFattura = class(TObject)
              private
                FImporto: Currency;
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertEquals(
            """
            unit U;
            interface
              type TFattura = class(TObject)
              private
                FImporto: Currency;
                FNumero: Integer;
              end;
            implementation
            end.
            """.trimIndent(),
            result,
        )
    }

    fun testTheGeneratedPropertyIsExactlyWhatTheProjectWrites() {
        val result = add(
            PascalNewMemberKind.PROPERTY_WITH_ACCESSORS,
            PascalNewMemberRequest("Importo", "Currency"),
            """
            unit U;
            interface
              type TFattura = class(TObject)
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertEquals(
            """
            unit U;
            interface
              type TFattura = class(TObject)
              private
                FImporto: Currency;
              protected
                function GetImporto: Currency;
                procedure SetImporto(Importo: Currency);
              public
                property Importo: Currency read GetImporto write SetImporto;
              end;
            implementation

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

    /** The derivation the dialog promises: the user types `Importo`, the field is `FImporto`. */
    fun testThePropertyNameDerivesTheFieldName() {
        val result = add(
            PascalNewMemberKind.PROPERTY_WITH_ACCESSORS,
            PascalNewMemberRequest("PartitaIVA", "String"),
            simpleUnit(),
        )

        assertTrue("the field, got:\n$result", result.contains("    FPartitaIVA: String;"))
        assertTrue("the property, got:\n$result", result.contains("property PartitaIVA: String read GetPartitaIVA write SetPartitaIVA;"))
    }

    /**
     * Not `simpleUnit()`: that fixture already declares `FImporto`, so the property is refused and the
     * file comes back untouched — which is the right behaviour and the wrong fixture for this test.
     * `testACollisionGeneratesNothingAtAll` is the one that asserts the refusal.
     */
    fun testThePropertyBodiesAreCompleteNotEmpty() {
        val result = add(
            PascalNewMemberKind.PROPERTY_WITH_ACCESSORS,
            PascalNewMemberRequest("Importo", "Currency"),
            """
            unit U;
            interface
              type TThing = class
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertTrue("the getter returns, got:\n$result", result.contains("Result := FImporto;"))
        assertTrue("the setter assigns, got:\n$result", result.contains("FImporto := Importo;"))
        assertFalse("no empty body may be generated, got:\n$result", result.contains("begin\n  end;"))
    }

    // ---------------------------------------------------------------- the sections

    fun testAFieldGoesInTheVisibilityThatWasChosen() {
        val result = add(
            PascalNewMemberKind.FIELD,
            PascalNewMemberRequest("FCache", "Integer", PascalVisibility.PROTECTED),
            """
            unit U;
            interface
              type TThing = class
              private
                FImporto: Currency;
              public
                procedure Go;
              end;
            implementation
            end.
            """.trimIndent(),
        )

        val protectedAt = result.indexOf("  protected")
        val fieldAt = result.indexOf("FCache: Integer;")
        val publicAt = result.indexOf("  public")

        assertTrue("a protected section must be created, got:\n$result", protectedAt > 0)
        assertTrue("the field goes inside it, got:\n$result", fieldAt in (protectedAt + 1) until publicAt)
    }

    fun testAFieldJoinsAnExistingSection() {
        val result = add(
            PascalNewMemberKind.FIELD,
            PascalNewMemberRequest("FSecondo", "Integer"),
            simpleUnit(),
        )

        assertEquals("only one private section, got:\n$result", 1, Regex("\\bprivate\\b").findAll(result).count())
    }

    fun testAnEmptySectionIsFilled() {
        val result = add(
            PascalNewMemberKind.FIELD,
            PascalNewMemberRequest("FPrimo", "Integer"),
            """
            unit U;
            interface
              type TThing = class
              private
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertTrue("the field lands under the empty marker, got:\n$result", result.contains("  private\n    FPrimo: Integer;"))
    }

    /** `strict private` is two markers, and an insertion must not land between them. */
    fun testStrictPrivateDoesNotConfuseTheSectionWalk() {
        val result = add(
            PascalNewMemberKind.FIELD,
            PascalNewMemberRequest("FNuovo", "Integer"),
            """
            unit U;
            interface
              type TThing = class
              strict private
                FHidden: Integer;
              private
                FImporto: Currency;
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertTrue("strict private must stay intact, got:\n$result", result.contains("strict private"))
        assertTrue("the field joins the plain private section, got:\n$result", result.contains("    FImporto: Currency;\n    FNuovo: Integer;"))
    }

    /**
     * The three sections of a property are created in declaration order.
     *
     * In a class with nothing declared, all three anchor to the same offset, so the order they come out
     * in is decided by the merge and not by a sort of equal keys.
     */
    fun testThePropertySectionsComeOutInDeclarationOrder() {
        val result = add(
            PascalNewMemberKind.PROPERTY_WITH_ACCESSORS,
            PascalNewMemberRequest("Importo", "Currency"),
            """
            unit U;
            interface
              type TThing = class
              end;
            implementation
            end.
            """.trimIndent(),
        )

        val private = result.indexOf("  private")
        val protected = result.indexOf("  protected")
        val public = result.indexOf("  public")

        assertTrue("private before protected before public, got:\n$result", private in 1 until protected && protected < public)
    }

    // ---------------------------------------------------------------- what is refused

    fun testAFieldThatAlreadyExistsIsRefusedWithAReason() {
        val plan = plan(PascalNewMemberKind.FIELD, PascalNewMemberRequest("FImporto", "Currency"), simpleUnit())

        assertTrue(plan.isEmpty)
        assertTrue("the reason names the member, got ${plan.skipped}", plan.skipped.single().contains("FImporto"))
    }

    /** Every one of the four names is checked, and any collision refuses the whole property. */
    fun testAPropertyIsRefusedWhenAnyOfItsFourNamesIsTaken() {
        fun refusalFor(member: String): List<String> = plan(
            PascalNewMemberKind.PROPERTY_WITH_ACCESSORS,
            PascalNewMemberRequest("Importo", "Currency"),
            """
            unit U;
            interface
              type TThing = class
              private
                $member
              end;
            implementation
            end.
            """.trimIndent(),
        ).skipped

        assertTrue("the field name", refusalFor("FImporto: Currency;").isNotEmpty())
        assertTrue("the property name", refusalFor("Importo: Currency;").isNotEmpty())
        assertTrue("the getter name", refusalFor("function GetImporto: Currency;").isNotEmpty())
        assertTrue("the setter name", refusalFor("procedure SetImporto(Importo: Currency);").isNotEmpty())
    }

    /**
     * A partial generation would be worse than a refusal, because it looks like it worked.
     *
     * A class with `FImporto` already there must not come out with a property pointing at accessors
     * that were never written.
     */
    fun testACollisionGeneratesNothingAtAll() {
        val result = add(
            PascalNewMemberKind.PROPERTY_WITH_ACCESSORS,
            PascalNewMemberRequest("Importo", "Currency"),
            simpleUnit(),
        )

        assertEquals("the file must be untouched", simpleUnit(), result)
    }

    fun testTheCollisionCheckIsCaseInsensitive() {
        val plan = plan(
            PascalNewMemberKind.PROPERTY_WITH_ACCESSORS,
            PascalNewMemberRequest("importo", "Currency"),
            simpleUnit(),
        )

        assertTrue("Pascal is case-insensitive, so FIMPORTO and FImporto collide", plan.isEmpty)
    }

    fun testANameThatIsNotAnIdentifierIsRefused() {
        listOf("2Cose", "con spazio", "", "Type").forEach { name ->
            val plan = plan(PascalNewMemberKind.FIELD, PascalNewMemberRequest(name, "Integer"), simpleUnit())
            assertTrue("''$name'' must be refused", plan.isEmpty)
        }
    }

    fun testAnEmptyTypeIsRefused() {
        val plan = plan(PascalNewMemberKind.FIELD, PascalNewMemberRequest("FNuovo", "   "), simpleUnit())

        assertTrue(plan.isEmpty)
        assertTrue(plan.skipped.isNotEmpty())
    }

    fun testAPropertyIsRefusedWhenTheFileHasNoImplementationSection() {
        val plan = plan(
            PascalNewMemberKind.PROPERTY_WITH_ACCESSORS,
            PascalNewMemberRequest("Importo", "Currency"),
            """
            unit U;
            interface
              type TThing = class
              end;
            end.
            """.trimIndent(),
        )

        assertTrue("there is nowhere to put the bodies", plan.isEmpty)
        assertTrue(plan.skipped.isNotEmpty())
    }

    // ---------------------------------------------------------------- the whole operation

    /**
     * One undo for a property, which is the reason it is a single plan.
     *
     * Mutating `planProperty` into two consecutive commands is the mutation this test exists to catch.
     */
    fun testAPropertyIsOneUndoableCommand() {
        val file = configure(
            """
            unit U;
            interface
              type TThing = class
              end;
            implementation
            end.
            """.trimIndent(),
        )
        // The document, not the PSI: an undo writes to the document and the PSI catches up at the next
        // commit, so comparing `file.text` reports a stale tree as a failed undo.
        val document = file.fileDocument
        val before = document.text

        PascalAccessorWriter.apply(
            project,
            file,
            PascalAddMember.plan(
                classOf(file),
                PascalNewMemberRequest("Importo", "Currency"),
                PascalNewMemberKind.PROPERTY_WITH_ACCESSORS,
            ),
            "New Property",
        )
        assertTrue("something was generated", document.text != before)

        val editor = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project)
            .getSelectedEditor(file.virtualFile)
        val undo = com.intellij.openapi.command.undo.UndoManager.getInstance(project)
        assertTrue("the generation is undoable at all", undo.isUndoAvailable(editor))
        undo.undo(editor)

        assertEquals("one undo restores the whole file", before, document.text)
    }

    fun testReformattingTheGeneratedFileChangesNothing() {
        val file = configure(
            """
            unit U;
            interface
              type TThing = class(TObject)
              end;
            implementation
            end.
            """.trimIndent(),
        )
        PascalAccessorWriter.apply(
            project,
            file,
            PascalAddMember.plan(
                classOf(file),
                PascalNewMemberRequest("Importo", "Currency"),
                PascalNewMemberKind.PROPERTY_WITH_ACCESSORS,
            ),
        )
        val generated = file.text

        WriteCommandAction.runWriteCommandAction(project) {
            CodeStyleManager.getInstance(project).reformat(file)
        }

        assertEquals("Reformat Code is a no-op on generated code", generated, file.text)
    }

    // ---------------------------------------------------------------- helpers

    private fun simpleUnit(): String =
        """
        unit U;
        interface
          type TThing = class
          private
            FImporto: Currency;
          end;
        implementation
        end.
        """.trimIndent()

    private fun configure(text: String): PascalFile =
        myFixture.configureByText("u.pas", text) as PascalFile

    private fun classOf(file: PascalFile): PascalClassType =
        PsiTreeUtil.findChildOfType(file, PascalClassType::class.java)!!

    private fun plan(
        kind: PascalNewMemberKind,
        request: PascalNewMemberRequest,
        text: String,
    ): PascalAccessorPlan = PascalAddMember.plan(classOf(configure(text)), request, kind)

    /** Drives the shipped writer, not a reimplementation of it. */
    private fun add(kind: PascalNewMemberKind, request: PascalNewMemberRequest, text: String): String {
        val file = configure(text)
        PascalAccessorWriter.apply(project, file, PascalAddMember.plan(classOf(file), request, kind))
        return file.text
    }
}
