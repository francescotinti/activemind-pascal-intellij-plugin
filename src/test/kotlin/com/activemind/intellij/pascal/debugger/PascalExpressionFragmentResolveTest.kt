package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.resolve.PascalMemberResolution
import com.activemind.intellij.pascal.resolve.PascalScopes
import com.intellij.psi.PsiElement
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * A debugger fragment resolves and completes as if written at its context (1.43.0): the program's locals and
 * globals, the host's `uses`, the members of a receiver, and the private members of the class the frame is in.
 * Without a context it knows nothing but builtins and keywords.
 */
class PascalExpressionFragmentResolveTest : BasePlatformTestCase() {

    private val unit = """
        unit UAnagrafica;
        {${'$'}mode objfpc}{${'$'}H+}
        interface
        type
          TAnagrafica = class
          private
            FIdAnagrafica: Int64;
            FCount: Integer;
            function GetIdAnagrafica: Int64;
          public
            function Describe: String;
            function Score: Integer;
            property IdAnagrafica: Int64 read GetIdAnagrafica;
            property Count: Integer read FCount write FCount;
          end;
        implementation
        function TAnagrafica.GetIdAnagrafica: Int64;
        begin
          Result := FIdAnagrafica;
        end;
        function TAnagrafica.Describe: String;
        begin
          Result := 'x';
        end;
        function TAnagrafica.Score: Integer;
        var Other: TAnagrafica;
        begin
          Other := Self;
          Result := FCount + 1; // inside
        end;
        end.
    """.trimIndent()

    private val program = """
        program demo;
        {${'$'}mode objfpc}{${'$'}H+}
        uses UAnagrafica;
        var
          Anagrafica: TAnagrafica;
          N: Integer;
        function Twice(V: Integer): Integer;
        begin
          Result := V * 2;
        end;
        begin
          Anagrafica := TAnagrafica.Create;
          N := 1; // anchor
          WriteLn(N);
        end.
    """.trimIndent()

    private lateinit var programAnchor: PsiElement
    private lateinit var methodAnchor: PsiElement

    override fun setUp() {
        super.setUp()
        val unitFile = myFixture.addFileToProject("UAnagrafica.pas", unit)
        methodAnchor = unitFile.findElementAt(unit.indexOf("// inside"))!!
        val file = myFixture.configureByText("demo.pas", program)
        programAnchor = file.findElementAt(program.indexOf("// anchor"))!!
    }

    private fun fragment(text: String, context: PsiElement?): PascalFile = PascalExpressionFragments.create(project, text, context)

    private fun resolveAt(fragment: PascalFile, name: String): PsiElement? =
        fragment.findReferenceAt(fragment.text.indexOf(name))?.resolve()

    private fun candidates(fragment: PascalFile, offset: Int = 0): Set<String> =
        PascalScopes.completionCandidates(fragment.findElementAt(offset)!!).mapNotNull { it.name }.toSet()

    fun testTheProgramsVariablesResolveFromTheFragment() {
        val fragment = fragment("N + Twice(N)", programAnchor)
        val target = resolveAt(fragment, "N")
        assertNotNull("N resolves through the host", target)
        assertEquals("demo.pas", target!!.containingFile.name)
        assertTrue(target.text, target.text.startsWith("N: Integer"))
        assertEquals("demo.pas", resolveAt(fragment, "Twice")!!.containingFile.name)
        assertTrue(candidates(fragment).containsAll(setOf("N", "Anagrafica", "Twice")))
    }

    fun testTheHostsUsesAndTheReceiversMembersAreReachable() {
        val fragment = fragment("Anagrafica.IdAnagrafica", programAnchor)
        val property = resolveAt(fragment, "IdAnagrafica")
        assertNotNull("the property of the unit's class", property)
        assertEquals("UAnagrafica.pas", property!!.containingFile.name)
        assertTrue("the unit's types are imported through the host's uses", candidates(fragment).contains("TAnagrafica"))
        val receiver = fragment.findElementAt(0)!!
        val members = PascalMemberResolution.membersOfReceiver(receiver).mapNotNull { it.name }.toSet()
        assertTrue(members.toString(), members.containsAll(setOf("IdAnagrafica", "Describe", "Count")))
        assertFalse("a private field is not offered from the program", members.contains("FCount"))
    }

    fun testInsideAMethodTheFrameSeesTheClassAsTheEditorDoes() {
        val fragment = fragment("Other.Count + FIdAnagrafica", methodAnchor)
        // The implicit Self: an unqualified private field resolves from the method's frame.
        assertEquals("UAnagrafica.pas", resolveAt(fragment, "FIdAnagrafica")!!.containingFile.name)
        assertTrue(candidates(fragment).containsAll(setOf("Other", "FCount", "Score")))
        // After `Other.` the editor's visibility rule applies unchanged: public members, not the private field.
        val members = PascalMemberResolution.membersOfReceiver(fragment.findElementAt(0)!!).mapNotNull { it.name }.toSet()
        assertEquals(setOf("Describe", "Score", "IdAnagrafica", "Count"), members)
    }

    fun testWithoutAContextTheFragmentKnowsNoNames() {
        val fragment = fragment("N", null)
        assertNull(resolveAt(fragment, "N"))
        assertFalse(candidates(fragment).contains("N"))
    }

    fun testCompletionInTheFragmentOffersTheScopeAndTheMembers() {
        myFixture.addFileToProject("Extra.pas", "unit Extra;\ninterface\nfunction Extra1: Integer;\nimplementation\nfunction Extra1: Integer; begin Result := 1; end;\nend.\n")

        val members = fragment("Anagrafica.", programAnchor)
        myFixture.configureFromExistingVirtualFile(members.virtualFile!!)
        myFixture.editor.caretModel.moveToOffset(members.textLength)
        myFixture.completeBasic()
        val offered = myFixture.lookupElementStrings.orEmpty()
        assertTrue("members: $offered", offered.containsAll(listOf("IdAnagrafica", "Describe", "Count")))

        val plain = fragment("", programAnchor)
        myFixture.configureFromExistingVirtualFile(plain.virtualFile!!)
        myFixture.completeBasic()
        val names = myFixture.lookupElementStrings.orEmpty()
        assertTrue("plain: $names", names.containsAll(listOf("N", "Anagrafica", "Twice", "nil", "and")))
        assertFalse("declaration keywords are not expression words", names.contains("program") || names.contains("begin"))
        assertFalse("the library stage is skipped: it would write a uses clause into the field", names.contains("Extra1"))

        // The same prefix in a real file does offer the unused unit's routine: the skip above is real.
        myFixture.configureByText("other.pas", "program other;\nbegin\n  Extr<caret>\nend.\n")
        myFixture.completeBasic()
        // A single candidate is inserted without a popup: either way Extra1 was offered.
        val inRealFile = myFixture.lookupElementStrings.orEmpty().contains("Extra1") || myFixture.editor.document.text.contains("Extra1")
        assertTrue("the library stage offers Extra1 in a real file", inRealFile)
    }
}
