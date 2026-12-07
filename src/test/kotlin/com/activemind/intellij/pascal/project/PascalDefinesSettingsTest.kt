package com.activemind.intellij.pascal.project

import com.activemind.intellij.pascal.directives.PascalDefineState
import com.activemind.intellij.pascal.directives.PascalInactiveRanges
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.nio.file.Files
import java.nio.file.Path

/**
 * The project's conditional configuration (CLAUDE.md §20.4): where it comes from, which reading a file
 * gets, and how a change is announced.
 *
 * `§` stands for `$` in the fixtures.
 */
class PascalDefinesSettingsTest : BasePlatformTestCase() {

    private fun pas(text: String) = text.trimIndent().replace('§', '$')

    private fun settings() = PascalDefinesSettings.getInstance(project)

    private fun state() = PascalToolchainSettings.getInstance(project).state

    private fun unit(text: String = "") = "unit U;\ninterface\n$text\nimplementation\nend."

    override fun setUp() {
        super.setUp()
        // The light project is shared across tests and classes, so the state is pinned here — the target,
        // so the suite does not depend on the machine — and cleared in tearDown.
        resetState()
        state().targetOs = "linux"
        state().targetCpu = "x86_64"
        settings().configurationChanged()
    }

    override fun tearDown() {
        try {
            resetState()
        } finally {
            super.tearDown()
        }
    }

    private fun resetState() {
        val toolchain = PascalToolchainSettings.getInstance(project)
        toolchain.state.defines = mutableListOf()
        toolchain.state.extraArguments = ""
        toolchain.state.targetOs = ""
        toolchain.state.targetCpu = ""
        toolchain.state.mode = "OBJFPC"
        toolchain.compilerKind = com.activemind.intellij.pascal.toolchain.PascalCompilerKind.FPC
        toolchain.fpcSourceDirectory = ""
        PascalLibraryRoots.getInstance(project).refresh()
        settings().configurationChanged()
    }

    fun testTheDefinesListAndTheDFlagsAreBothActive() {
        state().defines = mutableListOf("DEBUG", " ", "USE_X ")
        state().extraArguments = "-O2 -dFROM_FLAG -dWITH_VALUE:=1 -d"
        assertEquals(setOf("DEBUG", "USE_X", "FROM_FLAG", "WITH_VALUE"), settings().activeDefines())
    }

    /**
     * The same project under Blaise (ADR-0004): its own symbol instead of `FPC`, its own spelling of a
     * define, and no unit imported behind the file's back.
     */
    fun testABlaiseProjectIsReadWithBlaisesSymbols() {
        state().extraArguments = "--static --define FROM_BLAISE -dJOINED"
        PascalToolchainSettings.getInstance(project).compilerKind = com.activemind.intellij.pascal.toolchain.PascalCompilerKind.BLAISE
        settings().configurationChanged()

        assertEquals(setOf("FROM_BLAISE", "JOINED"), settings().activeDefines())
        val configuration = settings().configurationFor(null, unit())
        assertEquals(PascalDefineState.DEFINED, configuration.stateOf("BLAISE"))
        assertEquals(PascalDefineState.DEFINED, configuration.stateOf("FROM_BLAISE"))
        assertEquals(PascalDefineState.DEFINED, configuration.stateOf("LINUX"))
        assertEquals(PascalDefineState.UNDEFINED, configuration.stateOf("FPC"))

        val file = myFixture.configureByText("App.pas", pas("program App;\nbegin\n{§IFDEF FPC}Dead;{§ENDIF}\n{§IFDEF BLAISE}Alive;{§ENDIF}\nend."))
        assertFalse("the FPC branch is dead text, not code", file.text.let { _ -> com.intellij.psi.util.PsiTreeUtil.collectElements(file) { it.text == "Dead" }.isNotEmpty() })
        assertTrue(com.intellij.psi.util.PsiTreeUtil.collectElements(file) { it.text == "Alive" }.isNotEmpty())
        assertEquals(
            emptyList<String>(),
            com.activemind.intellij.pascal.resolve.PascalImplicitUnits.namesFor(file as com.activemind.intellij.pascal.psi.PascalFile),
        )
    }

