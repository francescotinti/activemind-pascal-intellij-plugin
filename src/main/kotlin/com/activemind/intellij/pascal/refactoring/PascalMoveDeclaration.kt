package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.index.PascalDeclarationVisibility
import com.activemind.intellij.pascal.inspections.PascalUnitProvider
import com.activemind.intellij.pascal.psi.PascalConstDecl
import com.activemind.intellij.pascal.psi.PascalDeclaration
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalImplementationSection
import com.activemind.intellij.pascal.psi.PascalInterfaceSection
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTokenSets
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.PascalUsesClause
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.activemind.intellij.pascal.psi.impl.PascalDeletion
import com.activemind.intellij.pascal.util.toPascalAncestorName
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.psi.PsiComment
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiWhiteSpace
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.searches.ReferencesSearch
import com.intellij.psi.util.PsiTreeUtil

enum class PascalMoveDirection { TO_INTERFACE, TO_IMPLEMENTATION }

sealed interface PascalMoveDeclarationPlan {
    data class Ready(val edits: List<PascalTextEdit>, val direction: PascalMoveDirection) : PascalMoveDeclarationPlan
    data class Refused(val reason: String) : PascalMoveDeclarationPlan
}

/**
 * Moving a unit-level declaration between the `interface` and the `implementation` of its unit.
 *
 * In Object Pascal this is what "change visibility" means for a routine, a type, a constant or a
 * variable: in the interface it is exported, in the implementation it is private to the unit. For a
 * routine the two directions are not symmetric — the body stays where it is, and what moves is the
 * **heading**: copied into the interface, or removed from it.
 *
 * Pure planning over the original text. The planner refuses rather than guesses whenever the move
 * would change what compiles: a heading that would expose a type the implementation keeps private, a
 * declaration another unit still uses, a routine with no body to leave behind.
 */
object PascalMoveDeclaration {

    /**
     * The declaration an element belongs to, when it is one this refactoring moves.
     *
     * Climbs from [element] to the nearest routine, type, constant or variable declaration whose
     * `declaration` wrapper is a direct child of a section. A method is refused outright — its heading
     * belongs to its class and its body to the class's name — and a nested local routine is skipped in
     * favour of the routine that contains it.
     */
    fun target(element: PsiElement?): PascalNamedElement? {
        var current = element
        while (current != null && current !is PsiFile) {
            if (isMovableKind(current)) {
                if (current is PascalRoutineDecl && PascalRoutinePairs.ownerOf(current) != null) return null
                if (current.parent?.node?.elementType == PascalTypes.MEMBER_DECL) return null
                if (sectionOf(current) != null) return current as PascalNamedElement
            }
            current = current.parent
        }
        return null
    }

    fun directionOf(target: PsiElement): PascalMoveDirection? = when (sectionOf(target)) {
        is PascalInterfaceSection -> PascalMoveDirection.TO_IMPLEMENTATION
        is PascalImplementationSection -> PascalMoveDirection.TO_INTERFACE
        else -> null
    }

