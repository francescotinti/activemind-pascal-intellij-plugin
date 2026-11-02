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

    /**
     * Spacing, taken from the Code Style page rather than fixed here.
     *
     * The page already offered these switches; the builder ignored them, so every one of them was
     * decorative. A setting that is shown and does nothing is worse than one that is not offered: the
     * user changes it, sees no effect, and stops trusting the page.
     */
    private fun createSpacingBuilder(settings: CodeStyleSettings): SpacingBuilder {
        val common = settings.getCommonSettings(PascalLanguage)

        return SpacingBuilder(settings, PascalLanguage)
            // Separators. A space before `;` or `,` is wrong in every Pascal style guide there is, so
            // only the ones the page offers are configurable.
            .before(PascalTypes.SEMI).none()
            .before(PascalTypes.COMMA).spaceIf(common.SPACE_BEFORE_COMMA)
            .after(PascalTypes.COMMA).spaceIf(common.SPACE_AFTER_COMMA)
            .before(PascalTypes.COLON).spaceIf(common.SPACE_BEFORE_COLON)
            .after(PascalTypes.COLON).spaceIf(common.SPACE_AFTER_COLON)
            .around(com.activemind.intellij.pascal.psi.PascalTokenSets.ASSIGNMENT_OPERATORS).spaceIf(common.SPACE_AROUND_ASSIGNMENT_OPERATORS)
            .around(PascalTypes.EQ).spaceIf(common.SPACE_AROUND_EQUALITY_OPERATORS)
            .around(PascalTypes.NEQ).spaceIf(common.SPACE_AROUND_EQUALITY_OPERATORS)
            // Generic brackets FIRST: `SpacingBuilder` is first-match-wins, and in a type-parameter
            // or type-argument list `<` and `>` are brackets, not comparison operators. Without
            // these the operator spacing below turns `TList<Integer>` into `TList < Integer >`,
            // which does not compile — so they are not configurable either.
            //
            // The gap between a name and its `<` is a pair of (identifier, TYPE_ARGUMENTS), not a pair
            // involving `<` at all: the bracket is inside the argument list, so a rule keyed on the
            // token never sees this boundary and `TArchivio < TCliente >` kept its left-hand space.
            .before(PascalTypes.TYPE_ARGUMENTS).none()
            .before(PascalTypes.TYPE_PARAM_LIST).none()
            .aroundInside(PascalTypes.LT, PascalTypes.TYPE_PARAM_LIST).none()
            .aroundInside(PascalTypes.GT, PascalTypes.TYPE_PARAM_LIST).none()
            .aroundInside(PascalTypes.LT, PascalTypes.TYPE_ARGUMENTS).none()
            .aroundInside(PascalTypes.GT, PascalTypes.TYPE_ARGUMENTS).none()
            .around(PascalTypes.LT).spaceIf(common.SPACE_AROUND_RELATIONAL_OPERATORS)
            .around(PascalTypes.GT).spaceIf(common.SPACE_AROUND_RELATIONAL_OPERATORS)
            .around(PascalTypes.LE).spaceIf(common.SPACE_AROUND_RELATIONAL_OPERATORS)
            .around(PascalTypes.GE).spaceIf(common.SPACE_AROUND_RELATIONAL_OPERATORS)
            .around(PascalTypes.PLUS).spaceIf(common.SPACE_AROUND_ADDITIVE_OPERATORS)
            .around(PascalTypes.MINUS).spaceIf(common.SPACE_AROUND_ADDITIVE_OPERATORS)
            .around(PascalTypes.STAR).spaceIf(common.SPACE_AROUND_MULTIPLICATIVE_OPERATORS)
            .around(PascalTypes.SLASH).spaceIf(common.SPACE_AROUND_MULTIPLICATIVE_OPERATORS)
            .after(PascalTypes.LPAREN).none()
            .before(PascalTypes.RPAREN).none()
            .after(PascalTypes.LBRACKET).none()
            .before(PascalTypes.RBRACKET).none()
            // '.' and '^' bind tightly to their operand.
            .around(PascalTypes.DOT).none()
            .before(PascalTypes.CARET).none()
    }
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

        // The keywords that frame a construct sit at the construct's own level; what they enclose
        // indents once. Listing them is what keeps `finally` and `until` from drifting right along with
        // the statements they close.
        if (FRAMING_KEYWORDS.contains(type) || isVisibilityMarker()) return Indent.getNoneIndent()

        if (parentType != null && CONTINUING_PARENTS.contains(parentType)) {
            return Indent.getContinuationWithoutFirstIndent()
        }

        return if (parentType != null && INDENTING_PARENTS.contains(parentType)) {
            Indent.getNormalIndent()
        } else {
            Indent.getNoneIndent()
        }
    }

    /**
     * Whether this block is a member that says nothing but `private` or `public`.
     *
     * The marker is wrapped in a `MEMBER_DECL` like every other member, so testing the node's own type
     * would never see it — which is why adding the visibility section to the framing set alone left the
     * markers indented alongside the members they govern.
     */
    private fun isVisibilityMarker(): Boolean {
        if (myNode.elementType == PascalTypes.VISIBILITY_SECTION) return true
        if (myNode.elementType != PascalTypes.MEMBER_DECL) return false
        return myNode.firstChildNode?.elementType == PascalTypes.VISIBILITY_SECTION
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

    private companion object {

        /**
         * Nodes that belong to the level of the construct they open, close or divide.
         *
         * `else`, `finally`, `except` and `until` are the ones that matter: each is a child of the
         * statement whose body indents, so without this they would be pushed in alongside the body and
         * a reformat would produce something no Pascal programmer writes.
         *
         * A visibility marker is here for the same reason and by the same convention every Pascal
         * editor follows: `private` sits with `class` and `end`, and the members it governs sit one
         * level in from it.
         */
        val FRAMING_KEYWORDS = com.intellij.psi.tree.TokenSet.create(
            PascalTypes.VISIBILITY_SECTION,
            PascalTypes.BEGIN, PascalTypes.END,
            PascalTypes.INTERFACE, PascalTypes.IMPLEMENTATION,
            PascalTypes.INITIALIZATION, PascalTypes.FINALIZATION,
            PascalTypes.CONST, PascalTypes.TYPE, PascalTypes.VAR,
            PascalTypes.THREADVAR, PascalTypes.RESOURCESTRING, PascalTypes.LABEL,
            PascalTypes.RECORD, PascalTypes.CLASS, PascalTypes.OBJECT,
            PascalTypes.USES,
            PascalTypes.TRY, PascalTypes.EXCEPT, PascalTypes.FINALLY,
            PascalTypes.REPEAT, PascalTypes.UNTIL,
            PascalTypes.CASE, PascalTypes.OF,
            PascalTypes.IF, PascalTypes.THEN, PascalTypes.ELSE,
            PascalTypes.WHILE, PascalTypes.FOR, PascalTypes.WITH, PascalTypes.DO,
            PascalTypes.ON,
            // A closing bracket left on its own line belongs to the line that opened it, not to the
            // arguments in between.
            PascalTypes.RPAREN, PascalTypes.RBRACKET,
        )

        /**
         * Constructs whose children indent one level.
         *
         * The statement forms are the addition that matters. Before them the formatter indented
         * `begin`/`end` and the declaration sections and nothing else, so a statement inside a `try`,
         * a `case`, a `repeat` or an unbraced `if` kept whatever indentation it happened to arrive
         * with — which is to say, reformatting a real program left most of it untouched.
         */
        val INDENTING_PARENTS = com.intellij.psi.tree.TokenSet.create(
            PascalTypes.BLOCK,
            PascalTypes.CONST_SECTION,
            PascalTypes.TYPE_SECTION,
            PascalTypes.VAR_SECTION,
            PascalTypes.RECORD_TYPE,
            PascalTypes.CLASS_TYPE,
            PascalTypes.INTERFACE_SECTION,
            PascalTypes.IMPLEMENTATION_SECTION,
            PascalTypes.USES_CLAUSE,
            PascalTypes.TRY_STATEMENT,
            PascalTypes.CASE_STATEMENT,
            PascalTypes.REPEAT_STATEMENT,
            PascalTypes.IF_STATEMENT,
            PascalTypes.WHILE_STATEMENT,
            PascalTypes.FOR_STATEMENT,
            PascalTypes.WITH_STATEMENT,
            // CASE_ITEM is deliberately absent: a branch's statement almost always sits on the same
            // line as its label, and indenting the item's children put the label itself two levels in.
            PascalTypes.EXCEPT_HANDLER,
        )

        /**
         * Constructs whose continuation lines indent, while their first line does not.
         *
         * A declaration split over several lines — a property whose accessors are written underneath
         * it, a type alias whose `specialize` sits on the next line — reads as one thing only if the
         * continuation is set in. `getContinuationWithoutFirstIndent` is the platform's expression of
         * exactly that: the first line keeps the declaration's own indent, the rest step in.
         */
        val CONTINUING_PARENTS = com.intellij.psi.tree.TokenSet.create(
            PascalTypes.TYPE_DECL,
            PascalTypes.PROPERTY_DECL,
            PascalTypes.ARGUMENT_LIST,
        )
    }
}

