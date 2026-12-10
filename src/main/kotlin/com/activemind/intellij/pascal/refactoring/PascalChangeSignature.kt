package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalParameter
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.impl.PascalAncestorRefMixin
import com.activemind.intellij.pascal.resolve.PascalDeclaredNames
import com.activemind.intellij.pascal.types.PascalHeritageResolver
import com.activemind.intellij.pascal.types.PascalMembers
import com.activemind.intellij.pascal.types.PascalType
import com.activemind.intellij.pascal.types.PascalTypeInference
import com.activemind.intellij.pascal.util.PascalIdentifiers
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil

/**
 * The decisions of Change Signature, with nothing written: what a routine's signature is, what the new one
 * reads as, which routine the change really belongs to, and what makes a request invalid.
 *
 * Text, not PSI, for the same reason every generator here works in text (`PascalImplementRoutineFix`):
 * the heading is rebuilt from the model and replaces the old parameter list verbatim, so nothing drifts
 * except what the user changed.
 */
object PascalChangeSignature {

    // ---------------------------------------------------------------- reading a routine

    /** One entry per declared name, in order; `A, B: Integer` becomes two entries sharing type and modifier. */
    fun modelOf(routine: PascalRoutineDecl): PascalSignatureModel {
        val parameters = mutableListOf<PascalParameterModel>()
        routine.routineHeading.parameterList?.parameterList.orEmpty().forEach { parameter ->
            val modifier = PascalParameterModifier.fromKeyword(modifierTokenOf(parameter)?.text)
            val type = parameter.typeRef?.text?.trim().orEmpty()
            val default = parameter.expr?.text?.trim()
            namesOf(parameter).forEach { name ->
                parameters += PascalParameterModel(name, type, modifier, default, parameters.size)
            }
        }
        return PascalSignatureModel(parameters, routine.routineHeading.typeRef?.text?.trim()?.takeIf { it.isNotEmpty() })
    }

    /** Why [routine] cannot have its signature changed, or null when it can. */
    fun refusal(routine: PascalRoutineDecl): String? {
        val kind = routine.routineHeading.firstChild?.node?.elementType
        if (kind == PascalTypes.OPERATOR) return PascalBundle.message("refactoring.changeSignature.refuse.operator")
        if (routine.name.isNullOrBlank()) return PascalBundle.message("refactoring.changeSignature.refuse.notFound")
        return null
    }

    /**
     * The routine whose signature the change belongs to: an override's root.
     *
     * Changing an override alone leaves it no longer overriding anything, which FPC refuses; so the
     * change goes to the topmost declaration of the chain and propagates down. Deterministic, no dialog:
     * the title of the dialog names the routine actually being changed.
     */
    fun rootOf(routine: PascalRoutineDecl): PascalRoutineDecl {
        var current = declarationHalfOf(routine)
        var depth = 0
        while (depth++ < MAX_CHAIN && isOverride(current)) {
            current = baseMethodOf(current) ?: break
        }
        return current
    }

    /** The half of [routine] that declares it — inside the class body or the interface — when both exist. */
    fun declarationHalfOf(routine: PascalRoutineDecl): PascalRoutineDecl {
        if (routine.block == null) return routine
        return PascalRoutinePairs.counterpartsOf(routine).firstOrNull { it.block == null } ?: routine
    }

    /** Both halves, declaration first, whichever one was handed in. */
    fun halvesOf(routine: PascalRoutineDecl): List<PascalRoutineDecl> =
        (listOf(routine) + PascalRoutinePairs.counterpartsOf(routine)).distinct().sortedBy { if (it.block == null) 0 else 1 }

    fun isOverride(routine: PascalRoutineDecl): Boolean =
        halvesOf(routine).any { "override" in directivesOf(it) }

    fun directivesOf(routine: PascalRoutineDecl): Set<String> =
        routine.routineDirectiveList.mapNotNull { it.firstChild?.text?.toPascalKey() }.toSet()

    /** The type that declares [routine] as a method: the qualifier of `TFoo.Bar`, or the enclosing class body. */
    fun ownerDeclarationOf(routine: PascalRoutineDecl): PascalTypeDecl? {
        (routine.reference?.resolve() as? PascalTypeDecl)?.let { return it }
        val body = PsiTreeUtil.getParentOfType(routine, PascalClassType::class.java) ?: return null
        return PsiTreeUtil.getParentOfType(body, PascalTypeDecl::class.java)
    }

