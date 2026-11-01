package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.openapi.actionSystem.PlatformCoreDataKeys
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.TestActionEvent
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The Structure View and `Alt+Insert` entries, and when the "Generate" menu appears at all.
 *
 * The dialogs are not driven — a modal dialog cannot be shown in a light test — so what is checked is
 * the decision before one: whether each action offers itself, and on what. That decision is the part
 * that was wrong until the group's visibility was widened: testing for a selected *field* alone hid
 * "New Field" exactly on the class that had none yet.
 */
class PascalNewMemberActionsTest : BasePlatformTestCase() {

    private fun inEditor(text: String) {
        myFixture.configureByText("u.pas", text)
    }

    private fun editorContext(): DataContext = DataContext { key ->
        when (key) {
            CommonDataKeys.PSI_FILE.name -> myFixture.file
            CommonDataKeys.EDITOR.name -> myFixture.editor
            CommonDataKeys.PROJECT.name -> project
            else -> null
        }
    }

    /**
     * What the Structure View supplies: an element array and no file.
     *
     * `PsiElement`, not `Any`: `PSI_ELEMENT_ARRAY` is a `PsiElement[]` and handing it an `Object[]`
     * throws a `ClassCastException` inside the platform's own data accessor.
     */
    private fun structureViewContext(vararg selected: com.intellij.psi.PsiElement): DataContext = DataContext { key ->
        when (key) {
            PlatformCoreDataKeys.PSI_ELEMENT_ARRAY.name -> selected
            CommonDataKeys.PROJECT.name -> project
            else -> null
        }
    }

    private fun visible(action: AnAction, context: DataContext): Boolean {
        val event = TestActionEvent.createTestEvent(action, context)
        action.update(event)
        return event.presentation.isEnabledAndVisible
    }

    private fun aClassWithAField() = """
        unit U;
        interface
          type TFattura = class
          private
            FImporto: Curr<caret>ency;
          end;
        implementation
        end.
    """.trimIndent()

    // ---------------------------------------------------------------- Alt+Insert

    fun testTheThreeEntriesAppearWithTheCaretInsideAClass() {
        inEditor(aClassWithAField())

        assertTrue("field", visible(PascalNewFieldAction(), editorContext()))
        assertTrue("property", visible(PascalNewPropertyAction(), editorContext()))
        assertTrue("derived class", visible(PascalNewDerivedClassAction(), editorContext()))
        assertTrue("override methods", visible(PascalOverrideMethodsAction(), editorContext()))
    }

