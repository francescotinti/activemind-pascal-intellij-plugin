package com.activemind.intellij.pascal.index

import com.activemind.intellij.pascal.hierarchy.PascalClassGraph
import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.resolve.PascalIncludes
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.activemind.intellij.pascal.types.PascalMembers
import com.activemind.intellij.pascal.types.PascalTypeInference
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiNamedElement
import com.intellij.psi.StubBasedPsiElement
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.stubs.StubIndex
import com.intellij.psi.stubs.StubIndexKey
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.IndexingTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.util.indexing.FileBasedIndex

/**
 * The indices honour the conditional configuration (CLAUDE.md §20.4: "non indicizzare simboli inattivi
 * come attivi nella configurazione selezionata").
 *
 * A declaration in a branch the configuration can prove dead gets no stub, so it is absent from every
 * index, from cross-unit resolution, completion, the hierarchy and Go to Symbol; the same predicate hides
 * it from resolution inside its own file. When the configuration changes the stubs are rebuilt, and the
 * test that loads an AST afterwards would fail on the platform's own `LOG.error` if a stale stub tree were
 * ever bound to a fresh tree. `§` stands for `$` in the fixtures.
 */
class PascalConditionalIndexingTest : BasePlatformTestCase() {

    private val scope: GlobalSearchScope get() = GlobalSearchScope.allScope(project)

    private fun pas(text: String) = text.trimIndent().replace('§', '$')

    private fun settings() = PascalDefinesSettings.getInstance(project)

    private fun state() = PascalToolchainSettings.getInstance(project).state

    private fun <P : PsiElement> elements(key: StubIndexKey<String, P>, name: String, cls: Class<P>): List<P> =
        StubIndex.getElements(key, name.lowercase(), project, scope, cls).toList()

    private fun <P : PsiElement> namesIn(key: StubIndexKey<String, P>, name: String, cls: Class<P>): Set<String> =
        elements(key, name, cls).mapNotNull { (it as? PascalNamedElement)?.name }.toSet()

    private fun reconfigure(block: () -> Unit) {
        block()
        settings().configurationChanged()
        IndexingTestUtil.waitUntilIndexesAreReady(project)
    }

    override fun setUp() {
        super.setUp()
        reconfigure {
            state().defines = mutableListOf()
            state().extraArguments = ""
            state().targetOs = "linux"
            state().targetCpu = "x86_64"
            state().mode = "OBJFPC"
        }
    }

    override fun tearDown() {
        try {
            reconfigure {
                state().defines = mutableListOf()
                state().targetOs = ""
                state().targetCpu = ""
                state().mode = "OBJFPC"
            }
        } finally {
            super.tearDown()
        }
    }

    private fun addWindowsUnit() = myFixture.addFileToProject(
        "w.pas",
        pas(
            """
            unit W;
            interface
            type
              TAlways = class end;
            {§IFDEF WINDOWS}
              TWin = class end;
            {§ENDIF}
            const
              OnLinux = 1;
            {§IFDEF WINDOWS}
              OnWindows = 2;
            {§ENDIF}
            implementation
            end.
            """,
        ),
    )

    // ---------------------------------------------------------------- the indices

    fun testADeclarationInADeadBranchHasNoStub() {
        addWindowsUnit()
        assertEquals(setOf("TAlways"), namesIn(PascalTypeIndex.KEY, "TAlways", PascalTypeDecl::class.java))
        assertEquals(emptySet<String>(), namesIn(PascalTypeIndex.KEY, "TWin", PascalTypeDecl::class.java))
        assertEquals(emptySet<String>(), namesIn(PascalConstantIndex.KEY, "OnWindows", PsiElement::class.java))
        assertEquals(setOf("OnLinux"), namesIn(PascalConstantIndex.KEY, "OnLinux", PsiElement::class.java))
    }

    /** The whole point of the tracker: a new target means new stubs, without reopening the project. */
    fun testTheIndexFollowsTheConfiguration() {
        addWindowsUnit()
        assertTrue(namesIn(PascalTypeIndex.KEY, "TWin", PascalTypeDecl::class.java).isEmpty())

        reconfigure { state().targetOs = "win64" }
        assertEquals(setOf("TWin"), namesIn(PascalTypeIndex.KEY, "TWin", PascalTypeDecl::class.java))

        reconfigure { state().targetOs = "linux" }
        assertTrue(namesIn(PascalTypeIndex.KEY, "TWin", PascalTypeDecl::class.java).isEmpty())
    }

