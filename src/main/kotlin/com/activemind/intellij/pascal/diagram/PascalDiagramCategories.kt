package com.activemind.intellij.pascal.diagram

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.types.PascalVisibility
import com.intellij.diagram.AbstractDiagramNodeContentManager
import com.intellij.diagram.AbstractUmlVisibilityManager
import com.intellij.diagram.DiagramBuilder
import com.intellij.diagram.DiagramCategory
import com.intellij.diagram.VisibilityLevel
import com.intellij.icons.AllIcons
import com.intellij.psi.PsiElement

/**
 * What a class node shows, and how much of it.
 *
 * Two independent filters, because they answer different questions. The **categories** are the three
 * kinds of member Object Pascal distinguishes — a field, a property and a method are not variations of
 * one thing, and a reader scanning a class looks for one of the three. The **visibility level** is the
 * `private`/`protected`/`public` cut, which is what makes a diagram readable at all: the public surface
 * of a class is the part another class can use, and it is usually a tenth of what is declared.
 *
 * Icons are `AllIcons.Nodes`, the same ones the Structure View uses (CLAUDE.md §24.5). Drawing our own
 * would make the diagram look like a different product and would stop following the user's theme.
 */
internal object PascalDiagramCategories {

    val FIELDS: DiagramCategory = DiagramCategory(
        { PascalBundle.message("diagram.category.fields") },
        AllIcons.Nodes.Field,
        true,
    )

    val PROPERTIES: DiagramCategory = DiagramCategory(
        { PascalBundle.message("diagram.category.properties") },
        AllIcons.Nodes.Property,
        true,
    )

    val METHODS: DiagramCategory = DiagramCategory(
        { PascalBundle.message("diagram.category.methods") },
        AllIcons.Nodes.Method,
        true,
    )

    val ALL: Array<DiagramCategory> = arrayOf(FIELDS, PROPERTIES, METHODS)

    /**
     * Which category a member belongs to.
     *
     * A property is checked before a field although neither contains the other, because both are
     * `memberDecl` children and a reader asked for "properties" means the `property` declarations, not
     * the backing fields behind them.
     */
    fun categoryOf(item: Any?): DiagramCategory? = when (item) {
        is PascalPropertyDecl -> PROPERTIES
        is PascalFieldDecl -> FIELDS
        is PascalRoutineDecl -> METHODS
        else -> null
    }
}

/**
 * The three category checkboxes on the diagram's toolbar, and the per-class collapse.
 *
 * Two different filters reach the same place. The categories are global and the platform persists them;
 * **collapsing a single class** is per diagram and lives on the data model, which this asks through
 * `getDataModel()` — the live instance the platform wires in, not the throwaway one
 * `createNodeContentManager()` returns on every call.
 *
 * A collapsed class shows no items at all, which is the point: a diagram where every node is fully
 * expanded is unreadable past a handful of classes, and the thing a reader usually wants is the shape
 * of the hierarchy with the names on it.
 */
internal class PascalDiagramNodeContentManager : AbstractDiagramNodeContentManager() {

    override fun getContentCategories(): Array<DiagramCategory> = PascalDiagramCategories.ALL

    override fun isInCategory(
        nodeElement: Any?,
        item: Any?,
        category: DiagramCategory,
        builder: DiagramBuilder?,
    ): Boolean {
        // The builder first, `getDataModel()` only as a fallback. The platform's item filter
        // (`DiagramElementManager.getNodeItemsAccordingToCurrentContentSettings`) obtains this manager
        // from `builder.dataModel` and passes that same builder in, so asking the builder is asking the
        // diagram being drawn — rather than trusting that this instance had `setDataModel` called on it,
        // which depends on how the provider hands content managers out.
        val model = (builder?.dataModel ?: dataModel) as? PascalDiagramDataModel
        if (model != null && model.isCollapsed(nodeElement as? PsiElement)) return false
        return PascalDiagramCategories.categoryOf(item) == category
    }

    /**
     * The deprecated three-argument `isInCategory(item, category, state)` is **not** overridden.
     *
     * Its default delegates here passing the item as the node element, so a field would be asked
     * whether it is collapsed about itself. Overriding it to avoid that was the first attempt and it is
     * wrong twice: the method is deprecated (§0 rule 5), and the rendering path does not use it —
     * `DiagramElementManager.getNodeItemsAccordingToCurrentContentSettings` calls the four-argument
     * form with the node's real identifying element and the real builder.
     */
}

/**
 * The `private` / `protected` / `public` filter.
 *
 * `strict private` and `strict protected` collapse into their non-strict levels, and `published` and
 * `automated` into `public`. The strict forms differ in who *else* may see the member — a sibling class
 * in the same unit — which is a question about one unit's internals and not about the shape of a class
 * hierarchy; `published` differs only in RTTI. Three levels that mean something beat seven that have to
 * be explained.
 *
 * The levels are ordered, so choosing `protected` shows protected **and** public, the way a reader
 * expects "at least this visible" to behave.
 */
internal class PascalDiagramVisibilityManager : AbstractUmlVisibilityManager() {

    override fun getVisibilityLevels(): Array<VisibilityLevel> = LEVELS

    override fun getVisibilityLevel(item: Any?): VisibilityLevel? {
        val member = item as? PsiElement ?: return null
        return when (PascalVisibility.of(member)) {
            PascalVisibility.STRICT_PRIVATE, PascalVisibility.PRIVATE -> PRIVATE
            PascalVisibility.STRICT_PROTECTED, PascalVisibility.PROTECTED -> PROTECTED
            PascalVisibility.PUBLIC, PascalVisibility.PUBLISHED, PascalVisibility.AUTOMATED -> PUBLIC
        }
    }

    override fun getComparator(): Comparator<VisibilityLevel> = COMPARATOR

    private companion object {
        val PRIVATE = VisibilityLevel("private") { PascalBundle.message("diagram.visibility.private") }
        val PROTECTED = VisibilityLevel("protected") { PascalBundle.message("diagram.visibility.protected") }
        val PUBLIC = VisibilityLevel("public") { PascalBundle.message("diagram.visibility.public") }

        /** Least visible first, which is the order the levels widen in. */
        val LEVELS = arrayOf(PRIVATE, PROTECTED, PUBLIC)

        val COMPARATOR: Comparator<VisibilityLevel> = Comparator { a, b ->
            LEVELS.indexOfFirst { it.name == a?.name } - LEVELS.indexOfFirst { it.name == b?.name }
        }
    }
}
