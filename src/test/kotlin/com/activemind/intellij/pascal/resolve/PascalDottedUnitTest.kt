package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.psi.PascalUnitHeader
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Namespaced (dotted) unit names, e.g. `unit Models.Person;` in `models.person.pas`.
 *
 * Two independent defects met here: unit lookup reduced the requested name to its last segment before
 * comparing it with a file name, and `getName()` on a unit header reported only that last segment.
 * A unit is the one declaration whose name is the WHOLE dotted string.
 */
class PascalDottedUnitTest : BasePlatformTestCase() {

    private fun addDottedUnit() {
        myFixture.addFileToProject(
            "models.person.pas",
            """
            unit Models.Person;
            interface
            type
              TPerson = class
              public
                Name: AnsiString;
              end;
            implementation
            end.
            """.trimIndent()
        )
    }

    fun testDottedUnitResolvesFromUsesClause() {
        addDottedUnit()
        val resolved = PascalUnitResolver.findUnit(
            project,
            "Models.Person",
            GlobalSearchScope.allScope(project),
        )
        assertNotNull("a namespaced unit must resolve", resolved)
        assertEquals("models.person.pas", resolved?.name)
    }

    fun testDottedUnitReferenceResolvesFromTheEditor() {
        addDottedUnit()
        myFixture.configureByText(
            "main.pas",
            """
            program Main;
            uses
              Models.Per<caret>son;
            begin
            end.
            """.trimIndent()
        )
        val target = myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve()
        assertNotNull("Ctrl+Click on a dotted unit name must reach the file", target)
        assertEquals("models.person.pas", target?.containingFile?.name)
    }

    /** A type from a namespaced unit must be usable once the unit is imported. */
    fun testSymbolFromDottedUnitIsVisible() {
        addDottedUnit()
        myFixture.configureByText(
            "main.pas",
            """
            program Main;
            uses
              Models.Person;
            var
              Someone: TPerson;
            begin
              Someone.<caret>
            end.
            """.trimIndent()
        )
        myFixture.completeBasic()
        val items = myFixture.lookupElementStrings.orEmpty()
        assertTrue("members of a type from a namespaced unit, got $items", items.contains("Name"))
    }

    /**
     * `unit Models.Person;` declares the unit "Models.Person".
     *
     * Everywhere else the last segment of a qualified name is the declared name and the earlier
     * segments name an owner — `TPerson.Describe` declares `Describe`. A unit header is the exception,
     * and treating it like the rest is what made the lookup above fail.
     */
    fun testUnitHeaderNameIsTheWholeDottedName() {
        val file = myFixture.configureByText(
            "models.person.pas",
            """
            unit Models.Person;
            interface
            implementation
            end.
            """.trimIndent()
        )
        val header = PsiTreeUtil.findChildOfType(file, PascalUnitHeader::class.java)
        assertNotNull(header)
        assertEquals("Models.Person", header?.name)
    }

    /** A plain unit is unaffected. */
    fun testPlainUnitStillResolves() {
        myFixture.addFileToProject(
            "mathutils.pas",
            """
            unit MathUtils;
            interface
            implementation
            end.
            """.trimIndent()
        )
        val resolved = PascalUnitResolver.findUnit(
            project,
            "mathutils",
            GlobalSearchScope.allScope(project),
        )
        assertEquals("mathutils.pas", resolved?.name)
    }
}