    fun testOnlyTheLiveHalfOfAConditionalPairIsIndexed() {
        myFixture.addFileToProject(
            "p.pas",
            pas(
                """
                unit P;
                interface
                {§IFDEF A}
                procedure Go;
                {§ELSE}
                procedure Go(Times: Integer);
                {§ENDIF}
                implementation
                {§IFDEF A}
                procedure Go; begin end;
                {§ELSE}
                procedure Go(Times: Integer); begin end;
                {§ENDIF}
                end.
                """,
            ),
        )
        val public = elements(PascalRoutineIndex.KEY, "Go", PascalRoutineDecl::class.java).filter { PascalDeclarationVisibility.isInterfaceVisible(it) }
        assertEquals("one heading survives", 1, public.size)
        assertTrue(public.single().text, public.single().text.contains("Times"))

        reconfigure { state().defines = mutableListOf("A") }
        val redefined = elements(PascalRoutineIndex.KEY, "Go", PascalRoutineDecl::class.java).filter { PascalDeclarationVisibility.isInterfaceVisible(it) }
        assertEquals(1, redefined.size)
        assertFalse(redefined.single().text, redefined.single().text.contains("Times"))
    }

    fun testCrossUnitResolutionAndCompletionSkipTheDeadBranch() {
        addWindowsUnit()
        myFixture.configureByText("main.pas", "program Main;\nuses W;\nvar X: Integer;\nbegin\n  X := OnWindows;\n  X := OnLinux;\nend.")
        val file = myFixture.file
        val dead = file.findReferenceAt(file.text.indexOf("OnWindows") + 2)
        val live = file.findReferenceAt(file.text.indexOf("OnLinux") + 2)
        assertNotNull(dead)
        assertNull("a constant in a dead branch of W must not resolve", dead!!.resolve())
        assertNotNull("the live one still does", live!!.resolve())

        myFixture.configureByText("main2.pas", "program Main2;\nuses W;\nvar X: Integer;\nbegin\n  X := On<caret>\nend.")
        myFixture.completeBasic()
        val offered = myFixture.lookupElementStrings.orEmpty()
        assertTrue(offered.toString(), "OnLinux" in offered)
        assertFalse(offered.toString(), "OnWindows" in offered)
    }

    fun testADeadMemberIsAbsentFromTheStubPathAndFromThePsiPath() {
        myFixture.addFileToProject(
            "c.pas",
            pas(
                """
                unit C;
                interface
                type
                  TCounter = class
                  private
                  {§IFDEF DEBUG}
                    FTrace: Integer;
                  {§ENDIF}
                    FCount: Integer;
                  end;
                implementation
                end.
                """,
            ),
        )
        val context = myFixture.configureByText("main.pas", "program Main;\nuses C;\nbegin\nend.")
        val declaration = elements(PascalTypeIndex.KEY, "TCounter", PascalTypeDecl::class.java).single()
        val type = PascalTypeInference.namedTypeOf(declaration)

        val fromStub = PascalMembers.membersOf(type, context).mapNotNull { it.name }
        assertNotNull("the stub path was taken", (declaration as StubBasedPsiElement<*>).stub)
        assertEquals(listOf("FCount"), fromStub)
        assertTrue(namesIn(PascalMemberIndex.KEY, "FTrace", PsiElement::class.java).isEmpty())

        declaration.text // loads the AST: from here the PSI path answers
        assertNull((declaration as StubBasedPsiElement<*>).stub)
        // The type is re-derived: the one computed from the stub carries no body (classType is not stubbed).
        val fromPsi = PascalMembers.membersOf(PascalTypeInference.namedTypeOf(declaration), context).mapNotNull { it.name }
        assertEquals("the PSI path agrees with the stub path", listOf("FCount"), fromPsi)
    }

    // ---------------------------------------------------------------- the same file

    fun testResolutionInsideTheFileSkipsTheDeadBranch() {
        myFixture.configureByText(
            "p.pas",
            pas(
                """
                program P;
                {§IFDEF NEVER}
                const K = 1;
                {§ELSE}
                const K = 2;
                {§ENDIF}
                {§IFDEF NEVER}
                var Hidden: Integer;
                {§ENDIF}
                begin
                  WriteLn(K);
                  Hidden := 1;
                end.
                """,
            ),
        )
        val file = myFixture.file
        val k = file.findReferenceAt(file.text.indexOf("WriteLn(K") + 8)!!.resolve()
        assertNotNull(k)
        assertTrue("the live K is the one with value 2: ${k!!.text}", k.text.contains("2"))
        assertNull(file.findReferenceAt(file.text.indexOf("Hidden := 1") + 1)!!.resolve())
    }

    // ---------------------------------------------------------------- lenient files

    fun testAFragmentKeepsWhatItCannotDecideButNotWhatItCan() {
        myFixture.addFileToProject(
            "frag.inc",
            pas(
                """
                {§IFDEF INTERFACE}
                type
                  TFromFragment = class end;
                {§ENDIF}
                {§IFDEF WINDOWS}
                type
                  TWinFragment = class end;
                {§ENDIF}
                """,
            ),
        )
        myFixture.addFileToProject("u.pas", "unit U;\ninterface\n{\$DEFINE INTERFACE}\n{\$I frag.inc}\nimplementation\nend.")
        assertEquals(setOf("TFromFragment"), namesIn(PascalTypeIndex.KEY, "TFromFragment", PascalTypeDecl::class.java))
        assertTrue(namesIn(PascalTypeIndex.KEY, "TWinFragment", PascalTypeDecl::class.java).isEmpty())
    }

