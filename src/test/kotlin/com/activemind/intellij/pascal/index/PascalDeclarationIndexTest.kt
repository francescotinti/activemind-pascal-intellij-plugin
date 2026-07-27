package com.activemind.intellij.pascal.index

import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.psi.PsiElement
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.stubs.StubIndex
import com.intellij.psi.stubs.StubIndexKey
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Top-level declaration stubs and their indices (CLAUDE.md §11.5).
 *
 * The whole point is that a cross-unit lookup answers from the index for files that were never
 * opened, so every assertion here goes through the index and reads names off PSI built from stubs.
 *
 * `interfaceVisible` carries the §12.2 rule into the stub: a declaration in an `implementation`
 * section is private to its unit and must never be offered to an importer.
 */
class PascalDeclarationIndexTest : BasePlatformTestCase() {

    private val scope: GlobalSearchScope get() = GlobalSearchScope.allScope(project)

    private fun <P : PsiElement> namesIn(key: StubIndexKey<String, P>, name: String, cls: Class<P>) =
        StubIndex.getElements(key, name, project, scope, cls)
            .mapNotNull { (it as? PascalNamedElement)?.name }
            .toSet()

    // NB: the unit is called `Toolbox`, not `Library` — `library` is a reserved word, and a fixture
    // using it does not parse at all, which looks exactly like a broken index.
    private fun addUnit() {
        myFixture.addFileToProject(
            "toolbox.pas",
            """
            unit Toolbox;
            interface
            const
              PublicConstant = 1;
            type
              TPublicType = class
              end;
            function PublicRoutine: Integer;
            var
              PublicVariable: Integer;
            implementation
            const
              PrivateConstant = 2;
            type
              TPrivateType = class
              end;
            function PrivateRoutine: Integer;
            begin
              Result := 0;
            end;
            end.
            """.trimIndent()
        )
    }

    fun testInterfaceTypesAreIndexed() {
        addUnit()
        assertEquals(
            setOf("TPublicType"),
            namesIn(PascalTypeIndex.KEY, "tpublictype", PascalTypeDecl::class.java),
        )
    }

    fun testInterfaceRoutinesAreIndexed() {
        addUnit()
        assertEquals(
            setOf("PublicRoutine"),
            namesIn(PascalRoutineIndex.KEY, "publicroutine", PascalRoutineDecl::class.java),
        )
    }

    fun testInterfaceConstantsAndVariablesAreIndexed() {
        addUnit()
        assertEquals(
            setOf("PublicConstant"),
            namesIn(PascalConstantIndex.KEY, "publicconstant", PsiElement::class.java),
        )
    }

    /**
     * The §12.2 rule, enforced at index level.
     *
     * An implementation-section declaration is still indexed — it is a real declaration and Go to
     * Symbol should find it — but it is marked as not interface-visible, and importers filter on that.
     */
    fun testImplementationDeclarationsAreNotInterfaceVisible() {
        addUnit()

        val privateTypes = StubIndex.getElements(
            PascalTypeIndex.KEY, "tprivatetype", project, scope, PascalTypeDecl::class.java,
        )
        assertEquals("the declaration itself is indexed", 1, privateTypes.size)
        assertFalse(
            "a declaration inside `implementation` must not be interface-visible",
            PascalDeclarationVisibility.isInterfaceVisible(privateTypes.single()),
        )

        val publicTypes = StubIndex.getElements(
            PascalTypeIndex.KEY, "tpublictype", project, scope, PascalTypeDecl::class.java,
        )
        assertTrue(
            "a declaration inside `interface` must be interface-visible",
            PascalDeclarationVisibility.isInterfaceVisible(publicTypes.single()),
        )
    }

    /** Keys are normalised, so only the normalised form is present. */
    fun testKeysAreNormalised() {
        addUnit()
        assertTrue(
            "only the normalised key is stored",
            namesIn(PascalTypeIndex.KEY, "TPublicType", PascalTypeDecl::class.java).isEmpty(),
        )
    }

