package com.activemind.intellij.pascal.completion

import com.activemind.intellij.pascal.psi.PascalConstDecl
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalParameter
import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.activemind.intellij.pascal.resolve.PascalScopes
import com.intellij.codeInsight.completion.CompletionContributor
import com.intellij.codeInsight.completion.CompletionParameters
import com.intellij.codeInsight.completion.CompletionProvider
import com.intellij.codeInsight.completion.CompletionResultSet
import com.intellij.codeInsight.completion.CompletionType
import com.intellij.codeInsight.lookup.LookupElement
import com.intellij.codeInsight.lookup.LookupElementBuilder
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.openapi.project.DumbAware
import com.intellij.patterns.PlatformPatterns
import com.intellij.psi.PsiElement
import com.intellij.util.ProcessingContext

/**
 * Code completion.
 *
 * Level 1 offers contextual keywords, level 2 the lexical scope (parameters, locals, nested
 * routines) and level 3 the file's top-level declarations — the ordering required by
 * CLAUDE.md §13.1. Type-aware and member completion need the type system and are not claimed here.
 *
 * `DumbAware` on purpose: everything comes from the local PSI, so it keeps working while the
 * project is being indexed (§13.2).
 */
class PascalCompletionContributor : CompletionContributor(), DumbAware {

    init {
        extend(
            CompletionType.BASIC,
            PlatformPatterns.psiElement().withLanguage(com.activemind.intellij.pascal.lang.PascalLanguage),
            PascalCompletionProvider(),
        )
    }
}

private class PascalCompletionProvider : CompletionProvider<CompletionParameters>() {

    override fun addCompletions(
        parameters: CompletionParameters,
        context: ProcessingContext,
        result: CompletionResultSet,
    ) {
        val position = parameters.position

        // Inside comments, directives and string literals completion would be noise.
        if (position.isInsideNonCodeToken()) return

        // After a dot only members of the receiver make sense: offering the whole scope there
        // would bury the useful suggestions (CLAUDE.md §13.1 level 4).
        // Inside a `uses` clause only unit names make sense. Offering locals, keywords and builtins
        // there would bury the one useful answer under a hundred irrelevant ones.
        if (isInsideUsesClause(position)) {
            addUnitNames(position, result)
            return
        }

        val receiver = receiverBeforeDot(position)
        if (receiver != null) {
            addMembers(receiver, result)
            return
        }

        addScopeDeclarations(position, result)
        addBuiltins(result)
        addKeywords(position, result)
        // Last, and ranked last: what the file does not import yet, chiefly the standard library.
        PascalLibraryCompletion.addTo(position, result)
    }

    private fun isInsideUsesClause(position: PsiElement): Boolean =
        com.intellij.psi.util.PsiTreeUtil.getParentOfType(
            position,
            com.activemind.intellij.pascal.psi.PascalUsesClause::class.java,
        ) != null

    /**
     * Unit names available to import.
     *
     * `PascalUsesItemMixin.getVariants()` already returns these, but reference variants are not merged
     * into completion for this element — measured, not assumed: the popup was empty. The contributor is
     * the mechanism that works, which is the same conclusion reached for identifier references.
     *
     * The unit being edited is excluded: a unit cannot use itself.
     */
    private fun addUnitNames(position: PsiElement, result: CompletionResultSet) {
        val file = position.containingFile?.originalFile ?: return
        val own = com.intellij.psi.util.PsiTreeUtil
            .findChildOfType(file, com.activemind.intellij.pascal.psi.PascalUnitHeader::class.java)
            ?.name
            ?.toPascalKey()

        com.activemind.intellij.pascal.resolve.PascalUnitResolver
            // allScope, not projectScope: the standard library is a library, and offering everything
            // except the units the user most wants to import would be a strange kind of help.
            .availableUnitNames(file.project, com.intellij.psi.search.GlobalSearchScope.allScope(file.project))
            .filter { it.toPascalKey() != own }
            // De-duplicated by key: two files may legitimately be indexed under one unit name while a
            // rename is half-finished, and the same name twice in a popup reads as a bug.
            .distinctBy { it.toPascalKey() }
            .forEach { result.addElement(LookupElementBuilder.create(it).withTypeText("unit")) }
    }

