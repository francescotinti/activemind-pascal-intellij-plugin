package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalParameter
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.impl.PascalAncestorRefMixin
import com.activemind.intellij.pascal.refactoring.PascalRoutinePairs
import com.activemind.intellij.pascal.types.PascalHeritageResolver
import com.activemind.intellij.pascal.types.PascalMembers
import com.activemind.intellij.pascal.types.PascalVisibility
import com.activemind.intellij.pascal.util.toPascalAncestorName
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.psi.util.PsiTreeUtil

/** What a routine heading opens with. Operators are never overridable and have no kind here. */
enum class PascalRoutineKind(val keyword: String) {
    PROCEDURE("procedure"),
    FUNCTION("function"),
    CONSTRUCTOR("constructor"),
    DESTRUCTOR("destructor"),
}

/**
 * One ancestor method the class could override, with everything needed to write both halves.
 *
 * The signature is carried as **text taken from the ancestor's heading**, not rebuilt from a model:
 * `const`, `var`, default values and the exact spelling of a type are all things a reconstruction
 * would have to get right one by one, and `PascalImplementRoutineFix` already chose verbatim copying
 * for the same reason.
 */
data class PascalOverridable(
    /** The ancestor that declares it, as the user should see it in the dialog. */
    val ownerName: String,
    val name: String,
    val arity: Int,
    val kind: PascalRoutineKind,
    val isClassMethod: Boolean,
    /** An abstract ancestor has no body to call: the generated body must not say `inherited`. */
    val isAbstract: Boolean,
    /** Where the override goes in the class: the ancestor's own visibility. */
    val visibility: PascalVisibility,
    /** `(const A: Integer; var B: string)`, or the empty string. */
    val parametersText: String,
    /** `A, B`: what the `inherited` call passes on. */
    val argumentsText: String,
    /** The function's result type, null for a procedure, constructor or destructor. */
    val returnType: String?,
    /** True for an entry from [PascalWellKnownVirtuals], which no PSI backs. */
    val wellKnown: Boolean = false,
) {
    val key: Pair<String, Int> get() = name.toPascalKey() to arity

    /** `class function Kind: string` — the heading without owner, kind keyword included. */
    val headingText: String
        get() = buildString {
            if (isClassMethod) append("class ")
            append(kind.keyword).append(' ').append(name).append(parametersText)
            returnType?.let { append(": ").append(it) }
        }
}

/** The methods a class could override, plus what the walk could not answer. */
data class PascalOverrideCandidates(
    val items: List<PascalOverridable>,
    /** Things the user should know about the list: an ancestor that did not resolve, a generic skipped. */
    val notes: List<String>,
)

/**
 * Override Methods: which ancestor methods a class can still override, and the plan that writes them.
 *
 * Two decisions here are deliberate and have a test each.
 *
 * **Nearest ancestor wins.** The chain is walked from the direct parent outwards and a method is
 * recorded by name and arity the first time it is seen. A `reintroduce` without `virtual` in a nearer
 * ancestor therefore hides the virtual behind it, exactly as it does for the compiler, and an
 * intermediate `override` is offered once, from the ancestor that last redeclared it.
 *
 * **Visibility is copied, not raised.** Putting every override in `public` would widen the class's
 * API without anyone asking; the ancestor's own section is the one place that is never wrong.
 *
 * `TObject` is a special case the PSI cannot answer: `System` is never in a `uses` clause, so
 * `class(TObject)` and a bare `class` have no resolvable base. Every chain the walk can follow to its
 * root therefore ends there, and at that point the well-known virtuals of the Free Pascal 3.2.2
 * `TObject` are appended from a table, marked as such and listed last. Omitting them would make the
 * dialog empty for every root class — the classes whose `Destroy` is overridden most — and hiding them
 * from descendants would be wrong too, since `TChild = class(TBase)` overrides `Destroy` just as often.
 */
internal object PascalOverrideMethods {

    private const val MAX_DEPTH = 20

