package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.debugger.PascalDebugExpressions.Result
import com.intellij.psi.PsiElement
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * What the debugger sends to GDB for a Pascal expression (1.38.0).
 *
 * The report: `IntToStr(Anagrafica.IdAnagrafica)` in Evaluate answered "Type TAnagrafica has no component
 * named IdAnagrafica" — GDB has no properties, and calling `IntToStr` would have crashed the program. The
 * fixture mirrors the user's unit: `published` properties read through trivial getters.
 */
class PascalDebugExpressionsTest : BasePlatformTestCase() {

    private val unit = """
        unit UAnagrafica;
        {${'$'}mode objfpc}{${'$'}H+}
        interface
        uses SysUtils;
        type
          TTipo = (tipoCliente, tipoFornitore);
          TPunto = record X, Y: Integer; end;
          TAnagrafica = class
          private
            FIdAnagrafica: Int64;
            FRagioneSociale: String;
            FTipo: TTipo;
            FPunto: TPunto;
            FCount: Integer;
            function GetIdAnagrafica: Int64;
            function GetRagioneSociale: String;
            function GetTipo: TTipo;
            function GetDoubled: Integer;
            function GetLabel: String;
            function GetPunto: TPunto;
          public
            function Describe: String;
            function Score: Integer;
            property IdAnagrafica: Int64 read GetIdAnagrafica;
            property RagioneSociale: String read GetRagioneSociale;
            property Tipo: TTipo read GetTipo;
            property Doubled: Integer read GetDoubled;
            property Etichetta: String read GetLabel;
            property Punto: TPunto read GetPunto;
            property Count: Integer read FCount write FCount;
          end;
        implementation
        function TAnagrafica.GetIdAnagrafica: Int64;
        begin
          Result := FIdAnagrafica;
        end;
        function TAnagrafica.GetRagioneSociale: String;
        begin
          Result := Self.FRagioneSociale;
        end;
        function TAnagrafica.GetTipo: TTipo;
        begin
          Result := FTipo;
        end;
        function TAnagrafica.GetDoubled: Integer;
        begin
          Result := FCount * 2;
        end;
        function TAnagrafica.GetLabel: String;
        begin
          Result := 'L:' + FRagioneSociale;
        end;
        function TAnagrafica.GetPunto: TPunto;
        begin
          Result := FPunto;
        end;
        function TAnagrafica.Describe: String;
        begin
          Result := FRagioneSociale;
        end;
        function TAnagrafica.Score: Integer;
        begin
          Result := FCount + 1;
        end;
        end.
    """.trimIndent()

    private val program = """
        program demo;
        {${'$'}mode objfpc}{${'$'}H+}
        uses SysUtils, UAnagrafica;
        var
          Anagrafica: TAnagrafica;
          Elenco: array of TAnagrafica;
          N: Integer;
        // The light test has no RTL: the same shape as SysUtils' IntToStr, declared here so it resolves.
        function IntToStr(V: Int64): String;
        begin
          Result := '';
        end;
        function Twice(V: Integer): Integer;
        begin
          Result := V * 2;
        end;
        begin
          Anagrafica := TAnagrafica.Create;
          N := 1; // anchor
          WriteLn(IntToStr(Anagrafica.IdAnagrafica));
        end.
    """.trimIndent()

    private lateinit var anchor: PsiElement

    override fun setUp() {
        super.setUp()
        myFixture.addFileToProject("UAnagrafica.pas", unit)
        val file = myFixture.configureByText("demo.pas", program)
        anchor = file.findElementAt(program.indexOf("// anchor"))!!
    }

    private fun gdb(expression: String): String {
        val result = PascalDebugExpressions.rewrite(project, expression, anchor)
        assertTrue("expected a GDB expression, got $result", result is Result.Gdb)
        return (result as Result.Gdb).text
    }

    private fun refused(expression: String): Result.Refused {
        val result = PascalDebugExpressions.rewrite(project, expression, anchor)
        assertTrue("expected a refusal, got $result", result is Result.Refused)
        return result as Result.Refused
    }

