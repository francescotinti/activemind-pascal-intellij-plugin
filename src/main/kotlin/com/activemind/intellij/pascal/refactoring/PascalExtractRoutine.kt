package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.generate.PascalClassSections
import com.activemind.intellij.pascal.generate.PascalMemberExistence
import com.activemind.intellij.pascal.psi.PascalBlock
import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalExpr
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalForStatement
import com.activemind.intellij.pascal.psi.PascalGotoStatement
import com.activemind.intellij.pascal.psi.PascalInheritedExpr
import com.activemind.intellij.pascal.psi.PascalInheritedStatement
import com.activemind.intellij.pascal.psi.PascalLabelledStatement
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalParameter
import com.activemind.intellij.pascal.psi.PascalReferenceExpr
import com.activemind.intellij.pascal.psi.PascalRepeatStatement
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeRef
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.activemind.intellij.pascal.psi.PascalWhileStatement
import com.activemind.intellij.pascal.psi.PascalWithStatement
import com.activemind.intellij.pascal.psi.impl.PascalDeletion
import com.activemind.intellij.pascal.resolve.PascalScopes
import com.activemind.intellij.pascal.types.PascalType
import com.activemind.intellij.pascal.types.PascalTypeInference
import com.activemind.intellij.pascal.types.PascalVisibility
import com.activemind.intellij.pascal.util.PascalIdentifiers
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import org.jetbrains.annotations.PropertyKey

/** What the selection is and what the new routine needs, or why nothing can be extracted. */
sealed interface PascalExtractAnalysis {
    data class Ready(
        /** The statements, or the single expression, being extracted. */
        val selection: List<PsiElement>,
        val isExpression: Boolean,
        /** The routine the selection sits in, or null for a program's main block. */
        val routine: PascalRoutineDecl?,
        /** The class the routine is a method of, with its name, or null for a plain routine. */
        val owner: String?,
        val classType: PascalClassType?,
        val variables: List<PascalFlowVariable>,
        /** The parameter type of each variable, by name key — only nameable types reach here. */
        val types: Map<String, String>,
        /** The result type of an extracted expression; null for statements. */
        val resultTypeText: String?,
    ) : PascalExtractAnalysis {
        val inputs get() = variables.filter { it.role == PascalFlowVariable.Role.INPUT }
        val varParameters get() = variables.filter { it.role == PascalFlowVariable.Role.VAR }
        val locals get() = variables.filter { it.role == PascalFlowVariable.Role.LOCAL }
        val parameters get() = variables.filter { it.role != PascalFlowVariable.Role.LOCAL }
    }

    data class Refused(val reason: String) : PascalExtractAnalysis
}

/** The edits that perform the extraction, or why the chosen name will not do. */
sealed interface PascalExtractPlan {
    data class Ready(val edits: List<PascalTextEdit>, val headingText: String) : PascalExtractPlan
    data class Refused(val reason: String) : PascalExtractPlan
}

/**
 * Extract Routine, decided before anything is written.
 *
 * Two steps because the name comes from a dialog in between: [analyze] works out the selection, its
 * container and the parameters from the code alone; [plan] takes the name, checks it against what is
 * already in scope and produces the edits. Both refuse with a reason rather than guess, and the reasons
 * are most of the behaviour: an extraction that compiles into something else is worse than none.
 */
object PascalExtractRoutine {