    fun candidates(classType: PascalClassType): PascalOverrideCandidates {
        val declaration = PsiTreeUtil.getParentOfType(classType, PascalTypeDecl::class.java)
        val owner = declaration?.name
            ?: return PascalOverrideCandidates(emptyList(), listOf(PascalBundle.message("generate.override.refuse.notAClass")))
        if (declaration.typeParamList != null || declaration.node.findChildByType(PascalTypes.GENERIC) != null) {
            return PascalOverrideCandidates(emptyList(), listOf(PascalBundle.message("generate.override.refuse.generic", owner)))
        }

        val declared = PsiTreeUtil.findChildrenOfType(classType, PascalRoutineDecl::class.java)
            .mapNotNull { routine -> routine.name?.let { it.toPascalKey() to PascalRoutinePairs.arityOf(routine) } }
            .toMutableSet()
        val seen = mutableSetOf<Pair<String, Int>>()
        val items = mutableListOf<PascalOverridable>()
        val notes = mutableListOf<String>()
        val file = classType.containingFile

        var current: PascalClassType? = classType
        val visited = mutableSetOf<PascalClassType>()
        var depth = 0
        var endsInTObject = false

        while (current != null && depth < MAX_DEPTH && visited.add(current)) {
            val heritage = PascalHeritageResolver.heritageOf(current)
            val base = heritage.baseClass

            if (base == null) {
                val unresolved = heritage.unclassified.map { it.text.toPascalAncestorName() }
                if (unresolved.all { it.toPascalKey() == TOBJECT }) {
                    // A bare `class`, `class(TObject)`, or `class(IFoo)`: the base is TObject, which
                    // nothing in the project declares.
                    endsInTObject = true
                } else {
                    unresolved.filter { it.toPascalKey() != TOBJECT }.forEach {
                        notes += PascalBundle.message("generate.override.note.unresolved", it)
                    }
                }
                break
            }

            val ancestorDecl = (base as? PascalAncestorRefMixin)?.resolveTypeDeclaration()
            val ancestorBody = ancestorDecl?.typeRef?.classType
            if (ancestorDecl == null || ancestorBody == null) {
                notes += PascalBundle.message("generate.override.note.unresolved", base.text.trim())
                break
            }
            val ancestorName = ancestorDecl.name ?: break
            val sameFile = ancestorDecl.containingFile == file

            for (member in PascalMembers.declaredMembersOf(ancestorBody)) {
                val routine = member as? PascalRoutineDecl ?: continue
                val name = routine.name ?: continue
                val kind = kindOf(routine) ?: continue
                val key = name.toPascalKey() to PascalRoutinePairs.arityOf(routine)

                val visibility = PascalVisibility.of(routine)
                if (visibility == PascalVisibility.STRICT_PRIVATE) continue
                if (visibility == PascalVisibility.PRIVATE && !sameFile) continue

                if (isGeneric(routine)) {
                    if (seen.add(key)) notes += PascalBundle.message("generate.override.note.generic", ancestorName, name)
                    continue
                }
                if (!seen.add(key)) continue

                val directives = directivesOf(routine)
                val overridable = directives.any { it in OVERRIDABLE }
                if (!overridable || "static" in directives || "final" in directives) continue
                if (key in declared) continue

                items += PascalOverridable(
                    ownerName = ancestorName,
                    name = name,
                    arity = key.second,
                    kind = kind,
                    isClassMethod = routine.node.findChildByType(PascalTypes.CLASS) != null,
                    isAbstract = "abstract" in directives,
                    visibility = targetVisibility(visibility),
                    parametersText = routine.routineHeading?.parameterList?.text?.collapseSpaces().orEmpty(),
                    argumentsText = argumentsOf(routine),
                    returnType = routine.routineHeading?.typeRef?.text?.collapseSpaces(),
                )
            }

            current = ancestorBody
            depth++
        }

        if (endsInTObject) {
            val builtIn = PascalWellKnownVirtuals.TOBJECT.filter { it.key !in seen && it.key !in declared }
            if (builtIn.isNotEmpty()) {
                items += builtIn
                notes += PascalBundle.message("generate.override.note.builtin")
            }
        }

        return PascalOverrideCandidates(items, notes)
    }

    /**
     * The declarations in their sections and the bodies after the class's last method — one plan.
     *
     * Grouped by visibility so a class gains at most one new section per visibility, and merged by
     * offset for the reason [PascalAddMember] gives: two new sections anchored to the same member must
     * come out in the order they were planned.
     */
    fun plan(classType: PascalClassType, chosen: List<PascalOverridable>): PascalAccessorPlan {
        val owner = PsiTreeUtil.getParentOfType(classType, PascalTypeDecl::class.java)?.name
            ?: return refuse(PascalBundle.message("generate.override.refuse.notAClass"))
        if (chosen.isEmpty()) return PascalAccessorPlan(emptyList(), emptyList())

        val implementation = PascalClassSections.implementationAnchor(classType.containingFile, owner)
            ?: return refuse(PascalBundle.message("generate.override.refuse.noImplementation", owner))

        val declaredNames = PsiTreeUtil.findChildrenOfType(classType, PascalRoutineDecl::class.java)
            .mapNotNull { it.name?.toPascalKey() }
            .toSet()

        val edits = mutableListOf<PascalAccessorEdit>()
        chosen.groupBy { it.visibility }
            .toSortedMap(compareBy { rank(it) })
            .forEach { (visibility, members) ->
                edits += PascalClassSections.sectionEdit(
                    classType,
                    visibility,
                    keywordFor(visibility),
                    members.map { PascalOverrideText.declaration(it, overload = it.name.toPascalKey() in declaredNames) },
                )
            }
        edits += PascalAccessorEdit(
            implementation,
            "\n\n" + chosen.joinToString("\n\n") { PascalOverrideText.body(owner, it) },
        )

        return PascalAccessorPlan(merge(edits), emptyList())
    }

