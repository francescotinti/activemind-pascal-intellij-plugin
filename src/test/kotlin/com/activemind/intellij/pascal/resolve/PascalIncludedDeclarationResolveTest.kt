package com.activemind.intellij.pascal.resolve

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Go to Declaration on a name that a used unit exports through an include fragment (CLAUDE.md §20.5).
 *
 * Completion reached these through the PSI walk since include composition landed; resolution did not,
 * because the indexed lookup was scoped to the used units' own files and a fragment is another file.
 * `IntToStr` — declared in `sysstrh.inc`, two includes below `sysutils.pp` — completed but gave "Cannot
 * find declaration to go to" (user report, 2026-11-01). The mechanism is pinned here with a fixture shaped
 * like the RTL; `PascalRtlIntegrationTest` repeats it against the real one, opt-in.
 */
class PascalIncludedDeclarationResolveTest : BasePlatformTestCase() {

    private fun addUnitWithFragments() {
        myFixture.addFileToProject("strh.inc", "function Twice(X: Integer): Integer;\nfunction Twice(X, Y: Integer): Integer;\n")
        myFixture.addFileToProject("utilh.inc", "{\$i strh.inc}\ntype\n  TTool = class end;\n")
        myFixture.addFileToProject(
            "tools.pas",
            "unit Tools;\ninterface\n{\$i utilh.inc}\nimplementation\nfunction Twice(X: Integer): Integer; begin Result := X * 2; end;\nfunction Twice(X, Y: Integer): Integer; begin Result := X * Y; end;\nend.",
        )
    }

    private fun resolveAt(text: String, marker: String): com.intellij.psi.PsiElement? {
        myFixture.configureByText("main.pas", text)
        val file = myFixture.file
        return file.findReferenceAt(file.text.indexOf(marker) + 1)?.resolve()
    }

    fun testARoutineDeclaredTwoIncludesDownResolvesFromAnImporter() {
        addUnitWithFragments()
        val target = resolveAt("program Main;\nuses Tools;\nbegin\n  WriteLn(Twice(21));\nend.", "Twice(21)")
        assertNotNull("Twice is exported by Tools through utilh.inc → strh.inc", target)
        assertEquals("strh.inc", target!!.containingFile.name)
        assertTrue(target.text, target.text.contains("Twice(X: Integer)"))
    }

    fun testATypeDeclaredInAFragmentResolvesFromAnImporter() {
        addUnitWithFragments()
        val target = resolveAt("program Main;\nuses Tools;\nvar T: TTool;\nbegin\nend.", "TTool;")
        assertNotNull(target)
        assertEquals("utilh.inc", target!!.containingFile.name)
    }

    fun testTheOverloadSetComesFromTheFragmentToo() {
        addUnitWithFragments()
        myFixture.configureByText("main.pas", "program Main;\nuses Tools;\nbegin\n  WriteLn(Twice(21));\nend.")
        val file = myFixture.file
        val element = file.findElementAt(file.text.indexOf("Twice(21)") + 1)!!
        assertEquals("both overloads are candidates", 2, PascalOverloads.candidates(element, "Twice").size)
        val reference = file.findReferenceAt(file.text.indexOf("Twice(21)") + 1) as com.intellij.psi.PsiPolyVariantReference
        assertEquals("arity picks the one-argument overload", 1, reference.multiResolve(false).size)
    }
}