    /** A declaration list introduces several names, and each must be its own key. */
    fun testEveryNameOfAMultiNameDeclarationIsIndexed() {
        myFixture.addFileToProject(
            "vars.pas",
            """
            unit Vars;
            interface
            var
              Alpha, Beta, Gamma: Integer;
            implementation
            end.
            """.trimIndent()
        )
        listOf("alpha", "beta", "gamma").forEach { key ->
            assertTrue(
                "$key must be indexed in its own right",
                StubIndex.getElements(
                    PascalConstantIndex.KEY, key, project, scope, PsiElement::class.java,
                ).any { it is com.activemind.intellij.pascal.psi.PascalVarDecl },
            )
        }
    }

    fun testUnknownNameYieldsNothing() {
        addUnit()
        assertTrue(namesIn(PascalTypeIndex.KEY, "tnosuchtype", PascalTypeDecl::class.java).isEmpty())
    }

    /**
     * The point of the whole exercise: a cross-unit reference resolves to an element built FROM A STUB.
     *
     * `StubBasedPsiElement.getStub()` is non-null only while the file's AST has not been loaded, so a
     * non-null stub here is public, deterministic proof that resolution did not parse the used unit.
     * If someone reintroduces a PSI walk on this path the stub becomes null and this fails — which is
     * what a performance test should do: name the regression rather than notice a slowdown.
     */
    fun testCrossUnitResolutionYieldsAStubBackedElement() {
        addUnit()
        myFixture.configureByText(
            "main.pas",
            """
            program Main;
            uses
              Toolbox;
            var
              Item: TPublic<caret>Type;
            begin
            end.
            """.trimIndent()
        )

        val target = myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve()
        assertNotNull("the type must resolve across the unit boundary", target)
        assertEquals("TPublicType", (target as? PascalNamedElement)?.name)
        assertEquals("toolbox.pas", target?.containingFile?.name)

        val stub = (target as? com.intellij.psi.StubBasedPsiElement<*>)?.stub
        assertNotNull("resolution must come from the stub, not from parsing the used unit", stub)
    }

    /** A declaration private to the implementation section must not resolve from an importer. */
    fun testImplementationDeclarationDoesNotResolveFromAnImporter() {
        addUnit()
        myFixture.configureByText(
            "main.pas",
            """
            program Main;
            uses
              Toolbox;
            var
              Item: TPrivate<caret>Type;
            begin
            end.
            """.trimIndent()
        )
        assertNull(
            "an implementation-section type is private to its unit (§12.2)",
            myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve(),
        )
    }

    /**
     * Resolving a name must not parse unrelated files.
     *
     * It used to. `PascalScopes.visibleDeclarations` climbed from the file to its `PsiDirectory`, whose
     * children are the sibling FILES, and asked each one for its element type — which loads its AST. So
     * one unresolved name parsed every Pascal file in the directory, on every highlighting pass.
     *
     * The canary is a file that has nothing to do with the resolution: if it is still stub-backed
     * afterwards, nothing walked over it.
     */
    fun testResolvingDoesNotParseUnrelatedFilesInTheSameDirectory() {
        addUnit()
        myFixture.addFileToProject(
            "bystander.pas",
            """
            unit Bystander;
            interface
            type
              TBystanderType = class
              end;
            implementation
            end.
            """.trimIndent()
        )
        myFixture.configureByText(
            "main.pas",
            """
            program Main;
            uses
              Toolbox;
            var
              Item: TPublic<caret>Type;
            begin
            end.
            """.trimIndent()
        )

        assertNotNull(myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve())

        val bystander = StubIndex.getElements(
            PascalTypeIndex.KEY, "tbystandertype", project, scope, PascalTypeDecl::class.java,
        ).single()
        assertNotNull(
            "an unrelated unit must not have been parsed by the lookup",
            (bystander as? com.intellij.psi.StubBasedPsiElement<*>)?.stub,
        )
    }
}