    fun plan(file: PsiFile, target: PascalNamedElement, checkUsages: Boolean): PascalMoveDeclarationPlan {
        val unit = file as? PascalFile ?: return refuse("refactoring.moveDeclaration.refuse.notInUnit")
        val interfaceSection = PsiTreeUtil.findChildOfType(unit, PascalInterfaceSection::class.java)
        val implementationSection = PsiTreeUtil.findChildOfType(unit, PascalImplementationSection::class.java)
        if (interfaceSection == null || implementationSection == null) {
            return refuse("refactoring.moveDeclaration.refuse.notInUnit")
        }
        if (target is PascalRoutineDecl && PascalRoutinePairs.ownerOf(target) != null) {
            return refuse("refactoring.moveDeclaration.refuse.member")
        }
        val direction = directionOf(target) ?: return refuse("refactoring.moveDeclaration.refuse.notInUnit")
        val name = target.name.orEmpty()
        val text = file.fileDocument.charsSequence

        return when (direction) {
            PascalMoveDirection.TO_INTERFACE -> when (target) {
                is PascalRoutineDecl -> {
                    if (target.block == null) return refuse("refactoring.moveDeclaration.refuse.noBody", name)
                    if (PascalRoutinePairs.counterpartsOf(target).isNotEmpty()) {
                        return refuse("refactoring.moveDeclaration.refuse.alreadyDeclared", name)
                    }
                    val heading = target.routineHeading ?: return refuse("refactoring.moveDeclaration.refuse.noBody", name)
                    privateDependencyOf(heading, unit, interfaceSection, implementationSection)?.let { return it }

                    val directives = target.routineDirectiveList.joinToString("") { " " + it.text.trim() }
                    val line = heading.text.trim() + ";" + directives
                    val indent = indentOf(text, target.textRange.startOffset)
                    PascalMoveDeclarationPlan.Ready(
                        listOf(PascalTextEdit(interfaceAnchor(interfaceSection), "\n$indent$line")),
                        direction,
                    )
                }

                else -> {
                    val block = Block.of(target, text)
                    privateDependencyOf(target, unit, interfaceSection, implementationSection)?.let { return it }
                    PascalMoveDeclarationPlan.Ready(
                        listOf(block.cut(), insertion(block, target, interfaceSection, implementationSection, direction)),
                        direction,
                    )
                }
            }

            PascalMoveDirection.TO_IMPLEMENTATION -> {
                val body = (target as? PascalRoutineDecl)?.let { routine ->
                    PascalRoutinePairs.counterpartsOf(routine).firstOrNull()
                        ?: return refuse("refactoring.moveDeclaration.refuse.noBody", name)
                }
                if (checkUsages) usedElsewhere(target, unit)?.let { return it }

                val block = Block.of(target, text)
                val edits = mutableListOf(block.cut())
                if (body != null) {
                    // The comment above the heading follows it to the body; the heading itself is gone.
                    block.comment?.let { comment ->
                        val bodyLine = lineStartOf(text, body.textRange.startOffset)
                        edits += PascalTextEdit(bodyLine, indentOf(text, body.textRange.startOffset) + comment + "\n")
                    }
                } else {
                    edits += insertion(block, target, interfaceSection, implementationSection, direction)
                }
                PascalMoveDeclarationPlan.Ready(edits, direction)
            }
        }
    }

    // ---------------------------------------------------------------- what moves, as text

