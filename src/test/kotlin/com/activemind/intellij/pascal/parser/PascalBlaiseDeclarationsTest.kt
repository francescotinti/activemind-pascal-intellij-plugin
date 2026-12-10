package com.activemind.intellij.pascal.parser

import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The declarations of the Blaise dialect (ADR-0005): member attributes, `static` methods, a generic method
 * defined outside its class, `reference to` routine types.
 *
 * Every fixture is accepted by `blaise --check` (0.16.2, measured 2026-12-07) and comes from what failed
 * in Blaise's own RTL and standard library. They are read in a project whose compiler is Blaise and only
 * there: `testInAFreePascalProject…` parses each of them in a Free Pascal project, where it is the syntax
 * error fpc reports.
 */
class PascalBlaiseDeclarationsTest : BasePlatformTestCase() {

    override fun setUp() {
        super.setUp()
        compiler(PascalCompilerKind.BLAISE)
    }

    override fun tearDown() {
        try {
            compiler(PascalCompilerKind.FPC)
        } finally {
            super.tearDown()
        }
    }

    private fun compiler(kind: PascalCompilerKind) {
        PascalToolchainSettings.getInstance(project).state.compilerKind = kind.name
        PascalDefinesSettings.getInstance(project).configurationChanged()
    }

    private fun errorsOf(file: PsiFile): List<String> =
        PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java)
            .map { "${it.errorDescription} at '${it.text.take(20)}'" }

    private fun parseCleanly(name: String, text: String): PsiFile {
        val file = myFixture.configureByText(name, text.trimIndent())
        assertEquals("unexpected parse errors", emptyList<String>(), errorsOf(file))
        return file
    }

    private val attributes = """
        unit attrs;
        interface
        type
          TNode = class
          private
            [Unretained] FOwner: TNode;
            [Weak] FPeer: TNode;
            FName: string;
          public
            [Unretained] Next: TNode;
            function Owner: TNode;
          end;
          TRec = record
            [Unretained] Ref: TNode;
            X: Int32;
          end;
        implementation
        function TNode.Owner: TNode;
        begin
          Result := FOwner;
        end;
        end.
    """

    fun testAnAttributeBeforeAFieldLeavesTheFieldItsName() {
        val file = parseCleanly("attrs.pas", attributes)

        val fields = PsiTreeUtil.findChildrenOfType(file, PascalFieldDecl::class.java).map { it.name }
        assertEquals(listOf("FOwner", "FPeer", "FName", "Next", "Ref", "X"), fields)
        assertEquals(listOf("TNode", "TRec"), PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java).map { it.name })
    }

    fun testAFieldBehindAnAttributeResolves() {
        myFixture.configureByText("attrs.pas", attributes.trimIndent().replace("Result := FOwner", "Result := FOw<caret>ner"))

        val target = myFixture.getReferenceAtCaretPositionWithAssertion().resolve()

        assertTrue(target?.text, target is PascalFieldDecl && target.text.startsWith("FOwner: TNode"))
    }

    /** Truncated: the attribute is all there is. The members around it survive. */
    fun testAnAttributeWithNothingAfterItCostsOnlyItself() {
        val file = myFixture.configureByText(
            "attrs.pas",
            attributes.trimIndent().replace("[Weak] FPeer: TNode;", "[Weak"),
        )

        val fields = PsiTreeUtil.findChildrenOfType(file, PascalFieldDecl::class.java).map { it.name }
        assertTrue(fields.toString(), fields.containsAll(listOf("FOwner", "Next", "Ref", "X")))
        assertEquals(listOf("Owner", "TNode.Owner"), PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).map { it.text.substringAfter("function ").substringBefore(":") })
    }

    private val statics = """
        program stat;
        type
          TUuid = record
            Hi: Int64;
            static function Make(A: Int64): TUuid;
          end;
          TList<T> = class
            function Map<R>(A: R): R;
          end;
        static function TUuid.Make(A: Int64): TUuid;
        begin
          Result.Hi := A;
        end;
        function TList<T>.Map<R>(A: R): R;
        begin
          Result := A;
        end;
        procedure Run;
        begin
          WriteLn(TUuid.Make(1));
        end;
        begin
          Run();
        end.
    """

    fun testAStaticMethodAndAGenericMethodAreRoutinesWithTheirNames() {
        val file = parseCleanly("stat.pas", statics)

        val routines = PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).map { it.name }
        assertEquals(listOf("Make", "Map", "Make", "Map", "Run"), routines)
        // `static` is a word of the declaration, never its name and never a member of its own.
        val names = PsiTreeUtil.findChildrenOfType(file, PascalNamedElement::class.java).mapNotNull { it.name }
        assertFalse(names.toString(), names.any { it.equals("static", ignoreCase = true) })
    }

    fun testAStaticMethodIsFoundThroughItsType() {
        myFixture.configureByText("stat.pas", statics.trimIndent().replace("WriteLn(TUuid.Make(1))", "WriteLn(TUuid.Ma<caret>ke(1))"))

        val target = myFixture.getReferenceAtCaretPositionWithAssertion().resolve()

        assertTrue(target?.text, target is PascalRoutineDecl && target.text.startsWith("static function Make"))
    }

    /** `static` and `reference` are ordinary names to Free Pascal (the fixture compiles with fpc 3.2.3). */
    fun testInAFreePascalProjectStaticAndReferenceAreOrdinaryNames() {
        compiler(PascalCompilerKind.FPC)
        val file = parseCleanly(
            "names.pas",
            """
            program names;
            {${'$'}mode objfpc}
            type
              TBox = class
                static: Integer;
                reference: Integer;
              end;
            var
              static: Integer;
              reference: Integer;
            procedure Show;
            begin
              WriteLn(static, reference);
            end;
            begin
              static := 1;
              reference := static;
            end.
            """,
        )

        assertEquals(listOf("static", "reference"), PsiTreeUtil.findChildrenOfType(file, PascalFieldDecl::class.java).map { it.name })
    }

    /** Truncated: `static` with the heading still being typed. */
    fun testAnUnfinishedStaticMethodCostsOnlyItself() {
        val file = myFixture.configureByText(
            "stat.pas",
            statics.trimIndent().replace("static function TUuid.Make(A: Int64): TUuid;", "static function TUuid."),
        )

        val routines = PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).mapNotNull { it.name }
        assertTrue(routines.toString(), routines.containsAll(listOf("Map", "Run")))
    }

    private val references = """
            program refs;
            type
              TCmp = reference to function(A, B: Int64): Int32;
              TProc = reference to procedure;
              TFunc<T, R> = reference to function(AArg: T): R;
              TPlain = procedure(X: Int32);
            var
              C: TCmp;
            begin
            end.
    """

    fun testAReferenceToARoutineIsARoutineType() {
        val file = parseCleanly("refs.pas", references)

        val types = PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java).toList()
        assertEquals(listOf("TCmp", "TProc", "TFunc", "TPlain"), types.map { it.name })
        assertTrue(types.all { it.typeRef?.routineType != null })
    }

    /** The other half of the contract (ADR-0005): none of this is Free Pascal, and a Free Pascal project says so. */
    fun testInAFreePascalProjectEachOfTheseIsASyntaxError() {
        compiler(PascalCompilerKind.FPC)

        for ((name, text) in listOf("attrs.pas" to attributes, "stat.pas" to statics, "refs.pas" to references)) {
            val file = myFixture.configureByText(name, text.trimIndent())
            assertTrue("$name parsed cleanly as Free Pascal", errorsOf(file).isNotEmpty())
        }
        // One by one, so that no form hides behind another's error. The attribute is not the first member:
        // a bracketed name right after `class` has always been read as an interface's GUID, in both dialects.
        // And `static` inside a type body is absent on purpose: there the Free Pascal grammar has always
        // taken a lone identifier for a visibility word, so it was never an error — nor is it one now.
        val forms = listOf(
            "type T = class\n X: Integer;\n [Weak] F: TObject;\n end;",
            "type T = class end;\nstatic function T.Make: Integer;\nbegin\nend;",
            "type TList<T> = class end;\nfunction TList<T>.Map<R>(A: R): R;\nbegin\nend;",
            "type TProc = reference to procedure;",
        )
        for (form in forms) {
            val file = myFixture.configureByText("one.pas", "program one;\n$form\nbegin\nend.")
            assertTrue("accepted as Free Pascal: $form", errorsOf(file).isNotEmpty())
        }
    }

    /** And each of the same forms, alone, is read in Blaise — the control for the test above. */
    fun testInABlaiseProjectEachOfTheSameFormsParses() {
        val forms = listOf(
            "type T = class\n X: Integer;\n [Weak] F: TObject;\n end;",
            "type T = record\n static function Make: Integer;\n end;",
            "type T = class end;\nstatic function T.Make: Integer;\nbegin\nend;",
            "type TList<T> = class end;\nfunction TList<T>.Map<R>(A: R): R;\nbegin\nend;",
            "type TProc = reference to procedure;",
        )
        for (form in forms) {
            val file = myFixture.configureByText("one.pas", "program one;\n$form\nbegin\nend.")
            assertEquals(form, emptyList<String>(), errorsOf(file))
        }
    }

    /**
     * Type-level members the way Blaise writes them (measured on 0.16.2, the fixture passes `--check`): the
     * `static` section qualifier, `var` before fields, `static property`, and `property` as a field's name.
     */
    private val staticMembers = """
        program stat2;
        type
          TCounter = class
          private static var
            FNext: Int32;
          strict private static var
            FSeed: Int32;
          private var
            FOwn: Int32;
          public static const
            Limit = 10;
          public
            var FOpen: Int32;
            static property Next: Int32 read FNext write FNext;
            static function NextId(): Int32;
          end;
          TPoint = record
            X: Int32;
            static function Make(AX: Int32): TPoint;
          private static var
            FMade: Int32;
          end;
          TEvent = record
            window: Int32;
            property: Int32;
          end;

        static function TCounter.NextId(): Int32;
        begin
          FNext := FNext + 1;
          Result := FNext;
        end;

        static function TPoint.Make(AX: Int32): TPoint;
        begin
          FMade := FMade + 1;
          Result.X := AX;
        end;

        var
          E: TEvent;
        begin
          TCounter.Next := 4;
          E.property := TCounter.NextId() + TCounter.Limit + TPoint.Make(1).X;
          WriteLn(E.property);
        end.
    """.trimIndent()

    fun testStaticSectionsAndPropertiesKeepEveryMemberItsName() {
        val file = parseCleanly("stat2.pas", staticMembers)

        assertEquals(
            listOf("FNext", "FSeed", "FOwn", "FOpen", "X", "FMade", "window", "property"),
            PsiTreeUtil.findChildrenOfType(file, PascalFieldDecl::class.java).map { it.name },
        )
        assertEquals(listOf("Next"), PsiTreeUtil.findChildrenOfType(file, com.activemind.intellij.pascal.psi.PascalPropertyDecl::class.java).map { it.name })
        assertEquals(listOf("Limit"), PsiTreeUtil.findChildrenOfType(file, com.activemind.intellij.pascal.psi.PascalConstDecl::class.java).map { it.name })
        assertEquals(listOf("TCounter", "TPoint", "TEvent"), PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java).map { it.name })
    }

    fun testAStaticFieldAndAFieldCalledPropertyResolve() {
        myFixture.configureByText("stat2.pas", staticMembers.replace("Result := FNext;", "Result := FNe<caret>xt;"))
        val static = myFixture.getReferenceAtCaretPositionWithAssertion().resolve()
        assertTrue(static?.text, static is PascalFieldDecl && static.text.startsWith("FNext: Int32"))

        myFixture.configureByText("stat3.pas", staticMembers.replace("WriteLn(E.property);", "WriteLn(E.prop<caret>erty);"))
        val named = myFixture.getReferenceAtCaretPositionWithAssertion().resolve()
        assertTrue(named?.text, named is PascalFieldDecl && named.text.startsWith("property: Int32"))
    }

    /** fpc: `"=" expected` at the static method, `"END" expected but "PROPERTY" found` at the field. */
    fun testInAFreePascalProjectStaticPropertiesAndAFieldCalledPropertyAreErrors() {
        compiler(PascalCompilerKind.FPC)
        val file = myFixture.configureByText("stat2.pas", staticMembers)

        val errors = errorsOf(file)
        assertTrue(errors.toString(), errors.any { it.contains("at ':'") || it.contains("IDENTIFIER expected") })
        assertFalse(PsiTreeUtil.findChildrenOfType(file, PascalFieldDecl::class.java).any { it.name == "property" })
    }

    /** Truncated: the property still being typed. The members after it survive. */
    fun testAnUnfinishedStaticPropertyCostsOnlyItself() {
        val file = myFixture.configureByText(
            "stat2.pas",
            staticMembers.replace("static property Next: Int32 read FNext write FNext;", "static property"),
        )

        val routines = PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).mapNotNull { it.name }
        assertTrue(routines.toString(), routines.containsAll(listOf("NextId", "Make")))
        assertTrue(PsiTreeUtil.findChildrenOfType(file, PascalFieldDecl::class.java).map { it.name }.containsAll(listOf("FOpen", "X", "property")))
    }

    /**
     * An attribute before a type and before a variable, and the capture list of an anonymous routine
     * (`blaise --check` 0.16.2 accepts the fixture; it wants the word `Weak` first in the list).
     */
    private val attributesOutside = """
        program attr2;
        type
          TableAttribute = class(TCustomAttribute)
            FName: string;
            constructor Create(const AName: string);
          end;
          KeyAttribute = class(TCustomAttribute)
          end;

          [Table('people')]
          TPerson = class
            [Key] FId: Int32;
            FName: string;
          end;

          [Key]
          [Table('points')]
          TPoint = record
            X: Int32;
          end;

          TAction = reference to procedure();

          TOwner = class
            FCount: Int32;
            function Later(AOther: TOwner): TAction;
          end;

        constructor TableAttribute.Create(const AName: string);
        begin
          FName := AName;
        end;

        function TOwner.Later(AOther: TOwner): TAction;
        begin
          Result := procedure [Weak Self] ()
          begin
            FCount := FCount + 1;
          end;
        end;

        var
          [Weak] Shared: TOwner;
          [Unretained] Borrowed: TOwner;
          Plain: Int32;
        begin
          Plain := 1;
          WriteLn(Plain);
        end.
    """.trimIndent()

    fun testAnAttributeBeforeATypeOrAVariableLeavesItsName() {
        val file = parseCleanly("attr2.pas", attributesOutside)

        assertEquals(
            listOf("TableAttribute", "KeyAttribute", "TPerson", "TPoint", "TAction", "TOwner"),
            PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java).map { it.name },
        )
        assertEquals(
            listOf("Shared", "Borrowed", "Plain"),
            PsiTreeUtil.findChildrenOfType(file, com.activemind.intellij.pascal.psi.PascalVarDecl::class.java).map { it.name },
        )
        assertEquals(listOf("[Weak Self]"), PsiTreeUtil.findChildrenOfType(file, com.activemind.intellij.pascal.psi.PascalCaptureList::class.java).map { it.text })
    }

    fun testAFieldUsedInsideAClosureWithACaptureListResolves() {
        myFixture.configureByText("attr2.pas", attributesOutside.replace("FCount := FCount + 1;", "FCount := FCo<caret>unt + 1;"))

        val target = myFixture.getReferenceAtCaretPositionWithAssertion().resolve()

        assertTrue(target?.text, target is PascalFieldDecl && target.text.startsWith("FCount: Int32"))
    }

    /** fpc: `"identifier" expected but "[" found` at the first attribute. */
    fun testInAFreePascalProjectAnAttributeBeforeATypeIsASyntaxError() {
        compiler(PascalCompilerKind.FPC)
        val file = myFixture.configureByText("attr2.pas", attributesOutside)

        assertTrue(errorsOf(file).isNotEmpty())
        assertTrue(PsiTreeUtil.findChildrenOfType(file, com.activemind.intellij.pascal.psi.PascalCaptureList::class.java).isEmpty())
    }

    /** Truncated: the attribute before a type still being typed. The types around it survive. */
    fun testAnUnfinishedAttributeBeforeATypeCostsOnlyItself() {
        val file = myFixture.configureByText("attr2.pas", attributesOutside.replace("[Table('people')]", "[Table("))

        val types = PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java).map { it.name }
        assertTrue(types.toString(), types.containsAll(listOf("TableAttribute", "KeyAttribute", "TPoint", "TOwner")))
    }
}