    // ---------------------------------------------------------------- reading a routine

    private fun kindOf(routine: PascalRoutineDecl): PascalRoutineKind? =
        when (routine.routineHeading?.node?.firstChildNode?.elementType) {
            PascalTypes.PROCEDURE -> PascalRoutineKind.PROCEDURE
            PascalTypes.FUNCTION -> PascalRoutineKind.FUNCTION
            PascalTypes.CONSTRUCTOR -> PascalRoutineKind.CONSTRUCTOR
            PascalTypes.DESTRUCTOR -> PascalRoutineKind.DESTRUCTOR
            else -> null
        }

    /** `virtual`, `abstract`, `override`… as plain identifiers: directives are not keywords. */
    private fun directivesOf(routine: PascalRoutineDecl): Set<String> =
        routine.routineDirectiveList.mapNotNull { it.firstChild?.text?.toPascalKey() }.toSet()

    private fun isGeneric(routine: PascalRoutineDecl): Boolean =
        routine.node.findChildByType(PascalTypes.GENERIC) != null || routine.routineHeading?.typeParamListList.orEmpty().isNotEmpty()

    /** `A, B` for `(const A: Integer; var B: string)`: every declared name, in order. */
    private fun argumentsOf(routine: PascalRoutineDecl): String =
        routine.routineHeading?.parameterList?.parameterList.orEmpty()
            .flatMap { parameter -> namesOf(parameter) }
            .joinToString(", ")

    private fun namesOf(parameter: PascalParameter): List<String> =
        parameter.identifierList?.node?.getChildren(null)
            ?.filter { it.elementType == PascalTypes.IDENTIFIER }
            ?.map { it.text }
            .orEmpty()

    /**
     * `published` and `automated` are RTTI concerns an override should not inherit; `strict` narrows
     * to the class alone, which an override written into a descendant cannot be.
     */
    private fun targetVisibility(visibility: PascalVisibility): PascalVisibility = when (visibility) {
        PascalVisibility.PUBLISHED, PascalVisibility.AUTOMATED -> PascalVisibility.PUBLIC
        PascalVisibility.STRICT_PROTECTED -> PascalVisibility.PROTECTED
        else -> visibility
    }

    private fun rank(visibility: PascalVisibility): Int = when (visibility) {
        PascalVisibility.STRICT_PRIVATE, PascalVisibility.PRIVATE -> 0
        PascalVisibility.STRICT_PROTECTED, PascalVisibility.PROTECTED -> 1
        PascalVisibility.PUBLIC, PascalVisibility.PUBLISHED, PascalVisibility.AUTOMATED -> 2
    }

    private fun keywordFor(visibility: PascalVisibility): String = when (visibility) {
        PascalVisibility.STRICT_PRIVATE -> "strict private"
        PascalVisibility.PRIVATE -> "private"
        PascalVisibility.STRICT_PROTECTED -> "strict protected"
        PascalVisibility.PROTECTED -> "protected"
        PascalVisibility.PUBLISHED -> "published"
        PascalVisibility.AUTOMATED -> "automated"
        PascalVisibility.PUBLIC -> "public"
    }

    private fun merge(edits: List<PascalAccessorEdit>): List<PascalAccessorEdit> =
        edits.groupBy { it.offset }
            .map { (offset, group) -> PascalAccessorEdit(offset, group.joinToString("") { it.text }) }
            .sortedByDescending { it.offset }

    private fun refuse(reason: String): PascalAccessorPlan = PascalAccessorPlan(emptyList(), listOf(reason))

    private fun String.collapseSpaces(): String = replace(Regex("\\s+"), " ").trim()

    private const val TOBJECT = "tobject"

    private val OVERRIDABLE = setOf("virtual", "dynamic", "abstract", "override")
}
