package com.activemind.intellij.pascal.navigation

import com.intellij.ide.structureView.StructureViewTreeElement
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * What the Structure panel shows (CLAUDE.md §10.6).
 *
 * A class's methods belong inside the class. They were appearing beside it, at the level of the
 * interface section, for two reasons that had to be fixed together: the parser was abandoning class
 * bodies it could not finish, and the builder never descended through the `memberDecl` wrapper the
 * grammar puts around every member.
 */
class PascalStructureViewTest : BasePlatformTestCase() {

    private fun treeOf(text: String): String {
        val file = myFixture.configureByText("unit001.pas", text)
        val builder = PascalStructureViewFactory().getStructureViewBuilder(file)
        assertNotNull("a structure view must be offered for a Pascal file", builder)

        val model = (builder as com.intellij.ide.structureView.TreeBasedStructureViewBuilder).createStructureViewModel(null)
        return try {
            buildString { render(model.root, 0, this) }
        } finally {
            model.dispose()
        }
    }

    private fun render(element: StructureViewTreeElement, depth: Int, into: StringBuilder) {
        into.append("  ".repeat(depth)).append(element.presentation.presentableText).append('\n')
        element.children.forEach { render(it as StructureViewTreeElement, depth + 1, into) }
    }

    fun testMethodsAppearInsideTheirClass() {
        val tree = treeOf(
            """
            unit unit001;
            interface
            type
              generic TArchivio<T> = class(TObject)
              private
                FCount: SizeInt;
                procedure Grow;
              public
                constructor Create;
                procedure Add(const AItem: T);
                property Count: SizeInt read FCount;
              end;
            implementation
            end.
            """.trimIndent()
        )

        val lines = tree.lines().filter { it.isNotBlank() }
        val classLine = lines.indexOfFirst { it.trim() == "TArchivio" }
        assertTrue("the class must be listed:\n$tree", classLine >= 0)

        val classDepth = lines[classLine].takeWhile { it == ' ' }.length
        val members = lines.drop(classLine + 1).takeWhile { it.takeWhile { c -> c == ' ' }.length > classDepth }

        assertTrue("Grow must be inside the class:\n$tree", members.any { it.contains("Grow") })
        assertTrue("Create must be inside the class:\n$tree", members.any { it.contains("Create") })
        assertTrue("Add must be inside the class:\n$tree", members.any { it.contains("Add") })
        assertTrue("the property must be inside the class:\n$tree", members.any { it.contains("Count") })
    }

    /**
     * The type is listed under its own name.
     *
     * It used to be labelled from its first child, which for `generic TArchivio<T> = …` is the word
     * `generic` — so the panel showed a node called "generic".
     */
    fun testAGenericTypeIsListedUnderItsName() {
        val tree = treeOf(
            """
            unit U;
            interface
            type
              generic TArchivio<T> = class(TObject)
                procedure Add(const AItem: T);
              end;
            implementation
            end.
            """.trimIndent()
        )

        assertTrue("the name, not the keyword:\n$tree", tree.lines().any { it.trim() == "TArchivio" })
        assertTrue("nothing may be called 'generic':\n$tree", tree.lines().none { it.trim() == "generic" })
    }

    /** A record's fields belong inside it for the same reason a class's methods do. */
    fun testRecordFieldsAppearInsideTheRecord() {
        val tree = treeOf(
            """
            unit U;
            interface
            type
              TCliente = record
                Id: Integer;
                Nome: String;
              end;
            implementation
            end.
            """.trimIndent()
        )

        val lines = tree.lines().filter { it.isNotBlank() }
        val recordLine = lines.indexOfFirst { it.trim() == "TCliente" }
        assertTrue("the record must be listed:\n$tree", recordLine >= 0)

        val depth = lines[recordLine].takeWhile { it == ' ' }.length
        val fields = lines.drop(recordLine + 1).takeWhile { it.takeWhile { c -> c == ' ' }.length > depth }
        assertTrue("Id must be inside the record:\n$tree", fields.any { it.contains("Id") })
    }
}
