package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * What the source says about a frame (1.39.0): the locals' names as written, and the file's globals —
 * the ones `-stack-list-variables` never lists and a program's main body is made of.
 */
class PascalFrameContextsTest : BasePlatformTestCase() {

    fun testLocalNamesComeFromTheRoutineAroundTheAnchor() {
        val text = """
            program demo;
            function Sum(const Values: array of Integer; A, B: Integer): Integer;
            var I, Total: Integer;
            begin
              Total := A + B; // inside
              Result := Total;
            end;
            begin
            end.
        """.trimIndent()
        val file = myFixture.configureByText("demo.pas", text)
        val anchor = file.findElementAt(text.indexOf("// inside"))!!
        val names = PascalFrameContexts.localNamesAround(anchor)
        assertEquals("Values", names["values"])
        assertEquals("A", names["a"])
        assertEquals("B", names["b"])
        assertEquals("I", names["i"])
        assertEquals("Total", names["total"])
        assertEquals("Result", names["result"])
        assertEquals(6, names.size)
    }

    fun testAProgramsGlobalsAreItsVarSectionsInOrder() {
        val text = """
            program demo;
            uses SysUtils;
            var
              Anagrafica: TObject;
              Count, Total: Integer;
            const Limit = 3;
            var Name: string;
            begin
              Count := 1; // here
            end.
        """.trimIndent()
        val file = myFixture.configureByText("demo.pas", text)
        assertEquals(listOf("Anagrafica", "Count", "Total", "Name"), PascalFrameContexts.globalsOf(file))
        // Inside the main body there is no routine: no local names, only globals.
        assertTrue(PascalFrameContexts.localNamesAround(file.findElementAt(text.indexOf("// here"))!!).isEmpty())
    }

    fun testAUnitsGlobalsSpanInterfaceAndImplementation() {
        val text = """
            unit UData;
            interface
            var Shared: Integer;
            implementation
            var Hidden: string;
            procedure P;
            var LocalOnly: Integer;
            begin
            end;
            end.
        """.trimIndent()
        val file = myFixture.configureByText("UData.pas", text)
        assertEquals(listOf("Shared", "Hidden"), PascalFrameContexts.globalsOf(file))
    }

    /** A variable in a branch the configuration proves dead is not a global the program has. */
    fun testADeadBranchDeclaresNoGlobal() {
        PascalDefinesSettings.getInstance(project).let { settings ->
            val state = com.activemind.intellij.pascal.toolchain.PascalToolchainSettings.getInstance(project).state
            state.targetOs = "linux"
            state.targetCpu = "x86_64"
            settings.configurationChanged()
        }
        try {
            val text = """
                program demo;
                var Live: Integer;
                {${'$'}IFDEF WINDOWS}
                var OnlyOnWindows: Integer;
                {${'$'}ENDIF}
                begin
                end.
            """.trimIndent()
            val file = myFixture.configureByText("demo.pas", text)
            assertEquals(listOf("Live"), PascalFrameContexts.globalsOf(file))
        } finally {
            val state = com.activemind.intellij.pascal.toolchain.PascalToolchainSettings.getInstance(project).state
            state.targetOs = ""
            state.targetCpu = ""
            PascalDefinesSettings.getInstance(project).configurationChanged()
        }
    }
}