    /** The method [routine] overrides, in the nearest ancestor that declares the same name and arity. */
    fun baseMethodOf(routine: PascalRoutineDecl): PascalRoutineDecl? {
        val owner = ownerDeclarationOf(routine) ?: return null
        val classType = owner.typeRef?.classType ?: return null
        val base = PascalHeritageResolver.heritageOf(classType).baseClass ?: return null
        val baseDeclaration = (base as? PascalAncestorRefMixin)?.resolveTypeDeclaration() ?: return null
        val baseType = PascalTypeInference.namedTypeOf(baseDeclaration) as? PascalType.Named ?: return null
        val key = routine.name?.toPascalKey() ?: return null
        val arity = parameterCountOf(routine)
        return PascalMembers.membersOf(baseType, routine)
            .filterIsInstance<PascalRoutineDecl>()
            .firstOrNull { it.name?.toPascalKey() == key && parameterCountOf(it) == arity }
    }

    fun parameterCountOf(routine: PascalRoutineDecl): Int =
        routine.routineHeading.parameterList?.parameterList.orEmpty().sumOf { namesOf(it).size }

    // ---------------------------------------------------------------- validation

    /**
     * What is wrong with [parameters] as the new signature of [targets], as messages. Empty when nothing is.
     *
     * [hasCallSites] decides whether a new parameter without a value or a default is a problem: with no
     * call to update it is merely a new mandatory parameter.
     */
    fun validate(parameters: List<PascalParameterModel>, targets: List<PascalRoutineDecl>, hasCallSites: Boolean): List<String> {
        val problems = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        var defaultSeen = false

        parameters.forEach { parameter ->
            val name = parameter.name.trim()
            if (!(targets.firstOrNull()?.let { PascalIdentifiers.isValidIdentifier(name, it) } ?: PascalIdentifiers.isValidIdentifier(name))) {
                problems += PascalBundle.message("refactoring.changeSignature.conflict.invalidName", name)
            }
            if (!seen.add(name.toPascalKey())) {
                problems += PascalBundle.message("refactoring.changeSignature.conflict.duplicate", name)
            }
            if (parameter.typeText.isBlank() && parameter.modifier == PascalParameterModifier.NONE) {
                problems += PascalBundle.message("refactoring.changeSignature.conflict.noType", name)
            }
            if (parameter.defaultText != null) {
                defaultSeen = true
            } else if (defaultSeen) {
                problems += PascalBundle.message("refactoring.changeSignature.conflict.defaultOrder", name)
            }
            if (parameter.isNew && parameter.callSiteValue.isNullOrBlank() && parameter.defaultText.isNullOrBlank() && hasCallSites) {
                problems += PascalBundle.message("refactoring.changeSignature.conflict.noValue", name)
            }
        }

        // A renamed or new parameter must not collide with what the bodies declare locally.
        val originalKeys = targets.flatMap { modelOf(it).parameters }.map { it.name.toPascalKey() }.toSet()
        val introduced = parameters.map { it.name.trim() }.filter { it.toPascalKey() !in originalKeys }
        if (introduced.isNotEmpty()) {
            targets.forEach { half ->
                val locals = localNamesOf(half)
                introduced.forEach { name ->
                    if (name.toPascalKey() in locals) {
                        problems += PascalBundle.message("refactoring.changeSignature.conflict.collision", name, half.name ?: "?")
                    }
                }
            }
        }
        return problems.distinct()
    }

    private fun localNamesOf(routine: PascalRoutineDecl): Set<String> =
        routine.declarationList.flatMap { declaration ->
            declaration.children.flatMap { section ->
                val direct = section.children.filterIsInstance<PascalNamedElement>()
                (direct + listOfNotNull(section as? PascalNamedElement)).flatMap { PascalDeclaredNames.of(it) }
            }
        }.map { it.toPascalKey() }.toSet()

    // ---------------------------------------------------------------- rendering

    /**
     * `(A, B: Integer; const S: string; C: Integer = 0)`, or the empty string for no parameters.
     *
     * Adjacent entries with the same modifier and type and no default are regrouped into one `A, B: T`;
     * the alternative, one group per name, would rewrite every multi-name heading the user never touched.
     */
    fun renderParameterList(parameters: List<PascalParameterModel>): String {
        if (parameters.isEmpty()) return ""
        val groups = mutableListOf<MutableList<PascalParameterModel>>()
        parameters.forEach { parameter ->
            val last = groups.lastOrNull()
            val joins = last != null && parameter.defaultText == null && last.last().defaultText == null &&
                last.last().modifier == parameter.modifier && last.last().typeText.trim() == parameter.typeText.trim()
            if (joins) last!!.add(parameter) else groups += mutableListOf(parameter)
        }
        return groups.joinToString("; ", prefix = "(", postfix = ")") { group ->
            buildString {
                group.first().modifier.keyword?.let { append(it).append(' ') }
                append(group.joinToString(", ") { it.name.trim() })
                group.first().typeText.trim().takeIf { it.isNotEmpty() }?.let { append(": ").append(it) }
                group.first().defaultText?.trim()?.takeIf { it.isNotEmpty() }?.let { append(" = ").append(it) }
            }
        }
    }