    fun analyze(file: PsiFile, range: TextRange): PascalExtractAnalysis {
        val statements = PascalSelections.statementsIn(file, range)
        val expression = if (statements == null) PascalSelections.expressionIn(file, range)?.takeIf { !range.isEmpty } else null
        val selection: List<PsiElement> = statements ?: listOfNotNull(expression)
        if (selection.isEmpty()) return refuse("refactoring.extractRoutine.refuse.selection")

        val first = selection.first()
        val routine = PsiTreeUtil.getParentOfType(first, PascalRoutineDecl::class.java)
        val container: PsiElement = routine ?: mainBlockOf(file, first) ?: return refuse("refactoring.extractRoutine.refuse.selection")
        if (routine != null && PsiTreeUtil.getParentOfType(routine, PascalRoutineDecl::class.java) != null) {
            return refuse("refactoring.extractRoutine.refuse.nested")
        }
        if (routine != null && PsiTreeUtil.isAncestor(routine.routineHeading, first, false)) {
            return refuse("refactoring.extractRoutine.refuse.selection")
        }

        // Where the selection sits.
        var ancestor = first.parent
        while (ancestor != null && ancestor !== container) {
            if (ancestor is PascalWithStatement && !selection.any { PsiTreeUtil.isAncestor(it, ancestor, false) }) {
                return refuse("refactoring.extractRoutine.refuse.with")
            }
            ancestor = ancestor.parent
        }

        // What the selection contains.
        val isFunction = routine?.routineHeading?.typeRef != null
        selection.forEach { root ->
            var problem: String? = null
            PsiTreeUtil.processElements(root) { element ->
                problem = when {
                    element is PascalInheritedStatement || element is PascalInheritedExpr ->
                        PascalBundle.message("refactoring.extractRoutine.refuse.inherited")
                    element is PascalGotoStatement || element is PascalLabelledStatement ->
                        PascalBundle.message("refactoring.extractRoutine.refuse.goto")
                    element is PascalReferenceExpr -> when (element.identifier.text.toPascalKey()) {
                        "exit", "halt" -> PascalBundle.message("refactoring.extractRoutine.refuse.exit", element.identifier.text)
                        "result" -> if (isFunction) PascalBundle.message("refactoring.extractRoutine.refuse.result") else null
                        "break", "continue" ->
                            if (loopOf(element, selection) == null) PascalBundle.message("refactoring.extractRoutine.refuse.break", element.identifier.text) else null
                        else -> null
                    }
                    else -> null
                }
                problem == null
            }
            problem?.let { return PascalExtractAnalysis.Refused(it) }
        }

        // The owner, for a method.
        val owner = routine?.let { PascalRoutinePairs.ownerOf(it) }
        val classType = if (owner != null) PascalChangeSignature.ownerDeclarationOf(routine!!)?.typeRef?.classType else null
        if (owner != null && classType == null) return refuse("refactoring.extractRoutine.refuse.owner", owner)

        // The variables and their types.
        val insideLoop = PascalDataFlow.isInsideLoop(first, container)
        val variables = PascalDataFlow.classify(selection, container, insideLoop)
        val types = mutableMapOf<String, String>()
        variables.forEach { variable ->
            val typeText = nameableTypeOf(variable.declaration)
                ?: return refuse("refactoring.extractRoutine.refuse.type", variable.name)
            types[variable.name.toPascalKey()] = typeText
        }

        // The result, for an expression.
        var resultType: String? = null
        if (expression != null) {
            val type = PascalTypeInference.typeOfExpression(expression)
            resultType = when (type) {
                is PascalType.Primitive, is PascalType.Named, is PascalType.Specialized -> type.presentableName
                else -> null
            } ?: return refuse("refactoring.extractRoutine.refuse.unknownType")
        }

        return PascalExtractAnalysis.Ready(selection, expression != null, routine, owner, classType, variables, types, resultType)
    }

    fun plan(analysis: PascalExtractAnalysis.Ready, name: String): PascalExtractPlan {
        val trimmed = name.trim()
        if (!PascalIdentifiers.isValidIdentifier(trimmed, analysis.selection.first())) {
            return PascalExtractPlan.Refused(PascalBundle.message("refactoring.extractRoutine.refuse.invalidName", trimmed))
        }
        if (collides(analysis, trimmed)) {
            return PascalExtractPlan.Refused(PascalBundle.message("refactoring.extractRoutine.refuse.collision", trimmed))
        }

        val file = analysis.selection.first().containingFile
        val text = file.text
        val edits = mutableListOf<PascalTextEdit>()
        val heading = PascalExtractRoutineText.heading(analysis, trimmed, owner = null)

        // The call, in place of the selection. The separator after the last statement stays with the list.
        val start = analysis.selection.first().textRange.startOffset
        val end = analysis.selection.last().textRange.endOffset
        edits += PascalTextEdit(start, PascalExtractRoutineText.call(analysis, trimmed), end - start)

        if (analysis.classType != null && analysis.owner != null) {
            // A method: declared private in the class, defined after the owner's last method.
            val declaration = PascalClassSections.sectionEdit(
                analysis.classType, PascalVisibility.PRIVATE, "private",
                listOf(PascalExtractRoutineText.memberDeclaration(analysis, trimmed)),
            )
            edits += PascalTextEdit(declaration.offset, declaration.text, declaration.length)
            val anchor = PascalClassSections.implementationAnchor(file, analysis.owner)
                ?: return PascalExtractPlan.Refused(PascalBundle.message("refactoring.extractRoutine.refuse.owner", analysis.owner))
            val indent = indentOfLine(text, analysis.routine!!.textRange.startOffset)
            edits += PascalTextEdit(anchor, "\n\n" + PascalExtractRoutineText.routine(analysis, trimmed, analysis.owner, indent))
        } else if (analysis.routine != null) {
            // A plain routine: right before the one it came from, so no forward declaration is needed.
            val wrapper = PascalDeletion.unitOf(analysis.routine)
            val lineStart = lineStartOf(text, wrapper.textRange.startOffset)
            val indent = indentOfLine(text, wrapper.textRange.startOffset)
            edits += PascalTextEdit(lineStart, PascalExtractRoutineText.routine(analysis, trimmed, null, indent) + "\n\n")
        } else {
            // A program's main block: before `begin`, with a blank line on each side.
            val block = PsiTreeUtil.getParentOfType(analysis.selection.first(), PascalBlock::class.java, true, PascalRoutineDecl::class.java)
                ?.let { generateSequence(it) { PsiTreeUtil.getParentOfType(it, PascalBlock::class.java) }.last() }
                ?: return PascalExtractPlan.Refused(PascalBundle.message("refactoring.extractRoutine.refuse.selection"))
            val lineStart = lineStartOf(text, block.textRange.startOffset)
            edits += PascalTextEdit(lineStart, "\n" + PascalExtractRoutineText.routine(analysis, trimmed, null, "") + "\n\n")
        }
        return PascalExtractPlan.Ready(edits, heading)
    }

