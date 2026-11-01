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
import com.activemind.intellij.pascal.psi.PascalRoutineDirective
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalTypeRef
import com.activemind.intellij.pascal.psi.PascalTypeSection
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.activemind.intellij.pascal.psi.PascalVarSection
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.ide.structureView.StructureViewBuilder
import com.intellij.ide.structureView.StructureViewModel
import com.intellij.ide.structureView.StructureViewTreeElement
import com.intellij.ide.structureView.TextEditorBasedStructureViewModel
import com.intellij.ide.structureView.TreeBasedStructureViewBuilder
import com.intellij.ide.util.treeView.smartTree.Sorter
import com.intellij.ide.util.treeView.smartTree.SortableTreeElement
import com.intellij.lang.PsiStructureViewFactory
import com.intellij.icons.AllIcons
import com.intellij.navigation.ItemPresentation
import com.intellij.openapi.editor.Editor
import com.intellij.psi.NavigatablePsiElement
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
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

    /**
     * Source order and alphabetical (CLAUDE.md §10.6).
     *
     * Alphabetical sorts within each parent, which is what makes `interface` and `implementation` sort
     * separately without any work: they are separate nodes, and no comparison ever crosses them.
     */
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
 *
 * A class or record whose source is divided into visibility sections is shown divided the same way,
 * because that division is a decision its author made and the panel is there to show the shape of the
 * code. A type with no sections gets no groups invented for it.
 */
private class PascalStructureElement(private val element: PsiElement) :
    StructureViewTreeElement, SortableTreeElement {

    override fun getValue(): Any = element

    /**
     * The name, which is what alphabetical order should be about.
     *
     * Without this the platform falls back to the label, so `procedure Add` sorted under *p* and every
     * routine in the file ended up filed under its keyword — an alphabetical order in which nothing is
     * where you would look for it.
     *
     * The two halves of a unit are the exception. `interface` and `implementation` are not two names to
     * be put in order; they are one order, fixed by the language, and sorting them alphabetically puts
     * the implementation first. Keying them on their position leaves them where the file says they go
     * while everything inside each of them still sorts.
     */
    override fun getAlphaSortKey(): String {
        if (element is PascalInterfaceSection || element is PascalImplementationSection) {
            return sourceOrderKey()
        }
        return (element as? com.intellij.psi.PsiNamedElement)?.name
            ?: PascalStructureText.describe(element)
    }

    /** Zero-padded so it compares as a number would: the sort is a string comparison. */
    private fun sourceOrderKey(): String = element.textRange.startOffset.toString().padStart(10, '0')

    override fun navigate(requestFocus: Boolean) {
        (element as? NavigatablePsiElement)?.navigate(requestFocus)
    }

    override fun canNavigate(): Boolean = (element as? NavigatablePsiElement)?.canNavigate() ?: false

    override fun canNavigateToSource(): Boolean =
        (element as? NavigatablePsiElement)?.canNavigateToSource() ?: false

    override fun getPresentation(): ItemPresentation = object : ItemPresentation {
        override fun getPresentableText(): String = PascalStructureText.describe(element)
        override fun getLocationString(): String? = null
        override fun getIcon(unused: Boolean): Icon = PascalStructureIcons.forDeclaration(element)
    }

    override fun getChildren(): Array<StructureViewTreeElement> {
        bodyOf(element)?.let { return membersOf(it) }

        val children = mutableListOf<StructureViewTreeElement>()
        collectInto(element, children)
        return children.toTypedArray()
    }

    /** The class or record a type declaration declares, if it declares one. */
    private fun bodyOf(element: PsiElement): PsiElement? {
        if (element !is PascalTypeDecl) return null
        return PsiTreeUtil.findChildOfAnyType(element, PascalClassType::class.java, PascalRecordType::class.java)
    }

    /**
     * The members of a class or record, grouped by the visibility sections its author wrote.
     *
     * Members declared before any section are left ungrouped rather than filed under a heading of our
     * invention. Their visibility is the compiler's default, which depends on the mode and on `{$M+}`,
     * and asserting `public` would sometimes be a lie about the code.
     */
    private fun membersOf(body: PsiElement): Array<StructureViewTreeElement> {
        val leading = mutableListOf<PsiElement>()
        val groups = mutableListOf<Pair<PsiElement, MutableList<PsiElement>>>()
        var pendingStrict: PsiElement? = null

        body.children.filterIsInstance<PascalMemberDecl>().forEach { member ->
            val marker = member.visibilityMarker()
            when {
                marker == null -> {
                    val target = groups.lastOrNull()?.second ?: leading
                    member.children.filter { it.isStructural() }.forEach(target::add)
                }
                // `strict private` is two markers to the parser and one section to the reader.
                marker.text.toPascalKey() == "strict" -> pendingStrict = marker
                else -> {
                    groups += (pendingStrict ?: marker) to mutableListOf()
                    pendingStrict = null
                }
            }
        }

        val elements = leading.map { PascalStructureElement(it) } +
            groups.map { (marker, members) -> PascalVisibilityGroup(marker, members) }
        return elements.toTypedArray()
    }

    private fun PascalMemberDecl.visibilityMarker(): PsiElement? =
        firstChild?.takeIf { it.node?.elementType == PascalTypes.VISIBILITY_SECTION }

    private fun collectInto(parent: PsiElement, target: MutableList<StructureViewTreeElement>) {
        parent.children.forEach { child ->
            when {
                child.isTransparentSection() -> collectInto(child, target)
                child.isStructural() -> target += PascalStructureElement(child)
            }
        }
    }
}