    fun testATrivialGetterBecomesItsField() {
        assertEquals("Anagrafica.FIdAnagrafica", gdb("Anagrafica.IdAnagrafica"))
        // `Result := Self.FField` is the same shape; strings included — no call is made.
        assertEquals("Anagrafica.FRagioneSociale", gdb("Anagrafica.RagioneSociale"))
        assertEquals("Anagrafica.FTipo", gdb("Anagrafica.Tipo"))
    }

    fun testAFieldBackedPropertyBecomesItsField() {
        assertEquals("Anagrafica.FCount", gdb("Anagrafica.Count"))
    }

    /**
     * The getter lives in another unit: GDB cannot resolve `GetDoubled` from the program's frame, so the call
     * becomes a placeholder evaluated in C mode as `'UAnagrafica.pas'::GetDoubled(Anagrafica)` (1.41.1).
     */
    fun testAGetterWithLogicInAnotherUnitIsAnExternalCall() {
        val result = PascalDebugExpressions.rewrite(project, "Anagrafica.Doubled + 1", anchor) as Result.Gdb
        assertEquals("__ext0 + 1", result.text)
        assertEquals(listOf(PascalDebugExpressions.ExternalCall("__ext0", "'UAnagrafica.pas'::GetDoubled(Anagrafica)")), result.externalCalls)
        assertEquals("Score(Anagrafica)", (PascalDebugExpressions.rewrite(project, "Anagrafica.Score", anchor) as Result.Gdb).externalCalls.single().cText.substringAfter("::"))
    }

    /** A routine of the program's own file is resolved by GDB from the frame: no placeholder. */
    fun testARoutineInTheSameFileIsCalledPlainly() {
        val result = PascalDebugExpressions.rewrite(project, "Twice(N)", anchor) as Result.Gdb
        assertEquals("Twice(N)", result.text)
        assertTrue(result.externalCalls.isEmpty())
    }

    fun testAGetterWithLogicAndAManagedResultIsRefused() {
        val refusal = refused("Anagrafica.Etichetta")
        assertTrue(refusal.reason, refusal.reason.contains("Etichetta") && refusal.reason.contains("GetLabel"))
    }

    /** A trivial getter returning a record is still a field read: no call, no crash, whatever the type. */
    fun testATrivialGetterOfARecordIsItsFieldToo() {
        assertEquals("Anagrafica.FPunto", gdb("Anagrafica.Punto"))
    }

    /** The user's own line: the call is refused, and what it was given is offered instead. */
    fun testACallToAStringFunctionIsRefusedWithItsArguments() {
        val refusal = refused("IntToStr(Anagrafica.IdAnagrafica)")
        assertTrue(refusal.reason, refusal.reason.contains("IntToStr"))
        assertEquals(listOf("Anagrafica.FIdAnagrafica"), refusal.arguments)
    }

    fun testAMethodCallWithAScalarResultIsRewrittenWithTheObjectFirst() {
        for (text in listOf("Anagrafica.Score()", "Anagrafica.Score")) {
            val result = PascalDebugExpressions.rewrite(project, text, anchor) as Result.Gdb
            assertEquals("__ext0", result.text)
            assertEquals("'UAnagrafica.pas'::Score(Anagrafica)", result.externalCalls.single().cText)
        }
    }

    fun testAMethodReturningAStringIsRefused() {
        assertTrue(refused("Anagrafica.Describe").reason.contains("Describe"))
    }

    fun testPlainNamesAndOperatorsPassThrough() {
        assertEquals("N", gdb("N"))
        assertEquals("N * 2 + 1", gdb("N * 2 + 1"))
        assertEquals("Anagrafica", gdb("Anagrafica"))
        assertEquals("Anagrafica.FCount", gdb("Anagrafica.FCount"))
    }

