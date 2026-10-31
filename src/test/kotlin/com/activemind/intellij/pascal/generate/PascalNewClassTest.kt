package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.codeStyle.CodeStyleManager
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Creating a class that derives from an existing one, in a unit of its own.
 *
 * The acceptance question for a generated *file* is not "does it contain the right substrings" but
 * "does it parse" — a unit with one bracket wrong contains every substring and compiles not at all.
 * So the first two tests pin the whole file and reparse it, borrowing `assertParsesCleanly` from
 * `PascalFileTemplatesTest`.
 *
 * The `{$mode objfpc}{$H+}` assertion is not decoration. The template escapes it as
 * `#[[ … ]]#` because Velocity would otherwise read it as undefined references and write
 * `{ objfpc}{+}`; that trap is recorded in `PascalFileTemplatesTest`, and this is the test that would
 * catch it reappearing through a different door.
 */
class PascalNewClassTest : BasePlatformTestCase() {

    private lateinit var parentFile: com.intellij.psi.PsiFile

    private fun parentUnit(unit: String = "UFattura", className: String = "TFattura") {
        parentFile = myFixture.addFileToProject(
            "${unit.lowercase()}.pas",
            """
            unit $unit;

            interface

              type $className = class(TObject)
              public
              end;

            implementation

            end.
            """.trimIndent(),
        )
    }

    private fun parentDecl(name: String = "TFattura"): PascalTypeDecl =
        PsiTreeUtil.findChildrenOfType(parentFile, PascalTypeDecl::class.java).first { it.name == name }

    private fun create(
        className: String,
        unitName: String = PascalNewClass.suggestUnitName(className),
        parent: String = "TFattura",
    ): PascalNewClassResult =
        PascalNewClass.create(project, parentDecl(parent), PascalNewClassRequest(className, unitName))

