package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.index.PascalDeclarationVisibility
import com.activemind.intellij.pascal.inspections.PascalUnitProvider
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalImplementationSection
import com.activemind.intellij.pascal.psi.PascalInterfaceSection
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalUnitHeader
import com.activemind.intellij.pascal.psi.PascalUsesClause
import com.activemind.intellij.pascal.resolve.PascalDeclaredNames
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil

/** Which `uses` clause of a unit a new import goes into. */
enum class PascalUsesSection { INTERFACE, IMPLEMENTATION }

/**
 * What a moved declaration depends on, worked out from the names inside the moved text.
 *
 * [needsSource] is true when something still declared in the source's interface is referenced, so the
 * target must import the source. [privateDependencies] are same-file names the interface does not
 * export — the move cannot be done. [foreignUnits] are the other units the text draws on, which the
 * target must import unless it already does.
 */
data class PascalMoveDependencies(
    val needsSource: Boolean,
    val privateDependencies: List<String>,
    val foreignUnits: Set<String>,
)

/**
 * The pure part of moving a declaration to another unit: what moves, what it needs, and the text edits
 * in both files — never the search, which belongs to the processor.
 *
 * Reuses the same-unit planner's text machinery (`PascalMoveDeclaration.Block`, `insertion`,
 * `interfaceAnchor`): a declaration leaves its section exactly as it would when moving within the unit,
 * and lands in the target's interface by the same rules. What is new is the implementation half — a
 * routine's body, or every method body of a class — appended to the target's implementation, and the
 * `uses` edits that keep each file compiling, written as text so that they apply in the same command as
 * everything else.
 */
object PascalMoveToUnit {

    /** The declaration and everything that leaves the source with it: the other half, the method bodies. */
    fun movedElements(declaration: PascalNamedElement): List<PsiElement> = when (declaration) {
        is PascalRoutineDecl -> PascalChangeSignature.halvesOf(declaration)
        is PascalTypeDecl -> listOf(declaration) + methodBodiesOf(declaration)
        else -> listOf(declaration)
    }

    /** Method bodies of [type] in its file: `procedure TFoo.Bar;` outside the type's own body. */
    fun methodBodiesOf(type: PascalTypeDecl): List<PascalRoutineDecl> {
        val owner = type.name?.toPascalKey() ?: return emptyList()
        return PsiTreeUtil.findChildrenOfType(type.containingFile, PascalRoutineDecl::class.java)
            .filter { it.block != null && PascalRoutinePairs.ownerOf(it)?.toPascalKey() == owner }
            .filter { !PsiTreeUtil.isAncestor(type, it, false) }
    }

    fun unitNameOf(file: PascalFile): String? = PsiTreeUtil.findChildOfType(file, PascalUnitHeader::class.java)?.name

    fun interfaceOf(file: PascalFile): PascalInterfaceSection? = PsiTreeUtil.findChildOfType(file, PascalInterfaceSection::class.java)

    fun implementationOf(file: PascalFile): PascalImplementationSection? = PsiTreeUtil.findChildOfType(file, PascalImplementationSection::class.java)

    /** Names the target's interface already declares at unit level, normalised. */
    fun interfaceNamesOf(file: PascalFile): Set<String> {
        val section = interfaceOf(file) ?: return emptySet()
        return section.declarationList.flatMap { declaration ->
            declaration.children.flatMap { child ->
                val direct = child.children.filterIsInstance<PascalNamedElement>()
                (direct + listOfNotNull(child as? PascalNamedElement)).flatMap { PascalDeclaredNames.of(it) }
            }
        }.map { it.toPascalKey() }.toSet()
    }

    fun dependenciesOf(moved: List<PsiElement>, source: PascalFile, target: PascalFile): PascalMoveDependencies {
        var needsSource = false
        val privateNames = mutableListOf<String>()
        val foreign = linkedSetOf<String>()
        val targetName = unitNameOf(target)?.toPascalKey()

        moved.forEach { root ->
            PsiTreeUtil.collectElements(root) { it.reference != null }.forEach { element ->
                val resolved = element.reference?.resolve() ?: return@forEach
                if (moved.any { PsiTreeUtil.isAncestor(it, resolved, false) }) return@forEach
                val file = resolved.containingFile
                when {
                    file == source -> {
                        if (PascalDeclarationVisibility.isInterfaceVisible(resolved)) needsSource = true
                        else privateNames += (resolved as? PascalNamedElement)?.name ?: element.text.trim()
                    }
                    file == target -> Unit
                    else -> PascalUnitProvider.declaringUnitName(resolved)?.let { unit ->
                        val key = unit.toPascalKey()
                        if (key != "system" && key != targetName) foreign += unit
                    }
                }
            }
        }
        return PascalMoveDependencies(needsSource, privateNames.distinct(), foreign)
    }