    /**
     * The expression before a `.` immediately left of the caret, if any.
     *
     * Returns the identifier LEAF, not its parent. A chain such as `O.Inner.` is one flat
     * `postfixExpr`, so the parent would be the whole expression — including the dummy identifier the
     * platform inserts at the caret during completion. Member lookup would then search for that
     * dummy name and find nothing, leaving the popup empty for every chain longer than one link. The
     * leaf says precisely which link the caret sits behind.
     */
    private fun receiverBeforeDot(position: PsiElement): PsiElement? {
        val dot = com.intellij.psi.util.PsiTreeUtil.prevVisibleLeaf(position)
        if (dot?.node?.elementType != PascalTypes.DOT) return null

        val leaf = com.intellij.psi.util.PsiTreeUtil.prevVisibleLeaf(dot) ?: return null
        return if (leaf.node?.elementType == PascalTypes.IDENTIFIER) leaf else leaf.parent
    }

    private fun addMembers(receiver: PsiElement, result: CompletionResultSet) {
        com.activemind.intellij.pascal.resolve.PascalMemberResolution
            .membersOfReceiver(receiver)
            .forEach { member ->
                // One element, possibly several names: `X, Y: Integer` must offer both, or half the
                // fields of an ordinary record are invisible.
                com.activemind.intellij.pascal.resolve.PascalDeclaredNames.of(member).forEach { name ->
                    result.addElement(
                        LookupElementBuilder.create(name)
                            .withTailText(member.signatureOrEmpty(), true)
                            .withTypeText(member.typeTextForCompletion())
                    )
                }
            }
    }

    /**
     * Locals first: they are what the author is most likely to mean (CLAUDE.md §13.2).
     *
     * Within that, a declaration whose type matches the expected one is promoted (§13.1 level 5). Ranking
     * only — never filtering: a wrong guess must cost the user a worse ordering, not a missing candidate.
     */
    private fun addScopeDeclarations(position: PsiElement, result: CompletionResultSet) {
        val expected = PascalExpectedType.at(position)
        PascalScopes.completionCandidates(position).forEach { declaration ->
            com.activemind.intellij.pascal.resolve.PascalDeclaredNames.of(declaration).forEach { name ->
            val element = LookupElementBuilder.create(name)
                    .withTailText(declaration.signatureOrEmpty(), true)
                    .withTypeText(declaration.typeTextForCompletion())
                    .withInsertHandler { ctx, _ ->
                        if (declaration is PascalRoutineDecl && declaration.takesArguments()) {
                            // Only add parentheses when the routine actually has parameters:
                            // Pascal calls a parameterless routine without them.
                            ctx.document.insertString(ctx.tailOffset, "()")
                            ctx.editor.caretModel.moveToOffset(ctx.tailOffset - 1)
                        }
                    }
            result.addElement(prioritise(element, declaration, expected))
            }
        }
    }

    /**
     * Lifts a candidate whose type matches what the position expects.
     *
     * `PrioritizedLookupElement` is the platform's own ranking channel, so this cooperates with the
     * ordering the IDE already applies rather than fighting it. A candidate whose type does not match, or
     * whose type is unknown, keeps its natural place — nothing is ever pushed down or removed.
     */
    private fun prioritise(
        element: LookupElementBuilder,
        declaration: com.activemind.intellij.pascal.psi.PascalNamedElement,
        expected: com.activemind.intellij.pascal.types.PascalType?,
    ): com.intellij.codeInsight.lookup.LookupElement {
        if (expected == null) return element
        val actual = com.activemind.intellij.pascal.types.PascalTypeInference
            .typeOfDeclaration(declaration as PsiElement)
        if (actual.presentableName != expected.presentableName) return element
        return com.intellij.codeInsight.completion.PrioritizedLookupElement.withPriority(element, 100.0)
    }