    /** A condition such as `Anagrafica.RagioneSociale = 'Rossi'`: the property is rewritten, the literal kept. */
    fun testAStringLiteralInAComparisonPassesThrough() {
        assertEquals("Anagrafica.FRagioneSociale = 'Rossi'", gdb("Anagrafica.RagioneSociale = 'Rossi'"))
        assertEquals("(N > 1) and (Anagrafica.FCount = 3)", gdb("(N > 1) and (Anagrafica.Count = 3)"))
    }

    fun testWhatThePsiCannotResolvePassesThroughUnchanged() {
        assertEquals("Nowhere.Prop", gdb("Nowhere.Prop"))
        assertEquals("Anagrafica.NoSuchMember", gdb("Anagrafica.NoSuchMember"))
        assertEquals("1 +", gdb("1 +")) // does not parse: GDB will say so
    }

    fun testAnIndexedElementIsTypedThroughTheArray() {
        assertEquals("Elenco[0].FIdAnagrafica", gdb("Elenco[0].IdAnagrafica"))
    }

    fun testSelfInsideAMethodIsThis() {
        val method = myFixture.configureByText(
            "UMetodo.pas",
            """
            unit UMetodo;
            {${'$'}mode objfpc}{${'$'}H+}
            interface
            type
              TBox = class
              private
                FSize: Integer;
                function GetSize: Integer;
              public
                property Size: Integer read GetSize;
                procedure Grow;
              end;
            implementation
            function TBox.GetSize: Integer;
            begin
              Result := FSize;
            end;
            procedure TBox.Grow;
            begin
              FSize := FSize + 1; // inside
            end;
            end.
            """.trimIndent(),
        )
        val inside = method.findElementAt(method.text.indexOf("// inside"))!!
        val result = PascalDebugExpressions.rewrite(project, "Self.Size", inside) as Result.Gdb
        assertEquals("this.FSize", result.text)
    }

    /**
     * A getter of a *library* unit (the RTL) is never called: `TStream.Position` on a TFileStream answered a
     * random number from GDB and moved the file position (1.41.2). The refusal names the unit.
     */
    fun testAGetterWithLogicInALibraryUnitIsRefused() {
        val library = java.nio.file.Files.createTempDirectory("fake-rtl")
        try {
            java.nio.file.Files.writeString(
                library.resolve("ustream.pas"),
                """
                unit ustream;
                interface
                type
                  TStreamLike = class
                  private
                    FHandle: Integer;
                    function GetPosition: Int64;
                  public
                    property Position: Int64 read GetPosition;
                  end;
                implementation
                function TStreamLike.GetPosition: Int64; begin Result := FHandle * 2; end;
                end.
                """.trimIndent(),
            )
            val root = com.intellij.openapi.vfs.LocalFileSystem.getInstance().refreshAndFindFileByNioFile(library)!!
            com.intellij.testFramework.PsiTestUtil.addLibrary(myFixture.module, "fake-rtl", library.toString(), arrayOf(), arrayOf(""))
            assertTrue(com.intellij.openapi.roots.ProjectFileIndex.getInstance(project).isInLibrary(root.findChild("ustream.pas")!!))
            val text = "program s;\nuses ustream;\nvar Stream: TStreamLike;\nbegin\n  Stream := nil; // here\nend.\n"
            val file = myFixture.configureByText("s.pas", text)
            val here = file.findElementAt(text.indexOf("// here"))!!
            val result = PascalDebugExpressions.rewrite(project, "Stream.Position = 3", here)
            assertTrue("expected a refusal, got $result", result is Result.Refused)
            assertTrue((result as Result.Refused).reason, result.reason.contains("ustream.pas") && result.reason.contains("GetPosition"))
        } finally {
            library.toFile().deleteRecursively()
        }
    }

    fun testWithoutAContextEverythingPassesThrough() {
        val result = PascalDebugExpressions.rewrite(project, "Anagrafica.IdAnagrafica", null) as Result.Gdb
        assertEquals("Anagrafica.IdAnagrafica", result.text)
    }
}
