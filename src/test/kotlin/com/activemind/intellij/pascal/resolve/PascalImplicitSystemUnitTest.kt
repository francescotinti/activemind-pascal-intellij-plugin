package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Every Pascal file uses `System` without saying so (1.32.0, asked for by the user on 2026-11-01: `Ctrl+B` on
 * `.Free`, `.Create`, `.ClassName` found nothing). The unit's declarations are imported like those of a `uses`
 * entry, and a class without an explicit ancestor descends from `TObject`, so its members resolve too.
 */
class PascalImplicitSystemUnitTest : BasePlatformTestCase() {

    private fun addSystem() {
        myFixture.addFileToProject(
            "system.pp",
            """
            unit System;
            interface
            type
              TObject = class
                constructor Create;
                destructor Destroy; virtual;
                procedure Free;
                function ClassName: ShortString;
              end;
              TClass = class of TObject;
            procedure Halt;
            implementation
            constructor TObject.Create; begin end;
            destructor TObject.Destroy; begin end;
            procedure TObject.Free; begin end;
            function TObject.ClassName: ShortString; begin Result := ''; end;
            procedure Halt; begin end;
            end.
            """.trimIndent(),
        )
    }

    private fun resolveAt(text: String, marker: String, skip: Int = 1) =
        myFixture.configureByText("main.pas", text).let { it.findReferenceAt(it.text.indexOf(marker) + skip)?.resolve() }

    fun testARoutineOfSystemResolvesWithoutAUsesClause() {
        addSystem()
        val target = resolveAt("program Main;\nbegin\n  Halt;\nend.", "Halt;")
        assertTrue("Halt comes from the implicit System, got $target", target is PascalRoutineDecl && target.containingFile.name == "system.pp")
    }

    fun testAMemberOfTObjectResolvesOnAnyClass() {
        addSystem()
        val text = "program Main;\ntype\n  TFoo = class\n    procedure Go;\n  end;\nprocedure TFoo.Go; begin end;\nvar\n  F: TFoo;\n  O: TObject;\nbegin\n  O.Free;\n  F.Free;\n  F := TFoo.Create;\nend."
        val onObject = resolveAt(text, "O.Free", 3)
        assertTrue("O.Free resolves into System, got $onObject", onObject is PascalRoutineDecl && onObject.containingFile.name == "system.pp")
        val inherited = resolveAt(text, "F.Free", 3)
        assertTrue("F.Free is inherited from the implicit TObject, got $inherited", inherited is PascalRoutineDecl && inherited.containingFile.name == "system.pp")
        val constructor = resolveAt(text, "TFoo.Create", 6)
        assertTrue("TFoo.Create is TObject's constructor, got $constructor", constructor is PascalRoutineDecl && constructor.containingFile.name == "system.pp")
    }

    fun testAnExplicitUsesSystemImportsItOnce() {
        addSystem()
        val file = myFixture.configureByText("main.pas", "program Main;\nuses System;\nbegin\n  Halt;\nend.")
        val element = file.findElementAt(file.text.indexOf("Halt;") + 1)!!
        assertEquals(1, PascalOverloads.candidates(element, "Halt").size)
    }
}
