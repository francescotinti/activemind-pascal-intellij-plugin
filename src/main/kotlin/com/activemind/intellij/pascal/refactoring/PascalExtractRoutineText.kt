package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.generate.PascalAccessorText
import com.activemind.intellij.pascal.util.toPascalKey

/**
 * The Pascal an extraction is written as.
 *
 * The new routine takes the indentation of the routine it came from — [indent] is the column of its
 * `procedure` keyword — and its body sits one level inside that, with the selected lines re-based: the
 * indentation they shared is replaced, the indentation they had beyond it is kept. The call replaces the
 * selection verbatim, with no trailing `;`: the separator after the last statement belongs to the list
 * and is already there.
 */
internal object PascalExtractRoutineText {

    private const val STEP = "  "

    fun heading(analysis: PascalExtractAnalysis.Ready, name: String, owner: String?): String = buildString {
        append(if (analysis.resultTypeText != null) "function " else "procedure ")
        owner?.let { append(it).append('.') }
        append(name)
        append(PascalChangeSignature.renderParameterList(parameterModels(analysis)))
        analysis.resultTypeText?.let { append(": ").append(it) }
        append(';')
    }

    /** `    procedure Name(…);` for the class body, at the member indentation the generators use. */
    fun memberDeclaration(analysis: PascalExtractAnalysis.Ready, name: String): String =
        PascalAccessorText.MEMBER_INDENT + heading(analysis, name, owner = null)

    fun routine(analysis: PascalExtractAnalysis.Ready, name: String, owner: String?, indent: String): String = buildString {
        append(indent).append(heading(analysis, name, owner)).append('\n')
        if (analysis.locals.isNotEmpty()) {
            append(indent).append("var\n")
            analysis.locals.forEach { local ->
                append(indent).append(STEP).append(local.name).append(": ").append(analysis.types.getValue(local.name.toPascalKey())).append(";\n")
            }
        }
        append(indent).append("begin\n")
        if (analysis.isExpression) {
            append(indent).append(STEP).append("Result := ").append(analysis.selection.single().text.trim()).append(";\n")
        } else {
            append(rebasedBody(analysis, indent + STEP))
        }
        append(indent).append("end;")
    }

    /** `Name(A, B)` — or just `Name` when there is nothing to pass. */
    fun call(analysis: PascalExtractAnalysis.Ready, name: String): String {
        val arguments = analysis.parameters.map { it.name }
        return if (arguments.isEmpty()) name else arguments.joinToString(", ", prefix = "$name(", postfix = ")")
    }

    private fun parameterModels(analysis: PascalExtractAnalysis.Ready): List<PascalParameterModel> =
        analysis.parameters.map { variable ->
            PascalParameterModel(
                name = variable.name,
                typeText = analysis.types.getValue(variable.name.toPascalKey()),
                modifier = if (variable.role == PascalFlowVariable.Role.VAR) PascalParameterModifier.VAR else PascalParameterModifier.NONE,
            )
        }

    /**
     * The selected statements, each line re-based on [bodyIndent], ending in `;` and a newline.
     *
     * The text is taken from the file between the first statement's start and the last one's end, so
     * comments and blank lines inside the selection travel with it. The first line has no indentation
     * of its own in that text — the selection starts at the statement — so it gets [bodyIndent] outright,
     * and the following lines lose the common indentation of the selection's lines before gaining it.
     */
    private fun rebasedBody(analysis: PascalExtractAnalysis.Ready, bodyIndent: String): String {
        val file = analysis.selection.first().containingFile.text
        val start = analysis.selection.first().textRange.startOffset
        val end = analysis.selection.last().textRange.endOffset
        val original = indentOfLine(file, start)
        val lines = file.substring(start, end).split('\n')

        val rest = lines.drop(1)
        val common = rest.filter { it.isNotBlank() }.minOfOrNull { line -> line.takeWhile { it == ' ' || it == '\t' }.length } ?: 0
        val shared = minOf(common, original.length)

        return buildString {
            append(bodyIndent).append(lines.first().trimEnd())
            rest.forEach { line ->
                append('\n')
                if (line.isNotBlank()) append(bodyIndent).append(line.drop(shared).trimEnd())
            }
            if (!endsWith(";")) append(';')
            append('\n')
        }
    }

    private fun indentOfLine(text: String, offset: Int): String {
        var i = offset
        while (i > 0 && text[i - 1] != '\n') i--
        return text.substring(i, offset).takeWhile { it == ' ' || it == '\t' }
    }
}
