package com.activemind.intellij.pascal.navigation

import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalConstDecl
import com.activemind.intellij.pascal.psi.PascalConstSection
import com.activemind.intellij.pascal.psi.PascalDeclaration
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalImplementationSection
import com.activemind.intellij.pascal.psi.PascalInterfaceSection
import com.activemind.intellij.pascal.psi.PascalMemberDecl
import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalRecordType
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalTypeRef
import com.activemind.intellij.pascal.psi.PascalTypeSection
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.activemind.intellij.pascal.psi.PascalVarSection
import com.intellij.ide.structureView.StructureViewBuilder
import com.intellij.ide.structureView.StructureViewModel
import com.intellij.ide.structureView.StructureViewTreeElement
import com.intellij.ide.structureView.TextEditorBasedStructureViewModel
import com.intellij.ide.structureView.TreeBasedStructureViewBuilder
import com.intellij.ide.util.treeView.smartTree.Sorter
import com.intellij.lang.PsiStructureViewFactory
import com.intellij.navigation.ItemPresentation
import com.intellij.openapi.editor.Editor
import com.intellij.psi.NavigatablePsiElement
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import javax.swing.Icon

class PascalStructureViewFactory : PsiStructureViewFactory {

    override fun getStructureViewBuilder(psiFile: PsiFile): StructureViewBuilder =
        object : TreeBasedStructureViewBuilder() {
            override fun createStructureViewModel(editor: Editor?): StructureViewModel =
                PascalStructureViewModel(psiFile)
        }
}

private class PascalStructureViewModel(psiFile: PsiFile) :
    TextEditorBasedStructureViewModel(psiFile) {

    override fun getRoot(): StructureViewTreeElement = PascalStructureElement(psiFile)

    /** Source order plus alphabetical; visibility sorting waits for semantics (CLAUDE.md §10.6). */
    override fun getSorters(): Array<Sorter> = arrayOf(Sorter.ALPHA_SORTER)

    override fun getSuitableClasses(): Array<Class<*>> = arrayOf(
        PascalRoutineDecl::class.java,
        PascalTypeDecl::class.java,
        PascalConstDecl::class.java,
        PascalVarDecl::class.java,
        PascalFieldDecl::class.java,
        PascalPropertyDecl::class.java,
    )
}

/**
 * One node of the structure tree.
 *
 * Section wrappers (`const`, `type`, `var`) are transparent: their declarations are lifted into
 * the parent, so the tree mirrors what a reader sees rather than the grammar's nesting.
 */
private class PascalStructureElement(private val element: PsiElement) : StructureViewTreeElement {

    override fun getValue(): Any = element

    override fun navigate(requestFocus: Boolean) {
        (element as? NavigatablePsiElement)?.navigate(requestFocus)
    }

    override fun canNavigate(): Boolean = (element as? NavigatablePsiElement)?.canNavigate() ?: false

    override fun canNavigateToSource(): Boolean =
        (element as? NavigatablePsiElement)?.canNavigateToSource() ?: false

    override fun getPresentation(): ItemPresentation = object : ItemPresentation {
        override fun getPresentableText(): String = describe(element)
        override fun getLocationString(): String? = null
        override fun getIcon(unused: Boolean): Icon? = null
    }

    override fun getChildren(): Array<StructureViewTreeElement> {
        val children = mutableListOf<StructureViewTreeElement>()
        collectInto(element, children)
        return children.toTypedArray()
    }

    private fun collectInto(parent: PsiElement, target: MutableList<StructureViewTreeElement>) {
        parent.children.forEach { child ->
            when {
                child.isTransparentSection() -> collectInto(child, target)
                child.isStructural() -> target += PascalStructureElement(child)
            }
        }
    }

    private fun describe(element: PsiElement): String = when (element) {
        is PascalFile -> element.name
        is PascalRoutineDecl -> element.routineHeading?.text?.collapseSpaces() ?: "routine"
        // The NAME, not the first child: for `generic TArchivio<T> = class`, the first child is the
        // word `generic`, which is how the tree came to show a node called "generic".
        is PascalTypeDecl -> element.name ?: element.firstChild?.text ?: "type"
        is PascalConstDecl -> element.firstChild?.text ?: "const"
        is PascalVarDecl -> element.firstChild?.text?.collapseSpaces() ?: "var"
        is PascalFieldDecl -> element.firstChild?.text?.collapseSpaces() ?: "field"
        is PascalPropertyDecl -> element.text.collapseSpaces().take(60)
        is PascalInterfaceSection -> "interface"
        is PascalImplementationSection -> "implementation"
        else -> element.text.lineSequence().first().take(40)
    }

    private fun String.collapseSpaces(): String = replace(Regex("\\s+"), " ").trim()

    /**
     * Nodes that exist only because of the grammar and carry no meaning for a reader.
     *
     * `declaration` is one of them: the BNF wraps every section in it, so without descending
     * through it the tree would stop at `interface`/`implementation` and show nothing inside.
     */
    private fun PsiElement.isTransparentSection(): Boolean =
        this is PascalDeclaration || this is PascalConstSection ||
            this is PascalTypeSection || this is PascalVarSection ||
            // A member is wrapped in a `memberDecl`, so without descending through it a class shows
            // nothing at all inside. The class and record bodies are transparent too: the reader wants
            // `TArchivio` to open onto its methods, not onto a node called "class" that opens onto them.
            this is PascalMemberDecl || this is PascalClassType || this is PascalRecordType ||
            // A type declaration holds its class through a `typeRef`, so without this the descent
            // stopped one node short of the body and every class looked empty.
            this is PascalTypeRef

    private fun PsiElement.isStructural(): Boolean =
        this is PascalRoutineDecl || this is PascalTypeDecl || this is PascalConstDecl ||
            this is PascalVarDecl || this is PascalFieldDecl || this is PascalPropertyDecl ||
            this is PascalInterfaceSection || this is PascalImplementationSection
}
