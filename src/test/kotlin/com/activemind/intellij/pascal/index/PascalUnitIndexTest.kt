package com.activemind.intellij.pascal.index

import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalUnitHeader
import com.activemind.intellij.pascal.resolve.PascalUnitResolver
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.stubs.StubIndex
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The unit stub index (Milestone 4).
 *
 * Stubs exist so that a cross-unit lookup answers without parsing files. That is asserted here in the
 * only way that is both meaningful and deterministic: by going through the index and reading a name
 * off a PSI element built **from a stub**, for a file that was never opened. A wall-clock threshold
 * would be flaky in CI and would not say what regressed.
 */
class PascalUnitIndexTest : BasePlatformTestCase() {

    private val scope: GlobalSearchScope get() = GlobalSearchScope.allScope(project)

    private fun filesFor(unitName: String): Set<String> =
        StubIndex.getInstance()
            .getContainingFiles(PascalUnitIndex.KEY, unitName, project, scope)
            .map { it.name }
            .toSet()

    private fun headersFor(unitName: String): List<PascalUnitHeader> =
        StubIndex.getElements(
            PascalUnitIndex.KEY,
            unitName,
            project,
            scope,
            PascalUnitHeader::class.java,
        ).toList()

    private fun addUnit(fileName: String, unitName: String) {
        myFixture.addFileToProject(
            fileName,
            """
            unit $unitName;
            interface
            implementation
            end.
            """.trimIndent()
        )
    }

    fun testUnitIsIndexedUnderItsDeclaredName() {
        addUnit("mathutils.pas", "MathUtils")
        assertEquals(setOf("mathutils.pas"), filesFor("mathutils"))
    }

    /** Keys are normalised, so the casing in `uses` is irrelevant — and only the key form is stored. */
    fun testKeysAreNormalised() {
        addUnit("mathutils.pas", "MathUtils")
        assertEquals(setOf("mathutils.pas"), filesFor("mathutils"))
        assertTrue("only the normalised key is stored", filesFor("MathUtils").isEmpty())
    }

    /**
     * A namespaced unit is indexed under its FULL name.
     *
     * This is what a file name cannot give you: `models.person.pas` is one string, and nothing in it
     * says whether the unit is `Person` in namespace `Models` or something else. The declaration is
     * authoritative, which is the reason to index it at all.
     */
    fun testDottedUnitIsIndexedUnderItsFullName() {
        addUnit("models.person.pas", "Models.Person")
        assertEquals(setOf("models.person.pas"), filesFor("models.person"))
        assertTrue("the last segment alone is not the unit's name", filesFor("person").isEmpty())
    }

    /**
     * The real round trip: build -> serialize -> deserialize -> PSI.
     *
     * The file is never opened, so the `PascalUnitHeader` handed back by `StubIndex.getElements` is
     * constructed by `createPsi` from a deserialized stub. Reading its name therefore exercises
     * `serialize`, `deserialize` and `createPsi` together, and proves the name came from the stub
     * rather than from a parse.
     */
    fun testNameIsReadBackFromTheStubWithoutOpeningTheFile() {
        addUnit("models.person.pas", "Models.Person")

        val headers = headersFor("models.person")
        assertEquals("exactly one unit declares this name", 1, headers.size)
        assertEquals("the name survived the round trip", "Models.Person", headers.single().name)
        assertEquals("models.person.pas", headers.single().containingFile.name)
    }

    fun testDottedUnitResolvesFromUsesClause() {
        addUnit("models.person.pas", "Models.Person")
        val resolved = PascalUnitResolver.findUnit(project, "Models.Person", scope)
        assertEquals("models.person.pas", (resolved as? PascalFile)?.name)
    }

    fun testUnknownUnitResolvesToNothing() {
        addUnit("mathutils.pas", "MathUtils")
        assertNull(
            "an absent unit must yield null, not an arbitrary file",
            PascalUnitResolver.findUnit(project, "NoSuchUnit", scope),
        )
        assertTrue(filesFor("nosuchunit").isEmpty())
    }

    /**
     * A unit whose file name disagrees with its declaration still resolves.
     *
     * Free Pascal requires the two to match, so this is invalid code — but an editor meets it while it
     * is being renamed, and the declaration is what the index believes. Before the index, lookup
     * compared file names and could not find it at all.
     */
    fun testUnitIsFoundByDeclarationEvenWhenTheFileNameDiffers() {
        addUnit("oddly_named.pas", "MathUtils")
        val resolved = PascalUnitResolver.findUnit(project, "MathUtils", scope)
        assertEquals("oddly_named.pas", (resolved as? PascalFile)?.name)
    }

    /** Lookup among many units returns exactly one, straight from the index. */
    fun testLookupAmongManyUnits() {
        repeat(40) { index -> addUnit("unit$index.pas", "Unit$index") }

        assertEquals(setOf("unit17.pas"), filesFor("unit17"))
        assertEquals("unit17.pas", headersFor("unit17").single().containingFile.name)
        assertEquals(
            "unit17.pas",
            (PascalUnitResolver.findUnit(project, "Unit17", scope) as? PascalFile)?.name,
        )
    }

    fun testEveryUnitNameIsAvailableForCompletion() {
        addUnit("mathutils.pas", "MathUtils")
        addUnit("models.person.pas", "Models.Person")

        val names = PascalUnitResolver.availableUnitNames(project, scope)
        assertTrue("expected mathutils among $names", names.contains("mathutils"))
        assertTrue("expected models.person among $names", names.contains("models.person"))
    }
}