    private fun assertParsesCleanly(fileName: String, text: String) {
        val file = myFixture.configureByText(fileName, text)
        val errors = PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java)
            .map { "${it.errorDescription} at '${it.text.take(20)}'" }
        assertEquals("the generated file must parse: \n$text", emptyList<String>(), errors)
    }

    // ---------------------------------------------------------------- the required output

    fun testTheGeneratedUnitIsExactlyWhatTheProjectWrites() {
        parentUnit()

        val result = create("TFatturaPro")

        assertTrue("creation must succeed, got $result", result is PascalNewClassResult.Created)
        val text = (result as PascalNewClassResult.Created).declaration.containingFile.text
        assertEquals(
            """
            unit UFatturaPro;

            {${'$'}mode objfpc}{${'$'}H+}

            interface

              uses
                UFattura;

              type TFatturaPro = class(TFattura)
              public
              end;

            implementation

            end.
            """.trimIndent() + "\n",
            text,
        )
    }

    fun testTheGeneratedUnitParses() {
        parentUnit()

        val created = create("TFatturaPro") as PascalNewClassResult.Created

        assertParsesCleanly("check.pas", created.declaration.containingFile.text)
    }

    /** The template's Velocity escape, verified through the path the feature actually travels. */
    fun testTheModeDirectiveIsRenderedAndNotEatenByVelocity() {
        parentUnit()

        val text = (create("TFatturaPro") as PascalNewClassResult.Created).declaration.containingFile.text

        assertTrue("the directive must survive, got:\n$text", text.contains("{\$mode objfpc}{\$H+}"))
        assertFalse("this is what an unescaped template produces", text.contains("{ objfpc}{+}"))
    }

    fun testTheParentUnitIsImportedExactlyOnce() {
        parentUnit()

        val text = (create("TFatturaPro") as PascalNewClassResult.Created).declaration.containingFile.text

        assertEquals("one uses clause", 1, Regex("\\buses\\b").findAll(text).count())
        assertEquals("one import of the parent", 1, Regex("\\bUFattura\\b").findAll(text).count())
    }

    /**
     * A class whose parent is in the same new unit would import itself.
     *
     * Cannot happen today — the parent always exists before the child — but the guard is cheap and a
     * unit with `uses` naming itself does not compile.
     */
    fun testAUnitDoesNotImportItself() {
        parentUnit(unit = "UFatturaPro", className = "TFattura")

        val text = (create("TFatturaPro", unitName = "UFatturaPro2") as PascalNewClassResult.Created)
            .declaration.containingFile.text

        assertFalse("no self-import", text.contains("uses\n    UFatturaPro2"))
    }

    fun testReformattingTheGeneratedUnitChangesNothing() {
        parentUnit()
        val created = create("TFatturaPro") as PascalNewClassResult.Created
        val file = created.declaration.containingFile
        val generated = file.text

        WriteCommandAction.runWriteCommandAction(project) {
            CodeStyleManager.getInstance(project).reformat(file)
        }

        assertEquals("Reformat Code is a no-op on a generated unit", generated, file.text)
    }

    // ---------------------------------------------------------------- the suggested name

    fun testTheSuggestedUnitNameFollowsTheProjectsConvention() {
        assertEquals("UFatturaPro", PascalNewClass.suggestUnitName("TFatturaPro"))
        assertEquals("UAnagrafica", PascalNewClass.suggestUnitName("TAnagrafica"))
    }

    /** A name without the `T` keeps all of itself: `Cliente` must not become `Uliente`. */
    fun testAClassNameWithoutTheTPrefixIsNotTruncated() {
        assertEquals("UCliente", PascalNewClass.suggestUnitName("Cliente"))
    }

    fun testASuggestedNameThatCollidesWithAReservedWordIsMadeLegal() {
        // `identifierFor` appends an underscore rather than producing `unit Type;`.
        assertEquals("UType", PascalNewClass.suggestUnitName("TType"))
    }

    // ---------------------------------------------------------------- what is refused

    /**
     * An existing file is never overwritten, and nothing partial is left behind.
     *
     * A unit created and then left without its class would compile and mean nothing, which is worse
     * than a refusal the user can read.
     */
    fun testAnExistingFileIsRefusedAndNotTouched() {
        // Deliberately lower-case while the request is `UFatturaPro`: Free Pascal resolves units
        // case-insensitively, so these are the same unit and the collision is real.
        parentUnit()
        val existing = myFixture.addFileToProject("ufatturapro.pas", "unit UFatturaPro;\ninterface\nimplementation\nend.\n")
        val before = existing.text

        val result = create("TFatturaPro", unitName = "UFatturaPro")

        assertTrue("must refuse, got $result", result is PascalNewClassResult.Refused)
        assertTrue(
            "the reason names the file that is in the way, got ${(result as PascalNewClassResult.Refused).reason}",
            result.reason.contains("ufatturapro.pas"),
        )
        assertEquals("the existing file must be untouched", before, existing.text)
    }

    fun testAnInvalidClassNameIsRefused() {
        parentUnit()

        listOf("2Cose", "con spazio", "").forEach { name ->
            assertTrue("''$name'' must be refused", create(name, unitName = "UNuova") is PascalNewClassResult.Refused)
        }
    }

    fun testAnInvalidUnitNameIsRefused() {
        parentUnit()

        val result = create("TNuova", unitName = "non valido")

        assertTrue(result is PascalNewClassResult.Refused)
    }

    fun testARefusalCreatesNoFile() {
        parentUnit()

        create("2Cose", unitName = "U2Cose")

        val directory = parentDecl().containingFile.containingDirectory!!
        assertNull("nothing may be created by a refusal", directory.findFile("U2Cose.pas"))
    }

    // ---------------------------------------------------------------- the result is usable

    /** The returned declaration is what the diagram adds as a node, so it has to be the real one. */
    fun testTheResultIsTheDeclarationInTheNewFile() {
        parentUnit()

        val created = create("TFatturaPro") as PascalNewClassResult.Created

        assertEquals("TFatturaPro", created.declaration.name)
        assertEquals("UFatturaPro.pas", created.declaration.containingFile.name)
    }
}