    // ---------------------------------------------------------------- the edits

    /** The cuts in the source, one per moved element, as `PascalMoveDeclaration` would make them. */
    fun cuts(moved: List<PsiElement>, source: PascalFile): List<PascalTextEdit> {
        val text = source.fileDocument.charsSequence
        return moved.map { PascalMoveDeclaration.Block.of(it, text).cut() }
    }

    /** What the declaration becomes in the target's interface, and where. */
    fun interfaceInsertion(declaration: PascalNamedElement, target: PascalFile): PascalTextEdit? {
        val iface = interfaceOf(target) ?: return null
        val impl = implementationOf(target) ?: return null
        val sourceText = declaration.containingFile.fileDocument.charsSequence
        if (declaration is PascalRoutineDecl) {
            val heading = PascalChangeSignature.declarationHalfOf(declaration).routineHeading
            val half = PascalChangeSignature.declarationHalfOf(declaration)
            val directives = half.routineDirectiveList.joinToString("") { " " + it.text.trim() }
            val line = heading.text.trim() + ";" + directives
            val indent = PascalMoveDeclaration.indentOf(sourceText, half.textRange.startOffset)
            return PascalTextEdit(PascalMoveDeclaration.interfaceAnchor(iface), "\n$indent$line")
        }
        val block = PascalMoveDeclaration.Block.of(declaration, sourceText)
        return PascalMoveDeclaration.insertion(block, declaration, iface, impl, PascalMoveDirection.TO_INTERFACE)
    }

    /** The bodies, appended to the target's implementation after its last declaration. */
    fun implementationInsertion(bodies: List<PascalRoutineDecl>, target: PascalFile): PascalTextEdit? {
        if (bodies.isEmpty()) return null
        val impl = implementationOf(target) ?: return null
        val last = impl.declarationList.lastOrNull()
        val anchor = last?.textRange?.endOffset ?: impl.usesClause?.textRange?.endOffset ?: impl.firstChild.textRange.endOffset
        val texts = bodies.map { body ->
            val source = body.containingFile.fileDocument.charsSequence
            val block = PascalMoveDeclaration.Block.of(body, source)
            block.indent + block.body
        }
        val prefix = if (last != null) "\n\n" else "\n"
        return PascalTextEdit(anchor, prefix + texts.joinToString("\n\n"))
    }

    /**
     * The edit that makes [file] import [unitName] in [section]: appended to the clause when there is one,
     * else a new clause right after the section keyword. Null when it already does.
     */
    fun usesEdit(file: PascalFile, unitName: String, section: PascalUsesSection): PascalTextEdit? {
        val iface = interfaceOf(file)
        val impl = implementationOf(file)
        val clauses = listOfNotNull(iface?.usesClause, impl?.usesClause)
        if (clauses.any { unitName.toPascalKey() in PascalMoveDeclaration.unitsNamedBy(it) }) return null
        // An interface import already covers the implementation.
        if (section == PascalUsesSection.IMPLEMENTATION && iface?.usesClause?.let { unitName.toPascalKey() in PascalMoveDeclaration.unitsNamedBy(it) } == true) return null

        val wanted: PsiElement = when (section) {
            PascalUsesSection.INTERFACE -> iface
            PascalUsesSection.IMPLEMENTATION -> impl ?: iface
        } ?: return null
        val clause: PascalUsesClause? = (wanted as? PascalInterfaceSection)?.usesClause ?: (wanted as? PascalImplementationSection)?.usesClause
        if (clause != null) {
            val text = clause.text.trimEnd()
            val replaced = text.removeSuffix(";").trimEnd() + ", $unitName;"
            return PascalTextEdit(clause.textRange.startOffset, replaced, clause.textLength)
        }
        val keyword = wanted.firstChild
        return PascalTextEdit(keyword.textRange.endOffset, "\nuses\n  $unitName;")
    }

    /** Whether [element] sits in the interface section of its unit. */
    fun inInterface(element: PsiElement): Boolean =
        PsiTreeUtil.getParentOfType(element, PascalInterfaceSection::class.java) != null
}
