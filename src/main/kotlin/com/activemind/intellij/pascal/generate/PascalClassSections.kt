package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalImplementationSection
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.PascalVisibilitySection
import com.activemind.intellij.pascal.refactoring.PascalRoutinePairs
import com.activemind.intellij.pascal.types.PascalVisibility
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil

/**
 * One run of members sharing a visibility, and the offset where another member would be appended.
 *
 * [marker] is the `memberDecl` wrapping the keyword, or null for the run before any marker — members
 * declared before the first marker are public in `objfpc`, so that run is real and may hold fields.
 */
internal data class PascalVisibilityRegion(
    val visibility: PascalVisibility,
    val marker: PsiElement?,
    /** End of the last thing in this run: its last member, or the marker itself when it holds none. */
    val appendOffset: Int,
)

/**
 * Where generated code goes inside a class and inside the implementation section.
 *
 * The hard part is that **visibility is not a container**. The grammar models a marker as
 * `visibilitySection ::= IDENTIFIER !(':' | ',' | '=' | '(')` — a plain sibling — so there is no
 * "protected section" object to add a child to. A member's visibility is the last marker that appeared
 * before it, which means every question about sections is a question about document order.
 *
 * This mirrors the walk in [PascalVisibility.of] rather than inventing a second one, including its
 * wrapper check: the body's direct children are `memberDecl` wrappers, so a marker is found one level
 * down.
 */
internal object PascalClassSections {

    /** Private before protected before public: the order a Pascal class conventionally declares them. */
    private fun rank(visibility: PascalVisibility): Int = when (visibility) {
        PascalVisibility.STRICT_PRIVATE, PascalVisibility.PRIVATE -> 0
        PascalVisibility.STRICT_PROTECTED, PascalVisibility.PROTECTED -> 1
        PascalVisibility.PUBLIC, PascalVisibility.PUBLISHED, PascalVisibility.AUTOMATED -> 2
    }

    fun regionsOf(classType: PascalClassType): List<PascalVisibilityRegion> {
        val regions = mutableListOf<PascalVisibilityRegion>()

        var visibility = PascalVisibility.PUBLIC
        var marker: PsiElement? = null
        var appendOffset = headerEndOffset(classType)

        for (child in classType.children) {
            val keyword = child as? PascalVisibilitySection
                ?: PsiTreeUtil.findChildOfType(child, PascalVisibilitySection::class.java)

            if (keyword == null) {
                appendOffset = child.textRange.endOffset
                continue
            }

            val found = PascalVisibility.fromMarkerText(keyword.text)
            if (found == null) {
                // A lone `strict`: `strict private` is two markers, and the first one alone means
                // nothing. Moving the anchor past it keeps a later insertion from landing between
                // `strict` and `private`, which would split the pair and change the visibility of
                // everything after it.
                appendOffset = child.textRange.endOffset
                continue
            }

            regions += PascalVisibilityRegion(visibility, marker, appendOffset)
            visibility = found
            marker = child
            appendOffset = child.textRange.endOffset
        }

        regions += PascalVisibilityRegion(visibility, marker, appendOffset)
        return regions
    }

    /** Where another member of [want] would go, or null when the class has no such section yet. */
    fun appendOffsetFor(classType: PascalClassType, want: PascalVisibility): Int? =
        regionsOf(classType).lastOrNull { it.visibility == want && it.marker != null }?.appendOffset

    /**
     * Where a **new** section for [want] goes: immediately before the first section that must follow
     * it, or after everything when there is none.
     *
     * The offset is always the end of an existing element, never the start of one, so the inserted
     * text can simply begin with a newline. Anchoring to the start of the following marker instead
     * would land after the indentation already on that line and produce `  protectedpublic`.
     */
    fun newSectionAnchor(classType: PascalClassType, want: PascalVisibility): Int {
        val regions = regionsOf(classType)
        val successor = regions.indexOfFirst { it.marker != null && rank(it.visibility) > rank(want) }
        return if (successor >= 1) regions[successor - 1].appendOffset else regions.last().appendOffset
    }

    /**
     * Appends to the section when it exists, creates it when it does not.
     *
     * Creating the marker and filling it is deliberately **one** edit: two edits at the same anchor
     * would depend on their relative order surviving a sort, and the failure would be a class whose
     * members sit above their own `protected` keyword.
     *
     * Lives here rather than beside the accessor planner because it answers a question about sections,
     * not about accessors: adding a field needs exactly the same answer, and two copies of this would
     * be two chances to get the one-edit rule wrong.
     */
    fun sectionEdit(
        classType: PascalClassType,
        visibility: PascalVisibility,
        keyword: String,
        lines: List<String>,
    ): PascalAccessorEdit {
        val existing = appendOffsetFor(classType, visibility)
        val body = lines.joinToString("\n")
        return if (existing != null) {
            PascalAccessorEdit(existing, "\n$body")
        } else {
            PascalAccessorEdit(
                newSectionAnchor(classType, visibility),
                "\n" + PascalAccessorText.marker(keyword) + "\n" + body,
            )
        }
    }

    /**
     * Where the body of a method of [owner] goes: after that class's last method.
     *
     * Deliberately different from `PascalImplementRoutineFix.insertionOffset`, which appends to the end
     * of the whole section. That is right for a single missing body; it is wrong here, because
     * generating ten accessors for `TFattura` in a unit that also implements `TAnagrafica` would
     * scatter them after another class's methods.
     *
     * Nested local routines sort themselves out: [PascalRoutinePairs.ownerOf] returns null for them, so
     * they never win the filter, and the enclosing routine's end offset already spans them.
     */
    fun implementationAnchor(file: PsiFile, owner: String): Int? {
        val section = PsiTreeUtil.findChildOfType(file, PascalImplementationSection::class.java)
            ?: return null
        val routines = PsiTreeUtil.findChildrenOfType(section, PascalRoutineDecl::class.java)

        val ofOwner = routines.lastOrNull {
            PascalRoutinePairs.ownerOf(it)?.toPascalKey() == owner.toPascalKey()
        }
        return (ofOwner ?: routines.lastOrNull())?.textRange?.endOffset
            ?: section.textRange.endOffset
    }

    /**
     * The end of the class header, used as the anchor when the class declares nothing at all.
     *
     * `classKind` and `classBody` are private rules, so the `class` keyword and the closing `end` are
     * bare tokens under `classType` rather than nodes of their own.
     */
    private fun headerEndOffset(classType: PascalClassType): Int {
        classType.classHeritage?.let { return it.textRange.endOffset }
        kindToken(classType)?.let { return it.textRange.endOffset }
        return classType.textRange.startOffset
    }

    /** The `class` / `object` / `interface` keyword that opens this type. */
    fun kindToken(classType: PascalClassType): PsiElement? =
        classType.node.getChildren(null)
            .firstOrNull {
                it.elementType == PascalTypes.CLASS ||
                    it.elementType == PascalTypes.OBJECT ||
                    it.elementType == PascalTypes.INTERFACE
            }
            ?.psi
}
