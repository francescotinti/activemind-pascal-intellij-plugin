package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.psi.codeStyle.CodeStyleManager
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Override Methods: which ancestor methods are offered, and exactly what gets written.
 *
 * The output tests pin the **whole file**, for the reason `PascalGenerateAccessorsTest` gives: a
 * substring assertion passes on code that compiles and does the wrong thing — an `inherited` call on an
 * abstract method, say, which compiles and aborts at run time.
 *
 * The candidate tests pin the *decision*, which is the half of this feature that is easy to get subtly
 * wrong: a method hidden by a nearer non-virtual `reintroduce` must not be offered, an overload with a
 * different arity must, and `foo` already declared in the class is `Foo` already overridden.
 */
class PascalOverrideMethodsTest : BasePlatformTestCase() {

    // ---------------------------------------------------------------- the required output

    fun testAProcedureIsDeclaredAndImplementedWithInheritedCall() {
        val result = override(
            """
            unit U;
            interface
              type TBase = class
              protected
                procedure Foo(const A: Integer; var B: string); virtual;
              end;
              type TChild = class(TBase)
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertEquals(
            """
            unit U;
            interface
              type TBase = class
              protected
                procedure Foo(const A: Integer; var B: string); virtual;
              end;
              type TChild = class(TBase)
              protected
                procedure Foo(const A: Integer; var B: string); override;
              end;
            implementation

              procedure TChild.Foo(const A: Integer; var B: string);
              begin
                inherited Foo(A, B);
              end;
            end.
            """.trimIndent(),
            result,
        )
    }

    fun testAFunctionAssignsTheInheritedResult() {
        val result = override(
            """
            unit U;
            interface
              type TBase = class
              public
                function Calc(X, Y: Integer): Integer; virtual;
              end;
              type TChild = class(TBase)
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertEquals(
            """
            unit U;
            interface
              type TBase = class
              public
                function Calc(X, Y: Integer): Integer; virtual;
              end;
              type TChild = class(TBase)
              public
                function Calc(X, Y: Integer): Integer; override;
              end;
            implementation

              function TChild.Calc(X, Y: Integer): Integer;
              begin
                Result := inherited Calc(X, Y);
              end;
            end.
            """.trimIndent(),
            result,
        )
    }

    fun testAConstructorCallsTheInheritedConstructor() {
        val result = override(
            """
            unit U;
            interface
              type TBase = class
              public
                constructor Create(AOwner: TObject); virtual;
              end;
              type TChild = class(TBase)
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertTrue(result, result.contains("    constructor Create(AOwner: TObject); override;"))
        assertTrue(
            result,
            result.contains(
                "  constructor TChild.Create(AOwner: TObject);\n  begin\n    inherited Create(AOwner);\n  end;",
            ),
        )
    }

    fun testAnAbstractAncestorGetsNoInheritedCall() {
        // `inherited` on an abstract method compiles and fails at run time (FPC error 211), which is
        // the one outcome a generator must never produce.
        val result = override(
            """
            unit U;
            interface
              type TBase = class
              public
                procedure Run; virtual; abstract;
              end;
              type TChild = class(TBase)
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertEquals(
            """
            unit U;
            interface
              type TBase = class
              public
                procedure Run; virtual; abstract;
              end;
              type TChild = class(TBase)
              public
                procedure Run; override;
              end;
            implementation

              procedure TChild.Run;
              begin

              end;
            end.
            """.trimIndent(),
            result,
        )
    }

    fun testTheOverrideKeepsTheAncestorsVisibilityAndPublishedBecomesPublic() {
        val result = override(
            """
            unit U;
            interface
              type TBase = class
              protected
                procedure P; virtual;
              published
                procedure Q; virtual;
              end;
              type TChild = class(TBase)
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertEquals(
            """
            unit U;
            interface
              type TBase = class
              protected
                procedure P; virtual;
              published
                procedure Q; virtual;
              end;
              type TChild = class(TBase)
              protected
                procedure P; override;
              public
                procedure Q; override;
              end;
            implementation

              procedure TChild.P;
              begin
                inherited P;
              end;

              procedure TChild.Q;
              begin
                inherited Q;
              end;
            end.
            """.trimIndent(),
            result,
        )
    }

    fun testAClassMethodStaysAClassMethodInBothHalves() {
        val result = override(
            """
            unit U;
            interface
              type TBase = class
              public
                class function Kind: string; virtual;
              end;
              type TChild = class(TBase)
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertTrue(result, result.contains("    class function Kind: string; override;"))
        assertTrue(result, result.contains("  class function TChild.Kind: string;\n  begin\n    Result := inherited Kind;\n  end;"))
    }

    fun testAnOverloadWithAnotherArityIsOfferedAndMarkedOverload() {
        val result = override(
            """
            unit U;
            interface
              type TBase = class
              public
                procedure Foo(A: Integer); virtual;
              end;
              type TChild = class(TBase)
              public
                procedure Foo;
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertTrue(result, result.contains("    procedure Foo(A: Integer); overload; override;"))
    }

    fun testTheBodyGoesAfterTheClassOwnMethods() {
        val result = override(
            """
            unit U;
            interface
              type TBase = class
              public
                procedure Foo; virtual;
              end;
              type TChild = class(TBase)
              public
                procedure Own;
              end;
              type TOther = class
              public
                procedure Elsewhere;
              end;
            implementation
              procedure TChild.Own;
              begin
              end;
              procedure TOther.Elsewhere;
              begin
              end;
            end.
            """.trimIndent(),
        )

        assertEquals(
            """
            unit U;
            interface
              type TBase = class
              public
                procedure Foo; virtual;
              end;
              type TChild = class(TBase)
              public
                procedure Own;
                procedure Foo; override;
              end;
              type TOther = class
              public
                procedure Elsewhere;
              end;
            implementation
              procedure TChild.Own;
              begin
              end;

              procedure TChild.Foo;
              begin
                inherited Foo;
              end;
              procedure TOther.Elsewhere;
              begin
              end;
            end.
            """.trimIndent(),
            result,
        )
    }

    // ---------------------------------------------------------------- the candidates

    fun testAMethodAlreadyOverriddenIsNotOfferedCaseInsensitively() {
        val candidates = candidates(
            """
            unit U;
            interface
              type TBase = class
              public
                procedure Foo; virtual;
                procedure Bar; virtual;
              end;
              type TChild = class(TBase)
              public
                procedure foo; override;
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertEquals(listOf("Bar"), candidates.fromPsi().map { it.name })
    }

    fun testAnIntermediateOverrideIsOfferedOnceFromTheNearestAncestor() {
        val candidates = candidates(
            """
            unit U;
            interface
              type TA = class
              public
                procedure Foo; virtual;
              end;
              type TB = class(TA)
              public
                procedure Foo; override;
              end;
              type TChild = class(TB)
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertEquals(listOf("TB"), candidates.fromPsi().map { it.ownerName })
        assertEquals(listOf("Foo"), candidates.fromPsi().map { it.name })
    }

    fun testANonVirtualReintroduceHidesTheVirtualBehindIt() {
        val candidates = candidates(
            """
            unit U;
            interface
              type TA = class
              public
                procedure Foo; virtual;
              end;
              type TB = class(TA)
              public
                procedure Foo; reintroduce;
              end;
              type TChild = class(TB)
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertTrue(candidates.items.toString(), candidates.fromPsi().none { it.name == "Foo" })
    }

    fun testStaticFinalAndPlainMethodsAreNotOffered() {
        val candidates = candidates(
            """
            unit U;
            interface
              type TBase = class
              public
                procedure Plain;
                class procedure Util; static;
                procedure Sealed; virtual; final;
                procedure Dyn; dynamic;
              end;
              type TChild = class(TBase)
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertEquals(listOf("Dyn"), candidates.fromPsi().map { it.name })
    }

    fun testStrictPrivateAndForeignPrivateMethodsAreNotOffered() {
        myFixture.addFileToProject(
            "ubase.pas",
            """
            unit UBase;
            interface
              type TBase = class
              strict private
                procedure Hidden; virtual;
              private
                procedure UnitPrivate; virtual;
              protected
                procedure Visible; virtual;
              end;
            implementation
              procedure TBase.Hidden; begin end;
              procedure TBase.UnitPrivate; begin end;
              procedure TBase.Visible; begin end;
            end.
            """.trimIndent(),
        )
        val candidates = candidates(
            """
            unit U;
            interface
            uses UBase;
              type TChild = class(TBase)
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertEquals(listOf("Visible"), candidates.fromPsi().map { it.name })
        assertEquals(listOf("TBase"), candidates.fromPsi().map { it.ownerName })
    }

    fun testAClassWithNoNamedAncestorOffersTObjectsVirtualsAsBuiltIn() {
        val candidates = candidates(
            """
            unit U;
            interface
              type TChild = class
              end;
            implementation
            end.
            """.trimIndent(),
        )

        val destroy = candidates.items.single { it.name == "Destroy" }
        assertTrue("built in", destroy.wellKnown)
        assertEquals("TObject", destroy.ownerName)
        assertEquals(PascalRoutineKind.DESTRUCTOR, destroy.kind)
        assertTrue(candidates.notes.toString(), candidates.notes.isNotEmpty())
    }

    fun testOverridingDestroyFromTObject() {
        val result = override(
            """
            unit U;
            interface
              type TChild = class(TObject)
              end;
            implementation
            end.
            """.trimIndent(),
            only = setOf("Destroy"),
        )

        assertEquals(
            """
            unit U;
            interface
              type TChild = class(TObject)
              public
                destructor Destroy; override;
              end;
            implementation

              destructor TChild.Destroy;
              begin
                inherited Destroy;
              end;
            end.
            """.trimIndent(),
            result,
        )
    }

    fun testAnUnresolvedAncestorIsReportedNotGuessed() {
        val candidates = candidates(
            """
            unit U;
            interface
              type TChild = class(TMissing)
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertTrue(candidates.items.isEmpty())
        assertTrue(candidates.notes.toString(), candidates.notes.any { it.contains("TMissing") })
    }

    fun testAGenericAncestorMethodIsSkippedWithANote() {
        val candidates = candidates(
            """
            unit U;
            interface
              type TBase = class
              public
                generic procedure Each<T>(X: T); virtual;
                procedure Plain; virtual;
              end;
              type TChild = class(TBase)
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertEquals(listOf("Plain"), candidates.fromPsi().map { it.name })
        assertTrue(candidates.notes.toString(), candidates.notes.any { it.contains("Each") })
    }

    fun testAGenericTargetClassIsRefused() {
        val file = configure(
            """
            unit U;
            interface
              type TBase = class
              public
                procedure Foo; virtual;
              end;
              type TChild<T> = class(TBase)
              end;
            implementation
            end.
            """.trimIndent(),
        )
        val child = classNamed(file, "TChild")
        val candidates = PascalOverrideMethods.candidates(child)

        assertTrue(candidates.items.isEmpty())
        assertTrue(candidates.notes.toString(), candidates.notes.any { it.contains("TChild") })
    }

    fun testAFileWithoutAnImplementationSectionIsRefused() {
        val file = configure(
            """
            program P;
            type TBase = class
            public
              procedure Foo; virtual;
            end;
            type TChild = class(TBase)
            end;
            begin
            end.
            """.trimIndent(),
        )
        val child = classNamed(file, "TChild")
        val plan = PascalOverrideMethods.plan(child, PascalOverrideMethods.candidates(child).items)

        assertTrue(plan.isEmpty)
        assertTrue(plan.skipped.toString(), plan.skipped.any { it.contains("TChild") })
    }

    // ---------------------------------------------------------------- the whole operation

    fun testAllInsertionsAreOneUndoableCommand() {
        val file = configure(
            """
            unit U;
            interface
              type TBase = class
              protected
                procedure P; virtual;
              public
                function F: Integer; virtual;
              end;
              type TChild = class(TBase)
              end;
            implementation
            end.
            """.trimIndent(),
        )
        val document = file.fileDocument
        val before = document.text
        val child = classNamed(file, "TChild")
        PascalAccessorWriter.apply(
            project, file, PascalOverrideMethods.plan(child, PascalOverrideMethods.candidates(child).items),
        )
        assertTrue("something was generated", document.text != before)

        val editor = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project)
            .getSelectedEditor(file.virtualFile)
        val undo = com.intellij.openapi.command.undo.UndoManager.getInstance(project)
        assertTrue(undo.isUndoAvailable(editor))
        undo.undo(editor)

        assertEquals("one undo restores the whole file", before, document.text)
    }

    fun testReformattingTheGeneratedFileChangesNothing() {
        val file = configure(
            """
            unit U;
            interface
              type TBase = class
              protected
                procedure P(const A: Integer); virtual;
              public
                function F: Integer; virtual;
                procedure A; virtual; abstract;
              end;
              type TChild = class(TBase)
              end;
            implementation
            end.
            """.trimIndent(),
        )
        val child = classNamed(file, "TChild")
        PascalAccessorWriter.apply(
            project, file, PascalOverrideMethods.plan(child, PascalOverrideMethods.candidates(child).items),
        )
        val generated = file.text

        WriteCommandAction.runWriteCommandAction(project) {
            CodeStyleManager.getInstance(project).reformat(file)
        }

        assertEquals("Reformat Code is a no-op on generated code", generated, file.text)
    }

    // ---------------------------------------------------------------- helpers

    private fun configure(text: String): PascalFile =
        myFixture.configureByText("u.pas", text) as PascalFile

    private fun classNamed(file: PascalFile, name: String): PascalClassType =
        PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java)
            .first { it.name?.toPascalKey() == name.toPascalKey() }
            .typeRef!!.classType!!

    /** Every class ends in TObject, so its built-in virtuals are always listed: these tests look past them. */
    private fun PascalOverrideCandidates.fromPsi(): List<PascalOverridable> = items.filterNot { it.wellKnown }

    private fun candidates(text: String): PascalOverrideCandidates =
        PascalOverrideMethods.candidates(classNamed(configure(text), "TChild"))

    /** Drives the shipped writer with every PSI-backed candidate, or only the named ones. */
    private fun override(text: String, only: Set<String>? = null): String {
        val file = configure(text)
        val child = classNamed(file, "TChild")
        val chosen = PascalOverrideMethods.candidates(child).items
            .filter { if (only == null) !it.wellKnown else it.name in only }
        PascalAccessorWriter.apply(project, file, PascalOverrideMethods.plan(child, chosen))
        return file.text
    }
}
