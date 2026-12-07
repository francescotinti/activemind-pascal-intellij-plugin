package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.project.PascalLibraryRoots
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.nio.file.Files
import java.nio.file.Path

/**
 * What the dependency library is for: a unit that lives outside the project, in a directory
 * `pasbuild resolve` named, resolves from the project's own code (ADR-0004).
 */
class PasBuildDependencyLibraryTest : BasePlatformTestCase() {

    private lateinit var dependency: Path

    override fun setUp() {
        super.setUp()
        dependency = Files.createTempDirectory("pasbuild-dependency").toRealPath()
        Files.writeString(
            dependency.resolve("Core.Math.pas"),
            """
            unit Core.Math;
            {${'$'}mode objfpc}
            interface
            function AddTwo(A, B: Integer): Integer;
            implementation
            function AddTwo(A, B: Integer): Integer;
            begin
              Result := A + B;
            end;
            end.
            """.trimIndent(),
        )
    }

    override fun tearDown() {
        try {
            record(emptyList())
            dependency.toFile().deleteRecursively()
        } finally {
            super.tearDown()
        }
    }

    private fun record(roots: List<Path>) {
        PasBuildSettings.getInstance(project).state.contributedLibraryRoots = roots.map(Path::toString).toMutableList()
        PascalLibraryRoots.getInstance(project).refresh()
    }

    private val program = """
        program App;
        {${'$'}mode objfpc}
        uses Core.Math;
        begin
          WriteLn(Add<caret>Two(1, 2));
        end.
    """.trimIndent()

    fun testAUnitOfARecordedDependencyResolves() {
        record(listOf(dependency))
        myFixture.configureByText("App.pas", program)

        val target = myFixture.getReferenceAtCaretPositionWithAssertion().resolve()

        assertNotNull("AddTwo is declared in the dependency's Core.Math", target)
        assertEquals(dependency.resolve("Core.Math.pas").toString(), target!!.containingFile.virtualFile.path)
        assertTrue(target.text, target.text.startsWith("function AddTwo"))
    }

    /** The control: the same program, nothing recorded — the directory is just a directory on the disk. */
    fun testWithoutTheRecordItDoesNot() {
        myFixture.configureByText("App.pas", program)

        assertNull(myFixture.getReferenceAtCaretPositionWithAssertion().resolve())
    }
}
