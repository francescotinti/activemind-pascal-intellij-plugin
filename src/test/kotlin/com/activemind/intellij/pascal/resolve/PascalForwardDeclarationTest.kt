package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * `TStream = class;` and, 700 lines later, `TStream = class(TObject) … end;` — the RTL headers forward-declare
 * most of their classes. A name with two declarations used to resolve to the first in file order, the forward
 * one, whose type has no body: `L.Add` on a `TStringList` found no member, and `Ctrl+B` on the type name landed
 * on the one-line stub instead of the class (user report, 2026-11-01). The complete declaration wins wherever
 * declarations are looked up by name: in the file, across units, in the overload candidates.
 */
class PascalForwardDeclarationTest : BasePlatformTestCase() {

    private val unit = """
        unit Shapes;
        interface
        type
          TShape = class;
          TCanvas = class
            procedure Draw(S: TShape);
          end;
          TShape = class(TObject)
            procedure Paint(C: TCanvas);
          end;
        implementation
        procedure TCanvas.Draw(S: TShape); begin end;
        procedure TShape.Paint(C: TCanvas); begin end;
        end.
        """.trimIndent()

    fun testAMemberResolvesThroughTheCompleteDeclarationAcrossUnits() {
        myFixture.addFileToProject("Shapes.pas", unit)
        myFixture.configureByText("Main.pas", "program Main;\nuses Shapes;\nvar S: TShape;\nbegin\n  S.Paint(nil);\nend.")
        val file = myFixture.file
        val member = file.findReferenceAt(file.text.indexOf("Paint(") + 1)?.resolve()
        assertTrue("S.Paint resolves to the method, got $member", member is PascalRoutineDecl)
        val type = file.findReferenceAt(file.text.indexOf("TShape;") + 1)?.resolve()
        assertTrue("TShape goes to the complete declaration, got '${type?.text?.take(30)}'", type is PascalTypeDecl && type.text.contains("class(TObject)"))
    }

    fun testTheSameHoldsInsideTheDeclaringFile() {
        val file = myFixture.configureByText(
            "Main.pas",
            """
            program Main;
            type
              TShape = class;
              TCanvas = class
                procedure Draw(S: TShape);
              end;
              TShape = class(TObject)
                procedure Paint(C: TCanvas);
              end;
            var S: TShape;
            begin
              S.Paint(nil);
            end.
            """.trimIndent(),
        )
        val member = file.findReferenceAt(file.text.indexOf("S.Paint(") + 3)?.resolve()
        assertTrue("S.Paint resolves to the method, got $member", member is PascalRoutineDecl)
        val type = file.findReferenceAt(file.text.indexOf("var S: TShape") + 8)?.resolve()
        assertTrue("TShape goes to the complete declaration, got '${type?.text?.take(30)}'", type is PascalTypeDecl && type.text.contains("class(TObject)"))
    }
}