    /**
     * The text a declaration occupies, from the start of its line to the end of its line, with the
     * comment written directly above it.
     *
     * The unit of text is [PascalDeletion.unitOf]: the whole `const`/`type`/`var` section when the
     * declaration is its only entry — so no keyword is left standing — and the declaration alone
     * otherwise. A comment counts as attached when exactly one line break separates it from the
     * declaration, which is how a comment about a declaration is written.
     */
    internal class Block(
        val unit: PsiElement,
        val comment: String?,
        val start: Int,
        val end: Int,
        /** The cut unit as text, with the indentation of its first line: what a new section is made of. */
        val indent: String,
        val body: String,
        /** The declaration alone, with its own comment and indentation: what joins an existing section. */
        val entryIndent: String,
        val entryBody: String,
    ) {
        /** Whether the unit is a whole section (keyword included) rather than one entry of one. */
        val isWholeSection: Boolean get() = unit is PascalDeclaration

        fun cut(): PascalTextEdit = PascalTextEdit(start, "", end - start)

        companion object {
            fun of(target: PsiElement, text: CharSequence): Block {
                val unit = PascalDeletion.unitOf(target)
                val comment = attachedComment(unit)
                val first = comment ?: unit
                val lineStart = lineStartOf(text, first.textRange.startOffset)
                val onlyWhitespaceBefore = text.subSequence(lineStart, first.textRange.startOffset).isBlank()
                val start = if (onlyWhitespaceBefore) lineStart else first.textRange.startOffset
                var end = unit.textRange.endOffset
                if (onlyWhitespaceBefore && end < text.length && text[end] == '\n') end++

                // The entry is the declaration itself. When the unit is the declaration, the two coincide;
                // when the unit is its whole section, the entry's own comment is the one written between
                // the keyword and the declaration.
                val entryComment = if (unit === target) comment else attachedComment(target)
                val entryFirst = entryComment ?: target
                return Block(
                    unit = unit,
                    comment = comment?.text?.trim(),
                    start = start,
                    end = end,
                    indent = if (onlyWhitespaceBefore) text.subSequence(lineStart, first.textRange.startOffset).toString() else "",
                    body = text.subSequence(first.textRange.startOffset, unit.textRange.endOffset).toString(),
                    entryIndent = indentOf(text, entryFirst.textRange.startOffset),
                    entryBody = text.subSequence(entryFirst.textRange.startOffset, target.textRange.endOffset).toString(),
                )
            }

            private fun attachedComment(unit: PsiElement): PsiElement? {
                val gap = unit.prevSibling as? PsiWhiteSpace ?: return null
                if (gap.text.count { it == '\n' } != 1) return null
                val candidate = gap.prevSibling ?: return null
                val isComment = candidate is PsiComment ||
                    candidate.node?.elementType?.let { PascalTokenSets.COMMENTS.contains(it) } == true
                return candidate.takeIf { isComment }
            }
        }
    }

    /**
     * Where the block lands, and in what form.
     *
     * Into the interface it joins the last declaration when that is a section of the same kind, and
     * otherwise opens a new one after the last declaration. Into the implementation it always opens a
     * new section **right after the `uses` clause**: everything that follows may refer to it, so it has
     * to come first, and two `type` sections in a row are ordinary Pascal.
     */
    internal fun insertion(
        block: Block,
        target: PsiElement,
        interfaceSection: PascalInterfaceSection,
        implementationSection: PascalImplementationSection,
        direction: PascalMoveDirection,
    ): PascalTextEdit {
        val source = sectionWrapperOf(target)
        val sourceSection = source?.firstChild
        val keyword = sourceSection?.firstChild?.text?.trim().orEmpty()
        val keywordIndent = source?.let { indentOf(target.containingFile.fileDocument.charsSequence, it.textRange.startOffset) }.orEmpty()

        if (direction == PascalMoveDirection.TO_INTERFACE) {
            val last = interfaceSection.declarationList.lastOrNull()
            if (last != null && sameKind(last, source)) {
                return PascalTextEdit(last.textRange.endOffset, "\n${block.entryIndent}${block.entryBody}")
            }
            val anchor = interfaceAnchor(interfaceSection)
            return PascalTextEdit(anchor, newSectionText(block, keyword, keywordIndent))
        }

        val anchor = implementationSection.usesClause?.textRange?.endOffset
            ?: implementationSection.firstChild.textRange.endOffset
        return PascalTextEdit(anchor, newSectionText(block, keyword, keywordIndent))
    }

    private fun newSectionText(block: Block, keyword: String, keywordIndent: String): String =
        if (block.isWholeSection) "\n${block.indent}${block.body}"
        else "\n$keywordIndent$keyword\n${block.indent}${block.body}"

    internal fun interfaceAnchor(section: PascalInterfaceSection): Int =
        section.declarationList.lastOrNull()?.textRange?.endOffset
            ?: section.usesClause?.textRange?.endOffset
            ?: section.firstChild.textRange.endOffset

    // ---------------------------------------------------------------- what stops a move