/**
 * A `private`, `protected`, `public` or `published` section, as a node.
 *
 * It navigates to the keyword itself, so clicking the heading goes where the heading is written.
 */
private class PascalVisibilityGroup(
    private val marker: PsiElement,
    private val members: List<PsiElement>,
) : StructureViewTreeElement, SortableTreeElement {

    override fun getValue(): Any = marker

    override fun getAlphaSortKey(): String = label()

    override fun navigate(requestFocus: Boolean) {
        (marker as? NavigatablePsiElement)?.navigate(requestFocus)
    }

    override fun canNavigate(): Boolean = (marker as? NavigatablePsiElement)?.canNavigate() ?: false

    override fun canNavigateToSource(): Boolean =
        (marker as? NavigatablePsiElement)?.canNavigateToSource() ?: false

    override fun getPresentation(): ItemPresentation = object : ItemPresentation {
        override fun getPresentableText(): String = label()
        override fun getLocationString(): String? = null
        override fun getIcon(unused: Boolean): Icon = PascalStructureIcons.forVisibility(label())
    }

    /** `strict private` reads as one section, and the marker held is the `strict`. */
    private fun label(): String {
        val text = marker.text.lowercase()
        if (text != "strict") return text
        val next = PsiTreeUtil.nextVisibleLeaf(marker)?.text?.lowercase().orEmpty()
        return "strict $next".trim()
    }

    override fun getChildren(): Array<StructureViewTreeElement> =
        members.map { PascalStructureElement(it) }.toTypedArray()
}

/**
 * How each declaration reads in the panel.
 *
 * A field says what type it is, a type says what kind of thing it is, and a method says whether it
 * overrides something — the questions a reader scanning a class actually has. Kept apart from the tree
 * so both node kinds render the same way.
 */
internal object PascalStructureText {

    fun describe(element: PsiElement): String = when (element) {
        is PascalFile -> element.name
        is PascalRoutineDecl -> routine(element)
        // The NAME, not the first child: for `generic TArchivio<T> = class`, the first child is the
        // word `generic`, which is how the tree came to show a node called "generic".
        is PascalTypeDecl -> type(element)
        is PascalConstDecl -> element.firstChild?.text ?: "const"
        is PascalVarDecl -> element.text.declarationHead()
        is PascalFieldDecl -> element.text.declarationHead()
        is PascalPropertyDecl -> property(element)
        is PascalInterfaceSection -> "interface"
        is PascalImplementationSection -> "implementation"
        else -> element.text.lineSequence().first().take(40)
    }

    /** `TCliente (record)`, `TArchivio (class)` — the kind is the first thing a reader wants. */
    private fun type(declaration: PascalTypeDecl): String {
        val name = declaration.name ?: declaration.firstChild?.text ?: "type"
        val kind = PsiTreeUtil
            .findChildOfAnyType(declaration, PascalClassType::class.java, PascalRecordType::class.java)
            ?.kindName()
        return if (kind == null) name else "$name ($kind)"
    }

    /**
     * `class`, `object` or `interface` — the same word `classType` was parsed from.
     *
     * Read from the tree rather than assumed from the PSI class: `classKind` is one rule covering all
     * three, so a `PascalClassType` is just as likely to be an interface.
     */
    private fun PsiElement.kindName(): String {
        if (this is PascalRecordType) return "record"
        val kind = node.getChildren(null).firstOrNull {
            it.elementType == PascalTypes.CLASS || it.elementType == PascalTypes.OBJECT ||
                it.elementType == PascalTypes.INTERFACE
        }
        return kind?.text?.lowercase() ?: "class"
    }

