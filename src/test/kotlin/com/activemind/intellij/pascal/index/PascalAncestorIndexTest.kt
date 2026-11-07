package com.activemind.intellij.pascal.index

import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.stubs.StubIndex
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * "Which types derive from this one?", answered by an index instead of a scan.
 *
 * Until this index existed the relation was written to disk and unaskable: a type's stub has carried
 * `ancestorNames` all along, but `PascalTypeDeclStubFactory.extraKeys` emitted only the helper target,
 * so the only way to find subclasses was to enumerate every type and read each one's ancestors —
 * exactly the project-wide scan CLAUDE.md §0.1 forbids. `docs/ROADMAP.md` records the same gap from the
 * other side: "there is no interface→implementors index, so that navigation only works in one
 * direction".
 *
 * Every assertion here goes through the index, on files that were never opened, so what is being tested
 * is the stub pathway and not a PSI walk that happens to agree with it.
 */
class PascalAncestorIndexTest : BasePlatformTestCase() {

    private fun subtypesOf(ancestorKey: String): Set<String> =
        StubIndex.getElements(
            PascalAncestorIndex.KEY,
            ancestorKey,
            project,
            GlobalSearchScope.allScope(project),
            PascalTypeDecl::class.java,
        ).mapNotNull { it.name }.toSet()

    private fun addUnit(name: String, body: String) {
        myFixture.addFileToProject(
            "${name.lowercase()}.pas",
            """
            unit $name;
            interface
            type
            ${body.trimIndent().prependIndent("  ")}
            implementation
            end.
            """.trimIndent(),
        )
    }

    fun testASubclassIsFoundUnderItsParentsName() {
        addUnit(
            "Model",
            """
            TBase = class
            end;
            TDerived = class(TBase)
            end;
            """,
        )

        assertEquals(setOf("TDerived"), subtypesOf("tbase"))
    }

    /** The point of an index: the subclass is in another unit, and neither file is open. */
    fun testASubclassInAnotherUnitIsFound() {
        addUnit("Base", "TBase = class\nend;")
        addUnit("Derived", "TDerived = class(TBase)\nend;")

        assertEquals(setOf("TDerived"), subtypesOf("tbase"))
    }

    fun testSeveralSubclassesShareTheKey() {
        addUnit("Base", "TBase = class\nend;")
        addUnit("First", "TFirst = class(TBase)\nend;")
        addUnit("Second", "TSecond = class(TBase)\nend;")

        assertEquals(setOf("TFirst", "TSecond"), subtypesOf("tbase"))
    }

    fun testTheKeyIsCaseInsensitive() {
        addUnit("Model", "TBase = class\nend;\nTDerived = class(tBASE)\nend;")

        assertEquals("the heritage casing must not decide the key", setOf("TDerived"), subtypesOf("tbase"))
    }

    /**
     * Implementors are reachable from the interface, which is the direction that did not exist.
     *
     * A class lists its base class and its interfaces in one flat `classHeritage`, so both land here;
     * telling them apart is `PascalHeritageResolver`'s job, not the index's.
     */
    fun testAnInterfaceFindsItsImplementors() {
        addUnit(
            "Model",
            """
            IStore = interface
            end;
            TBase = class
            end;
            TFattura = class(TBase, IStore)
            end;
            """,
        )

        assertEquals(setOf("TFattura"), subtypesOf("istore"))
        assertEquals(setOf("TFattura"), subtypesOf("tbase"))
    }

    fun testAnInterfaceExtendingAnotherInterfaceIsIndexed() {
        addUnit("Model", "IBase = interface\nend;\nIExtended = interface(IBase)\nend;")

        assertEquals(setOf("IExtended"), subtypesOf("ibase"))
    }

    fun testTheUnitQualifierIsNotPartOfTheKey() {
        addUnit("Base", "TBase = class\nend;")
        addUnit("Derived", "TDerived = class(Base.TBase)\nend;")

        assertEquals(setOf("TDerived"), subtypesOf("tbase"))
        assertEquals("the qualified form must not become a key of its own", emptySet<String>(), subtypesOf("base.tbase"))
    }

    /** `TList<SysUtils.TFoo>` is the case that fixes the order of the two reductions. */
    fun testAGenericAncestorIsIndexedUnderTheGenericNotItsArgument() {
        addUnit("Base", "generic TList<T> = class\nend;\nTFoo = class\nend;")
        addUnit("Derived", "TNumbers = class(specialize TList<TFoo>)\nend;")

        assertEquals(setOf("TNumbers"), subtypesOf("tlist"))
        assertEquals("the type argument is not an ancestor", emptySet<String>(), subtypesOf("tfoo"))
    }

    fun testARootClassContributesNoKey() {
        addUnit("Model", "TBase = class\nend;")

        assertEquals(emptySet<String>(), subtypesOf("tbase"))
    }

    /**
     * An unresolvable ancestor is still indexed.
     *
     * Keying on the written name means the index never needs to resolve anything — resolution during
     * stub building is what §11.5 forbids — and a class whose parent lives in a unit that is not in the
     * project is still a fact about this class.
     */
    fun testAnAncestorThatResolvesToNothingIsStillAKey() {
        addUnit("Derived", "TDerived = class(TNotAnywhere)\nend;")

        assertEquals(setOf("TDerived"), subtypesOf("tnotanywhere"))
    }

    /** A helper keeps contributing to its own index; the two live side by side. */
    fun testAHelperStillReachesTheHelperIndex() {
        addUnit("Model", "TBase = class\nend;\nTBaseHelper = class helper for TBase\nend;")

        val helpers = StubIndex.getElements(
            PascalHelperIndex.KEY,
            "tbase",
            project,
            GlobalSearchScope.allScope(project),
            PascalTypeDecl::class.java,
        ).mapNotNull { it.name }.toSet()

        assertEquals("adding one index must not displace the other", setOf("TBaseHelper"), helpers)
    }

    /** An alias is not a subtype: `TAlias = TBase;` has no heritage clause at all. */
    fun testAnAliasIsNotASubtype() {
        addUnit("Model", "TBase = class\nend;\nTAlias = TBase;")

        assertEquals(emptySet<String>(), subtypesOf("tbase"))
    }
}