    fun testAProjectUnitIsReadStrictly() {
        val configuration = settings().configurationFor(null, unit())
        assertTrue(configuration.strict)
        assertEquals(PascalDefineState.UNDEFINED, configuration.stateOf("MYSTERY"))
        assertEquals(PascalDefineState.DEFINED, configuration.stateOf("LINUX"))
        assertEquals(PascalDefineState.UNDEFINED, configuration.stateOf("WINDOWS"))
    }

    fun testCommentsAndDirectivesBeforeTheHeaderDoNotMakeAFragment() {
        assertTrue(settings().configurationFor(null, pas("{§mode objfpc}{§H+}\n// a comment\nprogram P; begin end.")).strict)
        assertTrue(settings().configurationFor(null, "library L; begin end.").strict)
    }

    fun testAFragmentIsReadLeniently() {
        val configuration = settings().configurationFor(null, "procedure X;\nbegin\nend;")
        assertFalse(configuration.strict)
        assertEquals(PascalDefineState.UNKNOWN, configuration.stateOf("MYSTERY"))
        assertEquals("a family member stays decidable", PascalDefineState.UNDEFINED, configuration.stateOf("WINDOWS"))
    }

    fun testTheTargetComesFromTheState() {
        state().targetOs = "win64"
        settings().configurationChanged()
        val configuration = settings().configurationFor(null, unit())
        assertEquals(PascalDefineState.DEFINED, configuration.stateOf("WINDOWS"))
        assertEquals(PascalDefineState.UNDEFINED, configuration.stateOf("LINUX"))
    }

    fun testTheModeComesFromTheState() {
        assertEquals(PascalDefineState.DEFINED, settings().configurationFor(null, unit()).stateOf("FPC_OBJFPC"))
        state().mode = "DELPHI"
        settings().configurationChanged()
        assertEquals(PascalDefineState.DEFINED, settings().configurationFor(null, unit()).stateOf("FPC_DELPHI"))
        assertEquals(PascalDefineState.UNDEFINED, settings().configurationFor(null, unit()).stateOf("FPC_OBJFPC"))
    }

    /** The ranges are cached on the file and on the tracker: a change nobody announces is not seen. */
    fun testConfigurationChangedInvalidatesTheCachedRanges() {
        val file = myFixture.configureByText("u.pas", pas(unit("{§IFDEF DEBUG}\nconst Dbg = 1;\n{§ENDIF}")))
        assertEquals(1, PascalInactiveRanges.of(file).size)

        state().defines = mutableListOf("DEBUG")
        assertEquals("unannounced, the cache still answers from before", 1, PascalInactiveRanges.of(file).size)

        val before = settings().tracker.modificationCount
        settings().configurationChanged()
        assertTrue(settings().tracker.modificationCount > before)
        assertEquals(0, PascalInactiveRanges.of(file).size)
    }

    fun testAFileUnderTheLibraryRootsIsALibraryFile() {
        val sources: Path = Files.createTempDirectory("fpcsrc")
        try {
            listOf("rtl/inc", "rtl/objpas", "rtl/linux", "rtl/unix", "rtl/x86_64").forEach { Files.createDirectories(sources.resolve(it)) }
            val fragment = sources.resolve("rtl/inc/sysh.inc")
            Files.writeString(fragment, "{\$ifdef SYSTEMINLINE}\nprocedure Inlined;\n{\$endif}\n")
            PascalToolchainSettings.getInstance(project).fpcSourceDirectory = sources.toString()
            PascalLibraryRoots.getInstance(project).refresh()
            val virtualFile = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(fragment) ?: error("no VFS file for $fragment")

            assertTrue(settings().isLibraryFile(virtualFile))
            assertFalse("a unit header does not make a library file strict", settings().configurationFor(virtualFile, "unit System; interface implementation end.").strict)
            assertFalse(settings().isLibraryFile(myFixture.configureByText("u.pas", unit()).virtualFile))

            // What an indexer hands the stub builder: a copy on a LightVirtualFile whose original is the real file.
            val indexerCopy = com.intellij.psi.PsiFileFactory.getInstance(project).createFileFromText(
                "sysh.inc", com.activemind.intellij.pascal.lang.PascalLanguage, "unit System; interface implementation end.", false, false, false, virtualFile,
            )
            assertFalse("the indexer's copy is still a library file", settings().configurationFor(indexerCopy).strict)
        } finally {
            sources.toFile().deleteRecursively()
        }
    }
}
