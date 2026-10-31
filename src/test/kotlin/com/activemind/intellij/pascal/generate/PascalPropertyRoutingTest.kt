package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Routing an existing property through the accessors being generated.
 *
 * The fixture is `UCliente.pas` from the project this was reported against, reduced but not altered in
 * shape: two private fields, two `published` properties reading and writing them directly, and no
 * accessors at all. That is the case where generating getters and setters leaves them as dead code.
 *
 * This is the only operation in the plugin that rewrites existing declarations, so the tests are as
 * much about what it refuses to touch as about what it changes.
 */
class PascalPropertyRoutingTest : BasePlatformTestCase() {

    private fun cliente(): String =
        """
        unit UCliente;
        interface
          type TCliente = class(TEntitaArchivio)
          private
            FNome: string;
            FEta: Integer;
          published
            property Nome: string read FNome write FNome;
            property Eta: Integer read FEta write FEta;
          end;
        implementation
        end.
        """.trimIndent()

    private fun configure(text: String): PascalFile =
        myFixture.configureByText("ucliente.pas", text) as PascalFile

    private fun fieldsOf(file: PascalFile, vararg names: String): List<PascalFieldDecl> =
        PsiTreeUtil.findChildrenOfType(file, PascalFieldDecl::class.java)
            .filter { names.isEmpty() || PascalMemberExistence.declaredNamesOf(it).any { n -> n in names } }
            .toList()

    private fun candidates(
        kind: PascalAccessorKind,
        text: String = cliente(),
        vararg fields: String,
    ): List<PascalPropertyRewrite> {
        val file = configure(text)
        return PascalGenerateAccessors.routingCandidates(fieldsOf(file, *fields), kind)
    }

    /** Generates and routes in one plan, exactly as the action does when the box is ticked. */
    private fun generateAndRoute(kind: PascalAccessorKind, text: String = cliente()): String {
        val file = configure(text)
        val fields = fieldsOf(file)
        val plan = PascalGenerateAccessors.plan(fields, kind)
        val routing = PascalGenerateAccessors.routingCandidates(fields, kind)
        PascalAccessorWriter.apply(project, file, plan.copy(edits = plan.edits + routing.map { it.edit }))
        return file.text
    }

    // ---------------------------------------------------------------- what is offered

    fun testBothSidesOfBothPropertiesAreOffered() {
        val described = candidates(PascalAccessorKind.GETTERS_AND_SETTERS).map { it.describe() }

        assertEquals(
            listOf(
                "Nome: read FNome → GetNome",
                "Nome: write FNome → SetNome",
                "Eta: read FEta → GetEta",
                "Eta: write FEta → SetEta",
            ),
            described,
        )
    }

    /**
     * Generating getters only must not re-point `write` at a setter that was never written.
     *
     * The tempting shortcut — rewrite both sides whenever a property names the field — produces a unit
     * that does not compile, which is worse than leaving the property alone.
     */
    fun testOnlyTheSideWhoseAccessorWillExistIsOffered() {
        val getters = candidates(PascalAccessorKind.GETTERS).map { it.describe() }
        val setters = candidates(PascalAccessorKind.SETTERS).map { it.describe() }

        assertEquals(listOf("Nome: read FNome → GetNome", "Eta: read FEta → GetEta"), getters)
        assertEquals(listOf("Nome: write FNome → SetNome", "Eta: write FEta → SetEta"), setters)
    }

    /** An accessor that already exists counts: the property can be routed through it. */
    fun testAnAlreadyDeclaredAccessorIsEnoughToOfferTheRewrite() {
        val described = candidates(
            PascalAccessorKind.SETTERS,
            """
            unit U;
            interface
              type TCliente = class
              private
                FNome: string;
              protected
                function GetNome: string;
              published
                property Nome: string read FNome write FNome;
              end;
            implementation
              function TCliente.GetNome: string;
              begin
                Result := FNome;
              end;
            end.
            """.trimIndent(),
        ).map { it.describe() }

        assertTrue("the setter is being generated", described.contains("Nome: write FNome → SetNome"))
        assertTrue("the getter already exists, so read can be routed too", described.contains("Nome: read FNome → GetNome"))
    }

    fun testOnlyTheSelectedFieldsPropertiesAreOffered() {
        val described = candidates(PascalAccessorKind.GETTERS_AND_SETTERS, fields = arrayOf("FNome"))
            .map { it.describe() }

        assertEquals(
            listOf("Nome: read FNome → GetNome", "Nome: write FNome → SetNome"),
            described,
        )
    }

    // ---------------------------------------------------------------- what is left alone