    /** The heading, plus the directives that change what the method *is*. */
    private fun routine(routine: PascalRoutineDecl): String {
        val heading = routine.routineHeading?.text?.collapseSpaces() ?: "routine"
        val directives = PsiTreeUtil.findChildrenOfType(routine, PascalRoutineDirective::class.java)
            .mapNotNull { it.firstChild?.text?.lowercase() }
            .filter { it in NOTABLE_DIRECTIVES }
            .distinct()
        return if (directives.isEmpty()) heading else "$heading ${directives.joinToString(" ")}"
    }

    /** `property Items[AIndex: SizeInt]: T` — the accessors are implementation, not signature. */
    private fun property(property: PascalPropertyDecl): String {
        val text = property.text.collapseSpaces().removeSuffix(";")
        val cut = ACCESSOR_START.find(text)?.range?.first ?: text.length
        return text.take(cut).trim().removeSuffix(";")
    }

    /** `Id: Integer` — everything up to the semicolon that ends the declaration. */
    private fun String.declarationHead(): String =
        collapseSpaces().substringBefore(';').trim()

    private fun String.collapseSpaces(): String = replace(Regex("\\s+"), " ").trim()

    /**
     * Directives worth showing. `override` and `abstract` change what the reader must know about the
     * method; a calling convention does not, and listing every directive would bury the name.
     */
    private val NOTABLE_DIRECTIVES = setOf(
        "override", "virtual", "abstract", "overload", "reintroduce", "static", "deprecated",
    )

    private val ACCESSOR_START = Regex("\\s(read|write|default|index|stored|nodefault)\\b", RegexOption.IGNORE_CASE)
}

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

/**
 * The platform's own node icons (CLAUDE.md §24.5).
 *
 * Reusing `AllIcons.Nodes` rather than drawing new ones is not laziness: a reader who knows any other
 * JetBrains IDE already knows what a class, a field and a method look like, and an icon set of our own
 * would make the panel look like a different product. They also follow the user's theme for free.
 */
internal object PascalStructureIcons {

    fun forDeclaration(element: PsiElement): Icon = when (element) {
        is PascalFile -> com.activemind.intellij.pascal.lang.PascalIcons.FILE
        is PascalInterfaceSection, is PascalImplementationSection -> AllIcons.Nodes.Package
        is PascalTypeDecl -> forType(element)
        is PascalRoutineDecl -> forRoutine(element)
        is PascalFieldDecl -> AllIcons.Nodes.Field
        is PascalPropertyDecl -> AllIcons.Nodes.Property
        is PascalConstDecl -> AllIcons.Nodes.Constant
        is PascalVarDecl -> AllIcons.Nodes.Variable
        is com.activemind.intellij.pascal.psi.PascalParameter -> AllIcons.Nodes.Parameter
        else -> AllIcons.Nodes.Type
    }

    /** A type looks like what it declares — a record like a record, an interface like an interface. */
    private fun forType(declaration: PascalTypeDecl): Icon {
        val body = PsiTreeUtil
            .findChildOfAnyType(declaration, PascalClassType::class.java, PascalRecordType::class.java)
            ?: return AllIcons.Nodes.Type
        if (body is PascalRecordType) return AllIcons.Nodes.Record

        val kind = body.node.getChildren(null).firstOrNull {
            it.elementType == PascalTypes.INTERFACE || it.elementType == PascalTypes.OBJECT
        }
        return if (kind?.elementType == PascalTypes.INTERFACE) AllIcons.Nodes.Interface else AllIcons.Nodes.Class
    }

    /**
     * A method inside a type is a method; a routine at unit level is a function.
     *
     * The distinction is the one Java's own tree draws, and it is the useful one: it separates what
     * belongs to a type from what the unit exports. An `abstract` method gets the icon that says so.
     */
    private fun forRoutine(routine: PascalRoutineDecl): Icon {
        val isAbstract = PsiTreeUtil.findChildrenOfType(routine, PascalRoutineDirective::class.java)
            .any { it.firstChild?.text?.toPascalKey() == "abstract" }
        if (isAbstract) return AllIcons.Nodes.AbstractMethod

        val insideType = PsiTreeUtil.getParentOfType(routine, PascalClassType::class.java, PascalRecordType::class.java) != null
        return if (insideType) AllIcons.Nodes.Method else AllIcons.Nodes.Function
    }

    /** The same three badges Java uses for visibility, so they need no explaining. */
    fun forVisibility(label: String): Icon = when {
        label.contains("private") -> AllIcons.Nodes.C_private
        label.contains("protected") -> AllIcons.Nodes.C_protected
        else -> AllIcons.Nodes.C_public
    }
}
