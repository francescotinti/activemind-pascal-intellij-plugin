package com.activemind.intellij.pascal.formatter

import com.activemind.intellij.pascal.lang.PascalLanguage
import com.activemind.intellij.pascal.psi.PascalTokenSets
import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.formatting.Alignment
import com.intellij.formatting.Block
import com.intellij.formatting.ChildAttributes
import com.intellij.formatting.FormattingContext
import com.intellij.formatting.FormattingModel
import com.intellij.formatting.FormattingModelBuilder
import com.intellij.formatting.FormattingModelProvider
import com.intellij.formatting.Indent
import com.intellij.formatting.Spacing
import com.intellij.formatting.SpacingBuilder
import com.intellij.formatting.Wrap
import com.intellij.lang.ASTNode
import com.intellij.psi.codeStyle.CodeStyleSettings
import com.intellij.psi.formatter.common.AbstractBlock

class PascalFormattingModelBuilder : FormattingModelBuilder {

    override fun createModel(formattingContext: FormattingContext): FormattingModel {
        val settings = formattingContext.codeStyleSettings
        return FormattingModelProvider.createFormattingModelForPsiFile(
            formattingContext.containingFile,
            PascalBlock(formattingContext.node, null, null, createSpacingBuilder(settings)),
            settings,
        )
    }

    private fun createSpacingBuilder(settings: CodeStyleSettings): SpacingBuilder =
        SpacingBuilder(settings, PascalLanguage)
            // No space before the separators, one after — the ordinary Pascal convention.
            .before(PascalTypes.SEMI).none()
            .before(PascalTypes.COMMA).none()
            .after(PascalTypes.COMMA).spaces(1)
            .before(PascalTypes.COLON).none()
            .after(PascalTypes.COLON).spaces(1)
            .around(PascalTypes.ASSIGN).spaces(1)
            .around(PascalTypes.EQ).spaces(1)
            .around(PascalTypes.NEQ).spaces(1)
            // Generic brackets FIRST: `SpacingBuilder` is first-match-wins, and in a type-parameter
            // or type-argument list `<` and `>` are brackets, not comparison operators. Without
            // these four rules the operator spacing below turns `TList<Integer>` into
            // `TList < Integer >`, which does not compile.
            .aroundInside(PascalTypes.LT, PascalTypes.TYPE_PARAM_LIST).none()
            .aroundInside(PascalTypes.GT, PascalTypes.TYPE_PARAM_LIST).none()
            .aroundInside(PascalTypes.LT, PascalTypes.TYPE_ARGUMENTS).none()
            .aroundInside(PascalTypes.GT, PascalTypes.TYPE_ARGUMENTS).none()
            .around(PascalTypes.LT).spaces(1)
            .around(PascalTypes.GT).spaces(1)
            .around(PascalTypes.LE).spaces(1)
            .around(PascalTypes.GE).spaces(1)
            .around(PascalTypes.PLUS).spaces(1)
            .around(PascalTypes.MINUS).spaces(1)
            .around(PascalTypes.STAR).spaces(1)
            .around(PascalTypes.SLASH).spaces(1)
            .after(PascalTypes.LPAREN).none()
            .before(PascalTypes.RPAREN).none()
            .after(PascalTypes.LBRACKET).none()
            .before(PascalTypes.RBRACKET).none()
            // '.' and '^' bind tightly to their operand.
            .around(PascalTypes.DOT).none()
            .before(PascalTypes.CARET).none()
}

/**
 * Formatting block.
 *
 * Deliberately conservative (CLAUDE.md §10.7): it indents and normalises spacing but never
 * reorders nodes, so comments and compiler directives keep their logical position and string
 * contents are untouched.
 */
class PascalBlock(
    node: ASTNode,
    wrap: Wrap?,
    alignment: Alignment?,
    private val spacingBuilder: SpacingBuilder,
) : AbstractBlock(node, wrap, alignment) {

    override fun buildChildren(): MutableList<Block> {
        val blocks = mutableListOf<Block>()
        var child = myNode.firstChildNode
        while (child != null) {
            if (child.textLength > 0 && child.elementType != com.intellij.psi.TokenType.WHITE_SPACE) {
                blocks += PascalBlock(child, null, null, spacingBuilder)
            }
            child = child.treeNext
        }
        return blocks
    }

    override fun getIndent(): Indent {
        val parentType = myNode.treeParent?.elementType
        val type = myNode.elementType

        // Section and block keywords sit at their parent's level; their contents indent once.
        if (type == PascalTypes.BEGIN || type == PascalTypes.END ||
            type == PascalTypes.INTERFACE || type == PascalTypes.IMPLEMENTATION ||
            type == PascalTypes.CONST || type == PascalTypes.TYPE || type == PascalTypes.VAR ||
            type == PascalTypes.RECORD || type == PascalTypes.CLASS
        ) {
            return Indent.getNoneIndent()
        }

        return when (parentType) {
            PascalTypes.BLOCK,
            PascalTypes.CONST_SECTION,
            PascalTypes.TYPE_SECTION,
            PascalTypes.VAR_SECTION,
            PascalTypes.RECORD_TYPE,
            PascalTypes.CLASS_TYPE,
            PascalTypes.INTERFACE_SECTION,
            PascalTypes.IMPLEMENTATION_SECTION,
            -> Indent.getNormalIndent()

            else -> Indent.getNoneIndent()
        }
    }

    override fun getChildAttributes(newChildIndex: Int): ChildAttributes =
        ChildAttributes(Indent.getNormalIndent(), null)

    override fun getSpacing(child1: Block?, child2: Block): Spacing? {
        // Never touch spacing next to a directive: moving it could change which code is active.
        if (child1 is PascalBlock && child1.node.elementType == PascalTypes.COMPILER_DIRECTIVE) return null
        if (child2 is PascalBlock && child2.node.elementType == PascalTypes.COMPILER_DIRECTIVE) return null
        if (child1 is PascalBlock && PascalTokenSets.COMMENTS.contains(child1.node.elementType)) return null
        return spacingBuilder.getSpacing(this, child1, child2)
    }

    override fun isLeaf(): Boolean = myNode.firstChildNode == null
}
