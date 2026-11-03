package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.directives.PascalInactiveRanges
import com.activemind.intellij.pascal.psi.PascalDeclaration
import com.activemind.intellij.pascal.psi.PascalImplementationSection
import com.activemind.intellij.pascal.psi.PascalInterfaceSection
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.resolve.PascalDeclaredNames
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.openapi.editor.Document
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.xdebugger.XSourcePosition

/**
 * What the source says about a frame, for the Variables view (1.39.0).
 *
 * [localNames] maps each name GDB may print for a local — upper-cased or not, as fpc's DWARF has it — to
 * the name as written in the routine: parameters, `var`s, `Result`. [globals] are the `var`s of the file
 * the frame is in, in declaration order: a `program`'s variables are globals, which `-stack-list-variables`
 * never lists, so without them the Variables view of a program's main body is empty.
 */
class PascalFrameContext(val localNames: Map<String, String>, val globals: List<String>) {
    companion object {
        val EMPTY = PascalFrameContext(emptyMap(), emptyList())
    }
}

/** Reads a [PascalFrameContext] from the PSI. Call under a read action, never on the EDT. */
object PascalFrameContexts {

    fun of(project: Project, position: XSourcePosition?): PascalFrameContext {
        val anchor = anchorFor(project, position) ?: return PascalFrameContext.EMPTY
        return PascalFrameContext(localNamesAround(anchor), globalsOf(anchor.containingFile))
    }

    /** An element at the frame's line in the real file: the scope the names are resolved from. */
    fun anchorFor(project: Project, position: XSourcePosition?): PsiElement? {
        val file = position?.file ?: return null
        val psiFile = PsiManager.getInstance(project).findFile(file) ?: return null
        val document = PsiDocumentManager.getInstance(project).getDocument(psiFile) ?: return null
        return anchorAt(psiFile, document, position.line)
    }

    /**
     * The one rule for "the scope of a line" (1.43.0): the leaf at the last non-blank character, so it sits
     * inside the statement, not after it. The evaluator, the breakpoint handler and the expression editor's
     * code fragment all resolve from this leaf, and therefore agree.
     */
    fun anchorAt(psiFile: PsiFile, document: Document, line: Int): PsiElement? {
        if (line < 0 || line >= document.lineCount) return null
        val lineStart = document.getLineStartOffset(line)
        var offset = document.getLineEndOffset(line)
        while (offset > lineStart && document.charsSequence[offset - 1].isWhitespace()) offset--
        return psiFile.findElementAt((offset - 1).coerceAtLeast(lineStart))
    }

    /** The routine around [anchor]: its parameters, its `var`s and `Result`, keyed case-insensitively. */
    fun localNamesAround(anchor: PsiElement): Map<String, String> {
        val routine = PsiTreeUtil.getParentOfType(anchor, PascalRoutineDecl::class.java, false)
            ?.takeIf { it.block != null }
            ?: return emptyMap()
        val names = LinkedHashMap<String, String>()
        routine.routineHeading?.parameterList?.parameterList?.forEach { parameter ->
            PascalDeclaredNames.of(parameter).forEach { names[it.lowercase()] = it }
        }
        routine.declarationList.forEach { declaration ->
            declaration.varSection?.varDeclList?.forEach { varDecl ->
                PascalDeclaredNames.of(varDecl).forEach { names[it.lowercase()] = it }
            }
        }
        if (routine.routineHeading?.typeRef != null) names["result"] = "Result"
        return names
    }

    /** The file-level `var`s of a program or a unit (interface and implementation), live branches only. */
    fun globalsOf(file: PsiFile?): List<String> {
        if (file == null) return emptyList()
        val declarations = buildList {
            file.children.forEach { child ->
                when (child) {
                    is PascalDeclaration -> add(child)
                    is PascalInterfaceSection -> addAll(child.declarationList)
                    is PascalImplementationSection -> addAll(child.declarationList)
                }
            }
        }
        return declarations
            .filterNot { PascalInactiveRanges.isInactive(it) }
            .flatMap { declaration ->
                declaration.varSection?.varDeclList.orEmpty()
                    .filterNot { PascalInactiveRanges.isInactive(it) }
                    .flatMap { PascalDeclaredNames.of(it) }
            }
    }
}
