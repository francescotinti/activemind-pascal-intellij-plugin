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
 * CLAUDE.md §13.1. After a `.` only the receiver's members are offered (level 4), through the type system.
 *
 * Every lookup built from a declaration carries it (`LookupElement.psiElement`, 1.34.0): that is what the
 * documentation card beside the popup reads, through the same `PsiDocumentationTargetProvider` as Ctrl+Q.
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
        addBuiltins(result, position)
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
        // After a call — `A.F(x).`, `F(x).`, `TFoo(x).` — the receiver is what the call returns, and the link
        // that says so is the name called: the leaf before the argument list (1.49.0). The `)` itself has the
        // argument list for a parent, which names nothing, and the popup stayed empty after every call.
        val arguments = leaf.parent?.takeIf {
            leaf.node?.elementType == PascalTypes.RPAREN && it.node?.elementType == PascalTypes.ARGUMENT_LIST
        }
        if (arguments != null) {
            val callee = com.intellij.psi.util.PsiTreeUtil.prevVisibleLeaf(arguments.firstChild ?: arguments)
            if (callee?.node?.elementType == PascalTypes.IDENTIFIER) return callee
        }
        return if (leaf.node?.elementType == PascalTypes.IDENTIFIER) leaf else leaf.parent
    }

    private fun addMembers(receiver: PsiElement, result: CompletionResultSet) {
        com.activemind.intellij.pascal.resolve.PascalMemberResolution
            .membersOfReceiver(receiver)
            .forEach { member ->
                // One element, possibly several names: `X, Y: Integer` must offer both, or half the
                // fields of an ordinary record are invisible.
                com.activemind.intellij.pascal.resolve.PascalDeclaredNames.of(member).forEach { name ->
                    result.addElement(lookupFor(member, name))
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
                result.addElement(prioritise(lookupFor(declaration, name), declaration, expected))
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
    private fun addBuiltins(result: CompletionResultSet, position: PsiElement) {
        // The compiler decides which they are (ADR-0005): `Int32` under Blaise, `Integer` under fpc — and the
        // file's own compiler before the project's: a page gets its interpreter's, never `WriteLn` (1.49.0).
        val builtins = position.ownCompiler()?.builtins
            ?: com.activemind.intellij.pascal.toolchain.PascalCompilerDriver.forProject(position.project).builtins
        builtins.presentableNames().forEach { name ->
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
        // A debugger fragment is an expression: operators and literals, never `program` or `begin` (1.43.0).
        if ((position.containingFile as? com.activemind.intellij.pascal.psi.PascalFile)?.isDebuggerFragment == true) return EXPRESSION_KEYWORDS
        position.ownCompiler()?.let { return it.keywords }
        val insideBlock = position.parents().any { it.node?.elementType == PascalTypes.BLOCK }
        return com.activemind.intellij.pascal.toolchain.PascalCompilerDriver.forProject(position.project)
            .completionKeywords(if (insideBlock) STATEMENT_KEYWORDS else DECLARATION_KEYWORDS, insideBlock)
    }

    private fun PsiElement.ownCompiler(): com.activemind.intellij.pascal.resolve.PascalFileCompiler? =
        (containingFile?.originalFile as? com.activemind.intellij.pascal.psi.PascalFile)?.ownCompiler

    private fun PsiElement.parents(): Sequence<PsiElement> = generateSequence(this) { it.parent }

    private fun PsiElement.isInsideNonCodeToken(): Boolean {
        val type = node?.elementType ?: return false
        return type == PascalTypes.LINE_COMMENT || type == PascalTypes.BLOCK_COMMENT ||
            type == PascalTypes.COMPILER_DIRECTIVE || type == PascalTypes.EMBED_DIRECTIVE || type == PascalTypes.STRING_LITERAL
    }

    /**
     * One lookup for one name of a declaration: the declaration itself as the element (for the documentation
     * card and navigation), its icon, what it takes, what it is or returns, and `()` on insertion only when the
     * routine actually has parameters — Pascal calls a parameterless routine without them (SPEC §13.2).
     */
    private fun lookupFor(declaration: PascalNamedElement, name: String): LookupElementBuilder =
        LookupElementBuilder.create(declaration as PsiElement, name)
            .withIcon(com.activemind.intellij.pascal.navigation.PascalStructureIcons.forDeclaration(declaration))
            .withTailText(declaration.signatureOrEmpty(), true)
            .withTypeText(declaration.typeTextForCompletion())
            .withInsertHandler { ctx, _ ->
                if (declaration is PascalRoutineDecl && declaration.takesArguments()) {
                    ctx.document.insertString(ctx.tailOffset, "()")
                    ctx.editor.caretModel.moveToOffset(ctx.tailOffset - 1)
                    // The caret now sits where the arguments go: ask for Parameter Info, as typing `(` would
                    // (1.35.0). Nothing was typed, so no typed handler will — Java's insert handler does the same.
                    com.intellij.codeInsight.AutoPopupController.getInstance(ctx.project)
                        .autoPopupParameterInfo(ctx.editor, declaration)
                }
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
     * A function shows what it returns; a field, property, variable or parameter shows its declared type
     * (1.34.0 — `Int64`, not `field`: the reason to look at a member list is to learn what each one holds);
     * everything else shows what it is.
     */
    private fun PascalNamedElement.typeTextForCompletion(): String =
        (this as? PascalRoutineDecl)?.let(PascalSignatures::returnType)
            ?: declaredTypeText()
            ?: describeKind()

    private fun PascalNamedElement.declaredTypeText(): String? = when (this) {
        is PascalFieldDecl -> typeRef?.text
        is PascalPropertyDecl -> typeRef?.text
        is PascalVarDecl -> typeRef?.text
        is PascalParameter -> typeRef?.text
        else -> null
    }?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() }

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
        /** What can appear inside an expression: the keywords a debugger fragment offers (1.43.0). */
        val EXPRESSION_KEYWORDS = listOf(
            "and", "or", "not", "xor", "div", "mod", "shl", "shr", "in", "is", "as", "nil", "true", "false", "inherited",
        )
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