    /**
     * A class with no fields at all is where "New Field" matters most.
     *
     * This is the case the group used to hide, because its visibility was decided by whether a *field*
     * was selected.
     */
    fun testTheEntriesAppearOnAClassThatHasNoFieldsYet() {
        inEditor(
            """
            unit U;
            interface
              type TVu<caret>oto = class
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertTrue("field", visible(PascalNewFieldAction(), editorContext()))
        assertTrue("the group itself", visible(PascalGenerateAccessorsGroup(), editorContext()))
    }

    fun testNothingAppearsWithTheCaretOutsideAnyClass() {
        inEditor(
            """
            program P;
            var
              Cou<caret>nt: Integer;
            begin
            end.
            """.trimIndent(),
        )

        assertFalse("field", visible(PascalNewFieldAction(), editorContext()))
        assertFalse("property", visible(PascalNewPropertyAction(), editorContext()))
        assertFalse("override methods", visible(PascalOverrideMethodsAction(), editorContext()))
        assertFalse("the group itself", visible(PascalGenerateAccessorsGroup(), editorContext()))
    }

    fun testNothingAppearsInsideARecord() {
        inEditor(
            """
            unit U;
            interface
              type TPoint = record
                X<caret>: Integer;
              end;
            implementation
            end.
            """.trimIndent(),
        )

        assertFalse("a record takes no properties", visible(PascalNewPropertyAction(), editorContext()))
    }

    // ---------------------------------------------------------------- Structure View

    /**
     * From the Structure View the selection is usually a field, and the action acts on its class.
     *
     * That is the whole reason `PascalMemberGeneration.classOf` walks upwards instead of demanding a
     * type declaration.
     */
    fun testSelectingAFieldOffersTheEntriesForItsClass() {
        inEditor(aClassWithAField())
        val field = PsiTreeUtil.findChildOfType(myFixture.file, PascalFieldDecl::class.java)!!

        assertTrue("field", visible(PascalNewFieldAction(), structureViewContext(field)))
        assertTrue("property", visible(PascalNewPropertyAction(), structureViewContext(field)))
    }

    /**
     * A selected **type declaration** offers the entries, which is what the UML diagram relies on.
     *
     * The diagram publishes its selected nodes under `PSI_ELEMENT_ARRAY` — the same key the Structure
     * View uses — and a node's element is a `typeDecl`, not a field. So this is the diagram's path
     * through code that can be tested: `PascalDiagramExtras.uiDataSnapshot` is four lines of adapter on
     * top of it, and is not testable without extending `DataSink`, which is `@NonExtendable`.
     */
    fun testSelectingTheClassItselfOffersTheEntries() {
        inEditor(aClassWithAField())
        val declaration = PsiTreeUtil.findChildOfType(
            myFixture.file,
            com.activemind.intellij.pascal.psi.PascalTypeDecl::class.java,
        )!!

        assertTrue("field", visible(PascalNewFieldAction(), structureViewContext(declaration)))
        assertTrue("property", visible(PascalNewPropertyAction(), structureViewContext(declaration)))
        assertTrue("derived class", visible(PascalNewDerivedClassAction(), structureViewContext(declaration)))
        assertTrue("override methods", visible(PascalOverrideMethodsAction(), structureViewContext(declaration)))
        assertTrue("the group", visible(PascalGenerateAccessorsGroup(), structureViewContext(declaration)))
    }

    /** On a class node the accessor entries hide, because they need a field. */
    fun testSelectingTheClassItselfDoesNotOfferTheAccessorEntries() {
        inEditor(aClassWithAField())
        val declaration = PsiTreeUtil.findChildOfType(
            myFixture.file,
            com.activemind.intellij.pascal.psi.PascalTypeDecl::class.java,
        )!!

        assertFalse(visible(PascalGenerateGettersAction(), structureViewContext(declaration)))
    }

    fun testSelectingNothingUsefulOffersNothing() {
        inEditor(aClassWithAField())

        assertFalse(visible(PascalNewFieldAction(), structureViewContext()))
        assertFalse(visible(PascalNewFieldAction(), structureViewContext(myFixture.file)))
    }

    // ---------------------------------------------------------------- the group still serves accessors

    /** Widening the group must not have cost the 1.12.0 behaviour it was written for. */
    fun testTheGroupStillAppearsForTheAccessorEntries() {
        inEditor(aClassWithAField())
        val field = PsiTreeUtil.findChildOfType(myFixture.file, PascalFieldDecl::class.java)!!

        assertTrue("the group", visible(PascalGenerateAccessorsGroup(), structureViewContext(field)))
        assertTrue("getters", visible(PascalGenerateGettersAction(), structureViewContext(field)))
    }

    // ---------------------------------------------------------------- the registered actions

    /**
     * Every action of the group, **as registered**, has a menu text.
     *
     * The tests above build each action by hand, which checks the visibility decision and nothing
     * else. The platform takes the text of a registered action from `action.<id>.text` in the resource
     * bundle, and drops an action without text from every menu it belongs to. That is how 1.17.0
     * shipped Override Methods invisible in the Structure View and under `Alt+Insert` while its
     * visibility test passed: the key was missing, and only `runIde` could have shown it. The diagram's
     * entry worked because it is another action with a key of its own.
     */
    fun testEveryRegisteredActionOfTheGenerateGroupHasAMenuText() {
        val manager = ActionManager.getInstance()
        val group = manager.getAction("Pascal.GenerateAccessors") as DefaultActionGroup
        assertFalse("the group has a text", group.templatePresentation.text.isNullOrBlank())

        val ids = group.getChildActionsOrStubs().mapNotNull { manager.getId(it) }
        assertTrue("the group has the 1.17.0 entry: $ids", "Pascal.OverrideMethods" in ids)
        for (id in ids) {
            val text = manager.getAction(id).templatePresentation.text
            assertFalse("action.$id.text is missing from the bundle", text.isNullOrBlank())
        }
    }
}