    /**
     * Names the compiler provides without any `uses` clause (§12.7, §13.1 level 1).
     *
     * Offered after the scope declarations, never before: a local called `Copy` must outrank the intrinsic
     * of the same name, because the local is what the code at the caret actually means.
     *
     * Presented in the canonical Pascal casing rather than the normalised key — `WriteLn`, not `writeln` —
     * since the key exists for lookup, not for reading.
     */
    private fun addBuiltins(result: CompletionResultSet) {
        com.activemind.intellij.pascal.resolve.PascalBuiltins.presentableNames().forEach { name ->
            result.addElement(
                LookupElementBuilder.create(name)
                    .withTypeText("builtin")
                    .withCaseSensitivity(false),
            )
        }
    }

    private fun addKeywords(position: PsiElement, result: CompletionResultSet) {
        keywordsFor(position).forEach { keyword ->
            result.addElement(LookupElementBuilder.create(keyword).bold().withTypeText("keyword"))
        }
    }

    /**
     * Keywords that can legally start a construct at this position.
     *
     * Statement keywords are only offered inside a block; section keywords only outside one.
     * Offering everything everywhere is worse than offering less.
     */
    private fun keywordsFor(position: PsiElement): List<String> {
        val insideBlock = position.parents().any { it.node?.elementType == PascalTypes.BLOCK }
        return if (insideBlock) STATEMENT_KEYWORDS else DECLARATION_KEYWORDS
    }

    private fun PsiElement.parents(): Sequence<PsiElement> = generateSequence(this) { it.parent }

    private fun PsiElement.isInsideNonCodeToken(): Boolean {
        val type = node?.elementType ?: return false
        return type == PascalTypes.LINE_COMMENT || type == PascalTypes.BLOCK_COMMENT ||
            type == PascalTypes.COMPILER_DIRECTIVE || type == PascalTypes.STRING_LITERAL
    }

    /**
     * What the routine takes, shown next to its name (CLAUDE.md §13.2).
     *
     * The popup used to say only "routine", which answers a question nobody was asking: the reason to
     * look at a list of routines is to find out what each one wants. Non-routines have no signature and
     * contribute nothing here.
     */
    private fun PascalNamedElement.signatureOrEmpty(): String =
        if (this is PascalRoutineDecl) PascalSignatures.parameters(this) else ""

    /**
     * A function shows what it returns; everything else shows what it is.
     *
     * The return type is the more useful of the two for a function — that it is a function is already
     * plain from the parentheses beside it.
     */
    private fun PascalNamedElement.typeTextForCompletion(): String =
        (this as? PascalRoutineDecl)?.let(PascalSignatures::returnType) ?: describeKind()

    private fun PascalNamedElement.describeKind(): String = when (this) {
        is PascalRoutineDecl -> "routine"
        is PascalTypeDecl -> "type"
        is PascalConstDecl -> "const"
        is PascalVarDecl -> "var"
        is PascalFieldDecl -> "field"
        is PascalPropertyDecl -> "property"
        is PascalParameter -> "parameter"
        else -> ""
    }

    private fun PascalRoutineDecl.takesArguments(): Boolean =
        routineHeading?.parameterList?.parameterList?.isNotEmpty() == true

    private companion object {
        val STATEMENT_KEYWORDS = listOf(
            "begin", "end", "if", "then", "else", "case", "of", "for", "to", "downto",
            "while", "do", "repeat", "until", "with", "try", "except", "finally",
            "raise", "inherited", "nil", "not", "and", "or", "xor", "div", "mod",
        )
        val DECLARATION_KEYWORDS = listOf(
            "unit", "program", "library", "interface", "implementation", "initialization",
            "finalization", "uses", "const", "type", "var", "threadvar", "resourcestring",
            "procedure", "function", "constructor", "destructor", "property", "class",
            "record", "object", "array", "set", "packed", "begin", "end",
        )
    }
}