    /**
     * A name inside the moved text that resolves to something the interface cannot see: a same-file
     * declaration that lives in the implementation, or a symbol from a unit named only in the
     * implementation `uses`.
     */
    private fun privateDependencyOf(
        moved: PsiElement,
        file: PascalFile,
        interfaceSection: PascalInterfaceSection,
        implementationSection: PascalImplementationSection,
    ): PascalMoveDeclarationPlan.Refused? {
        val interfaceUnits = unitsNamedBy(interfaceSection.usesClause)
        val implementationUnits = unitsNamedBy(implementationSection.usesClause)

        for (element in PsiTreeUtil.collectElements(moved) { it.reference != null }) {
            val resolved = element.reference?.resolve() ?: continue
            if (PsiTreeUtil.isAncestor(moved, resolved, false)) continue
            val resolvedName = (resolved as? PascalNamedElement)?.name ?: element.text.trim()

            if (resolved.containingFile == file) {
                if (!PascalDeclarationVisibility.isInterfaceVisible(resolved)) {
                    return refuse("refactoring.moveDeclaration.refuse.privateDependency", resolvedName)
                }
                continue
            }

            val unitName = PascalUnitProvider.declaringUnitName(resolved) ?: continue
            val key = unitName.toPascalKey()
            if (key !in interfaceUnits && key in implementationUnits) {
                return refuse("refactoring.moveDeclaration.refuse.implementationUses", resolvedName, unitName)
            }
        }
        return null
    }

    private fun usedElsewhere(target: PascalNamedElement, file: PascalFile): PascalMoveDeclarationPlan.Refused? {
        val elements = listOf<PsiElement>(target) +
            ((target as? PascalRoutineDecl)?.let { PascalRoutinePairs.counterpartsOf(it) } ?: emptyList())
        val scope = GlobalSearchScope.projectScope(file.project)
        for (element in elements) {
            val foreign = ReferencesSearch.search(element, scope).findAll()
                .firstOrNull { it.element.containingFile != file }
                ?: continue
            return refuse(
                "refactoring.moveDeclaration.refuse.usedElsewhere",
                target.name.orEmpty(),
                foreign.element.containingFile?.name.orEmpty(),
            )
        }
        return null
    }

    // ---------------------------------------------------------------- small helpers

    private fun isMovableKind(element: PsiElement): Boolean =
        element is PascalRoutineDecl || element is PascalTypeDecl || element is PascalConstDecl || element is PascalVarDecl

    /** The `declaration` wrapper that holds [declaration] at section level, if it is at section level. */
    internal fun sectionWrapperOf(declaration: PsiElement): PascalDeclaration? {
        val wrapper = PsiTreeUtil.getParentOfType(declaration, PascalDeclaration::class.java, false) ?: return null
        val parent = wrapper.parent
        return wrapper.takeIf { parent is PascalInterfaceSection || parent is PascalImplementationSection }
    }

    private fun sectionOf(declaration: PsiElement): PsiElement? = sectionWrapperOf(declaration)?.parent

    private fun sameKind(a: PascalDeclaration, b: PascalDeclaration?): Boolean {
        if (b == null) return false
        return (a.constSection != null && b.constSection != null) ||
            (a.typeSection != null && b.typeSection != null) ||
            (a.varSection != null && b.varSection != null) ||
            (a.threadVarSection != null && b.threadVarSection != null)
    }

    internal fun unitsNamedBy(uses: PascalUsesClause?): Set<String> =
        uses?.usesItemList.orEmpty().map { it.text.toPascalAncestorName().toPascalKey() }.toSet()

    internal fun lineStartOf(text: CharSequence, offset: Int): Int {
        var i = offset
        while (i > 0 && text[i - 1] != '\n') i--
        return i
    }

    internal fun indentOf(text: CharSequence, offset: Int): String {
        val lineStart = lineStartOf(text, offset)
        return text.subSequence(lineStart, offset).takeWhile { it == ' ' || it == '\t' }.toString()
    }

    private fun refuse(key: String, vararg args: Any): PascalMoveDeclarationPlan.Refused =
        PascalMoveDeclarationPlan.Refused(PascalBundle.message(key, *args))
}