    // ---------------------------------------------------------------- questions about the code

    private fun collides(analysis: PascalExtractAnalysis.Ready, name: String): Boolean {
        val key = name.toPascalKey()
        if (analysis.classType != null && analysis.owner != null) {
            if (PascalMemberExistence.of(analysis.classType, analysis.owner).declares(name)) return true
        }
        val origin = analysis.routine ?: analysis.selection.first()
        if (PascalScopes.resolve(origin, name) != null) return true
        val file = origin.containingFile
        return PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).any { it.name?.toPascalKey() == key }
    }

    /** The loop that a `break`/`continue` at [element] belongs to, if it is inside the selection. */
    private fun loopOf(element: PsiElement, selection: List<PsiElement>): PsiElement? {
        var current = element.parent
        while (current != null) {
            if (current is PascalForStatement || current is PascalWhileStatement || current is PascalRepeatStatement) {
                return current.takeIf { loop -> selection.any { PsiTreeUtil.isAncestor(it, loop, false) } }
            }
            if (selection.any { it === current }) return null
            current = current.parent
        }
        return null
    }

    /** The `begin … end.` of a program, when [element] is in it and in no routine. */
    private fun mainBlockOf(file: PsiFile, element: PsiElement): PsiElement? {
        if (file !is PascalFile) return null
        val block = PsiTreeUtil.getParentOfType(element, PascalBlock::class.java) ?: return null
        val outermost = generateSequence(block) { PsiTreeUtil.getParentOfType(it, PascalBlock::class.java) }.last()
        return outermost.takeIf { it.parent is PsiFile }
    }

    /**
     * The type a variable can be passed as, as written, or null when it cannot be named in a parameter
     * list: an inline record, enum, set or static array, a short string with a length, a pointer type.
     */
    private fun nameableTypeOf(declaration: PascalNamedElement): String? {
        val typeRef: PascalTypeRef = when (declaration) {
            is PascalVarDecl -> declaration.typeRef
            is PascalParameter -> declaration.typeRef
            else -> null
        } ?: return null
        val nameable = typeRef.simpleType?.let { simple ->
            simple.node.findChildByType(com.activemind.intellij.pascal.psi.PascalTypes.QUALIFIED_NAME) != null ||
                simple.node.findChildByType(com.activemind.intellij.pascal.psi.PascalTypes.STRING) != null
        } == true ||
            typeRef.specializedType != null ||
            (typeRef.arrayType?.let { array -> array.node.findChildByType(com.activemind.intellij.pascal.psi.PascalTypes.LBRACKET) == null && array.typeRef?.simpleType != null } == true)
        return typeRef.text.trim().takeIf { nameable }
    }

    private fun lineStartOf(text: String, offset: Int): Int {
        var i = offset
        while (i > 0 && text[i - 1] != '\n') i--
        return i
    }

    private fun indentOfLine(text: String, offset: Int): String {
        val start = lineStartOf(text, offset)
        return text.substring(start, offset).takeWhile { it == ' ' || it == '\t' }
    }

    private fun refuse(@PropertyKey(resourceBundle = "messages.PascalBundle") key: String, vararg args: Any) =
        PascalExtractAnalysis.Refused(PascalBundle.message(key, *args))
}