    fun testExpressionsModeAndUndecidableConditionsAreHonoured() {
        myFixture.addFileToProject(
            "e.pas",
            pas(
                """
                unit E;
                {§MODE DELPHI}
                interface
                type
                {§IF defined(A) or defined(B)}
                  TEither = class end;
                {§ENDIF}
                {§IF declared(SomethingElse)}
                  TMaybe = class end;
                {§ENDIF}
                {§IFDEF FPC_DELPHI}
                  TDelphi = class end;
                {§ENDIF}
                {§IF FPC_FULLVERSION < 30000}
                  TOld = class end;
                {§ENDIF}
                implementation
                end.
                """,
            ),
        )
        reconfigure { state().defines = mutableListOf("B") }
        assertEquals(setOf("TEither"), namesIn(PascalTypeIndex.KEY, "TEither", PascalTypeDecl::class.java))
        assertEquals(setOf("TMaybe"), namesIn(PascalTypeIndex.KEY, "TMaybe", PascalTypeDecl::class.java))
        assertEquals(setOf("TDelphi"), namesIn(PascalTypeIndex.KEY, "TDelphi", PascalTypeDecl::class.java))
        assertTrue(namesIn(PascalTypeIndex.KEY, "TOld", PascalTypeDecl::class.java).isEmpty())
    }

    // ---------------------------------------------------------------- consumers

    fun testTheHierarchyAndGotoSymbolDoNotSeeTheDeadBranch() {
        myFixture.addFileToProject(
            "h.pas",
            pas(
                """
                unit H;
                interface
                type
                  TBase = class end;
                {§IFDEF WINDOWS}
                  TWinChild = class(TBase) end;
                {§ENDIF}
                  TLinChild = class(TBase) end;
                implementation
                end.
                """,
            ),
        )
        val base = elements(PascalTypeIndex.KEY, "TBase", PascalTypeDecl::class.java).single()
        assertEquals(listOf("TLinChild"), PascalClassGraph.getInstance(project).subtypesOf(base).mapNotNull { it.name })
        assertTrue(myFixture.getGotoSymbolResults("TWinChild", false, null).mapNotNull { (it as? PsiNamedElement)?.name }.isEmpty())
        assertEquals(listOf("TLinChild"), myFixture.getGotoSymbolResults("TLinChild", false, null).mapNotNull { (it as? PsiNamedElement)?.name })
    }

    /** The include index has no project and keeps both branches; the resolver, which has one, does not follow a dead include. */
    fun testADeadIncludeIsIndexedButNotFollowed() {
        myFixture.addFileToProject("win.inc", "const FromWin = 1;")
        val unit = myFixture.addFileToProject("i.pas", "unit I;\ninterface\n{\$IFDEF WINDOWS}\n{\$I win.inc}\n{\$ENDIF}\nimplementation\nend.")
        val includers = FileBasedIndex.getInstance().getContainingFiles(PascalIncludeIndex.NAME, "win.inc", scope)
        assertEquals("the edge is recorded regardless", listOf(unit.virtualFile), includers.toList())
        assertTrue("but a dead include contributes nothing", PascalIncludes.directIncludes(unit).isEmpty())
    }

    // ---------------------------------------------------------------- consistency

    /**
     * Stubs built under one configuration must never be bound to a tree parsed under another: the platform
     * logs an error from `PsiFileImpl.loadTreeElement` when the counts differ, and a logged error fails the
     * test. So: index, reconfigure, load the AST, query again — in both the closed and the opened file.
     */
    fun testChangingTheConfigurationLeavesStubsAndTreesConsistent() {
        val virtualFile = addWindowsUnit().virtualFile
        assertTrue(namesIn(PascalTypeIndex.KEY, "TWin", PascalTypeDecl::class.java).isEmpty())

        reconfigure { state().targetOs = "win64" }
        // A reconfiguration reparses the files, so the PsiFile is fetched anew: the old one is invalid by design.
        val reparsed = com.intellij.psi.PsiManager.getInstance(project).findFile(virtualFile)!!
        PsiTreeUtil.findChildrenOfType(reparsed, PascalTypeDecl::class.java) // loads the AST of the reindexed file
        assertEquals(setOf("TWin"), namesIn(PascalTypeIndex.KEY, "TWin", PascalTypeDecl::class.java))

        myFixture.openFileInEditor(virtualFile)
        myFixture.doHighlighting()
        reconfigure { state().targetOs = "linux" }
        myFixture.doHighlighting()
        assertTrue(namesIn(PascalTypeIndex.KEY, "TWin", PascalTypeDecl::class.java).isEmpty())
        assertEquals(setOf("TAlways"), namesIn(PascalTypeIndex.KEY, "TAlways", PascalTypeDecl::class.java))
    }
}