    fun testAPropertyAlreadyUsingAccessorsOffersNothing() {
        val described = candidates(
            PascalAccessorKind.GETTERS_AND_SETTERS,
            """
            unit U;
            interface
              type TCliente = class
              private
                FNome: string;
              published
                property Nome: string read GetNome write SetNome;
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertEquals(emptyList<PascalPropertyRewrite>(), described)
    }

    /** A property reading a field that is not being given accessors is not touched. */
    fun testAPropertyOfAnotherFieldIsNotTouched() {
        val described = candidates(PascalAccessorKind.GETTERS_AND_SETTERS, fields = arrayOf("FNome"))
            .map { it.from }

        assertFalse("FEta was not selected", described.contains("FEta"))
    }

    /** `index`, `stored` and `default` name other things entirely. */
    fun testOnlyReadAndWriteClausesAreConsidered() {
        val described = candidates(
            PascalAccessorKind.GETTERS_AND_SETTERS,
            """
            unit U;
            interface
              type TCliente = class
              private
                FNome: string;
                FStoredFlag: Boolean;
              published
                property Nome: string read FNome write FNome stored FStoredFlag;
              end;
            implementation
            end.
            """.trimIndent(),
        ).map { it.describe() }

        assertEquals(
            "stored must not be rewritten: it names a flag, not an accessor",
            listOf("Nome: read FNome → GetNome", "Nome: write FNome → SetNome"),
            described,
        )
    }

    /** A field without the `F` prefix gets no accessors, so it gets no routing either. */
    fun testAFieldWithoutTheFPrefixOffersNothing() {
        val described = candidates(
            PascalAccessorKind.GETTERS_AND_SETTERS,
            """
            unit U;
            interface
              type TCliente = class
              private
                Nome: string;
              published
                property Cliente: string read Nome write Nome;
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertEquals(emptyList<PascalPropertyRewrite>(), described)
    }

    // ---------------------------------------------------------------- the written result

    /**
     * The whole file after generating and routing, byte for byte.
     *
     * This is the test that would catch an off-by-one in the replacement: a rewrite is the first edit in
     * this plugin that overwrites existing characters, and a wrong length eats a comma or a semicolon.
     */
    fun testTheRoutedFileIsExactlyWhatTheProjectWrites() {
        val result = generateAndRoute(PascalAccessorKind.GETTERS_AND_SETTERS)

        assertEquals(
            """
            unit UCliente;
            interface
              type TCliente = class(TEntitaArchivio)
              private
                FNome: string;
                FEta: Integer;
              protected
                function GetNome: string;
                procedure SetNome(Nome: string);
                function GetEta: Integer;
                procedure SetEta(Eta: Integer);
              published
                property Nome: string read GetNome write SetNome;
                property Eta: Integer read GetEta write SetEta;
              end;
            implementation

              function TCliente.GetNome: string;
              begin
                Result := FNome;
              end;

              procedure TCliente.SetNome(Nome: string);
              begin
                FNome := Nome;
              end;

              function TCliente.GetEta: Integer;
              begin
                Result := FEta;
              end;

              procedure TCliente.SetEta(Eta: Integer);
              begin
                FEta := Eta;
              end;
            end.
            """.trimIndent(),
            result,
        )
    }

    /** Not routing leaves the properties exactly as the author wrote them. */
    fun testWithoutRoutingThePropertiesAreUntouched() {
        val file = configure(cliente())
        val fields = fieldsOf(file)

        PascalAccessorWriter.apply(project, file, PascalGenerateAccessors.plan(fields, PascalAccessorKind.GETTERS_AND_SETTERS))

        assertTrue(
            "the property must still read the field, got:\n${file.text}",
            file.text.contains("property Nome: string read FNome write FNome;"),
        )
    }

    fun testGeneratingAndRoutingIsOneUndoableCommand() {
        val file = configure(cliente())
        val document = file.fileDocument
        val before = document.text
        val fields = fieldsOf(file)
        val plan = PascalGenerateAccessors.plan(fields, PascalAccessorKind.GETTERS_AND_SETTERS)
        val routing = PascalGenerateAccessors.routingCandidates(fields, PascalAccessorKind.GETTERS_AND_SETTERS)

        PascalAccessorWriter.apply(project, file, plan.copy(edits = plan.edits + routing.map { it.edit }))
        assertTrue("something was generated", document.text != before)

        val editor = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project)
            .getSelectedEditor(file.virtualFile)
        val undo = com.intellij.openapi.command.undo.UndoManager.getInstance(project)
        undo.undo(editor)

        assertEquals("one undo restores generation and rewriting together", before, document.text)
    }
}