    /**
     * The edit that gives [routine] the parameter list of [parameters]: a replacement of the existing list,
     * or an insertion right after the name when there was none. Null when the text would not change.
     */
    fun headingEdit(routine: PascalRoutineDecl, parameters: List<PascalParameterModel>): PascalTextEdit? {
        val heading = routine.routineHeading
        val rendered = renderParameterList(parameters)
        val existing = heading.parameterList
        if (existing != null) {
            if (existing.text == rendered) return null
            return PascalTextEdit(existing.textRange.startOffset, rendered, existing.textLength)
        }
        if (rendered.isEmpty()) return null
        // No list yet: it goes before the result type's colon, or at the end of the heading.
        val colon = heading.node.getChildren(null).firstOrNull { it.elementType == PascalTypes.COLON }
        val offset = colon?.startOffset ?: heading.textRange.endOffset
        return PascalTextEdit(offset, rendered)
    }

    /** Whether the calls have to change at all: a rename or a type change alone leaves them as they are. */
    fun argumentsChanged(original: PascalSignatureModel, parameters: List<PascalParameterModel>): Boolean =
        parameters.size != original.parameters.size ||
            parameters.withIndex().any { (index, parameter) -> parameter.originalIndex != index }

    /**
     * The arguments of one call after the change.
     *
     * A kept parameter takes the argument it had, by original position; a new one takes its call-site
     * value, else its default; trailing new parameters that have only a default are omitted, since the
     * compiler fills them. [oldArguments] may be shorter than the old parameter list when the call relied
     * on defaults — such an argument is then treated like a new one.
     */
    fun rewriteArguments(oldArguments: List<String>, parameters: List<PascalParameterModel>): List<String> {
        val rewritten = parameters.map { parameter ->
            val index = parameter.originalIndex
            when {
                index != null && index < oldArguments.size -> oldArguments[index]
                !parameter.callSiteValue.isNullOrBlank() -> parameter.callSiteValue.trim()
                else -> null // only a default, or nothing: omitted when trailing
            }
        }.toMutableList()
        while (rewritten.isNotEmpty() && rewritten.last() == null) rewritten.removeAt(rewritten.lastIndex)
        return rewritten.mapIndexed { index, text -> text ?: parameters[index].defaultText?.trim().orEmpty() }
    }

    /**
     * [parameters] as they apply to [target], an override whose parameter **names** may differ from the
     * root's: a kept parameter keeps the override's own name, unless the root renamed it and the override
     * used the same name. Types and modifiers always follow the root — an override must match it.
     */
    fun adaptTo(target: PascalRoutineDecl, root: PascalSignatureModel, parameters: List<PascalParameterModel>): List<PascalParameterModel> {
        val own = modelOf(target).parameters
        return parameters.map { parameter ->
            val index = parameter.originalIndex ?: return@map parameter
            val rootOriginal = root.parameters.getOrNull(index) ?: return@map parameter
            val targetOriginal = own.getOrNull(index) ?: return@map parameter
            val renamedByRoot = parameter.name.toPascalKey() != rootOriginal.name.toPascalKey()
            val sameNameAsRoot = targetOriginal.name.toPascalKey() == rootOriginal.name.toPascalKey()
            parameter.copy(name = if (renamedByRoot && sameNameAsRoot) parameter.name else targetOriginal.name)
        }
    }

    // ---------------------------------------------------------------- PSI details

    fun namesOf(parameter: PascalParameter): List<String> =
        parameter.identifierList.node.getChildren(null)
            .filter { it.elementType == PascalTypes.IDENTIFIER }
            .map { it.text }

    /** The IDENTIFIER leaves of [parameter], in order — what a rename of one name has to touch. */
    fun nameLeavesOf(parameter: PascalParameter): List<PsiElement> =
        parameter.identifierList.node.getChildren(null)
            .filter { it.elementType == PascalTypes.IDENTIFIER }
            .map { it.psi }

    private fun modifierTokenOf(parameter: PascalParameter) =
        parameter.node.getChildren(null).firstOrNull { it.elementType in MODIFIERS }

    private val MODIFIERS = com.intellij.psi.tree.TokenSet.create(
        PascalTypes.CONST, PascalTypes.VAR, PascalTypes.OUT, PascalTypes.CONSTREF,
    )

    private const val MAX_CHAIN = 20
}
