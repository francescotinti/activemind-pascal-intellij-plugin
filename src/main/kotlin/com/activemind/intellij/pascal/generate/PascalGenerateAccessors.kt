package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalClassVarSection
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalRecordType
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.types.PascalVisibility
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil

/** What the user asked for. Properties are only ever generated together with both accessors. */
enum class PascalAccessorKind(val getters: Boolean, val setters: Boolean, val properties: Boolean) {
    GETTERS(getters = true, setters = false, properties = false),
    SETTERS(getters = false, setters = true, properties = false),
    GETTERS_AND_SETTERS(getters = true, setters = true, properties = false),
    GETTERS_SETTERS_PROPERTIES(getters = true, setters = true, properties = true),
}

/**
 * One edit against the original document: [text] goes at [offset].
 *
 * [length] is how much of the existing text it replaces — zero for an insertion, which is what every
 * generator produced until routing an existing property's `read`/`write` through new accessors needed
 * to change words already on the page. Replacements and insertions are applied by the same bottom-up
 * pass, which stays correct as long as no two edits overlap; nothing here produces overlapping ranges,
 * because an accessor clause sits inside a property declaration and the section anchors sit between
 * members.
 */
data class PascalAccessorEdit(val offset: Int, val text: String, val length: Int = 0)

/**
 * Everything the generation would do, decided before anything is written.
 *
 * [skipped] is not an error list — it is the part of the answer the user needs to trust the rest.
 * A field silently left alone is indistinguishable from a bug.
 */
data class PascalAccessorPlan(
    val edits: List<PascalAccessorEdit>,
    val skipped: List<String>,
) {
    val isEmpty: Boolean get() = edits.isEmpty()
}

/**
 * Generate getters, setters and properties for selected class fields.
 *
 * Split from the action the way [com.activemind.intellij.pascal.refactoring.PascalIntroduceVariable]
 * is, and here the split is not a preference: the Structure View's selection cannot be reached from a
 * light test — the existing structure-view tests build the model with a null editor and never
 * instantiate a tree — so a planner that works on PSI is the only shape in which this logic can be
 * tested at all.
 *
 * Two rules decide almost everything:
 *
 * - **Only what is missing.** Declaration, implementation and property are checked independently, so a
 *   declared-but-unimplemented accessor gets its body, an implemented-but-undeclared one gets its
 *   declaration, and neither is ever written twice. Duplicating a method would make the unit stop
 *   compiling, which is worse than generating nothing.
 * - **Nothing existing is touched.** Not even the empty or wrong accessors this feature exists to
 *   prevent. Rewriting them would be a different, riskier feature, and the user asked for generation.
 */
object PascalGenerateAccessors {

    /** Cheap enough for `update()`: no indices, no resolution, one parent walk. */
    fun isEligible(element: PsiElement?): Boolean {
        val field = element as? PascalFieldDecl ?: return false
        return classOf(field) != null && PsiTreeUtil.getParentOfType(
            field,
            PascalClassVarSection::class.java,
        ) == null
    }

    fun plan(fields: List<PascalFieldDecl>, kind: PascalAccessorKind): PascalAccessorPlan {
        val edits = mutableListOf<PascalAccessorEdit>()
        val skipped = mutableListOf<String>()

        val byClass = fields
            .distinct()
            .sortedBy { it.textRange.startOffset }
            .groupBy { classOf(it) }

        for ((classType, classFields) in byClass) {
            if (classType == null) {
                classFields.forEach { skipped += skip(Skip.NOT_A_CLASS, nameOf(it)) }
                continue
            }
            planClass(classType, classFields, kind, edits, skipped)
        }

        return PascalAccessorPlan(merge(edits), skipped)
    }

    /**
     * The existing `read`/`write` clauses that would be left pointing at a field after this generation.
     *
     * Separate from [plan] because it is a different decision: generating is safe and idempotent,
     * rewriting someone's property declaration is neither, so the caller asks before folding these
     * edits in. Only the side whose accessor will exist afterwards is offered — generating getters only
     * must not re-point `write` at a `SetX` that was never written.
     */
    internal fun routingCandidates(
        fields: List<PascalFieldDecl>,
        kind: PascalAccessorKind,
    ): List<PascalPropertyRewrite> = fields
        .distinct()
        .groupBy { classOf(it) }
        .flatMap { (classType, classFields) ->
            if (classType == null) {
                emptyList()
            } else {
                routingFor(classType, classFields, kind)
            }
        }

    private fun routingFor(
        classType: PascalClassType,
        fields: List<PascalFieldDecl>,
        kind: PascalAccessorKind,
    ): List<PascalPropertyRewrite> {
        val owner = PsiTreeUtil.getParentOfType(classType, PascalTypeDecl::class.java)?.name
            ?: return emptyList()
        val existing = PascalMemberExistence.of(classType, owner)
        val names = fields.flatMap { PascalMemberExistence.declaredNamesOf(it) }

        fun base(field: String) = field.substring(1)

        return PascalPropertyRouting.candidates(
            classType = classType,
            fieldNames = names,
            willHaveGetter = { field ->
                kind.getters || "Get${base(field)}".toPascalKey() in existing.routines
            },
            willHaveSetter = { field ->
                kind.setters || "Set${base(field)}".toPascalKey() in existing.routines
            },
        )
    }

    private fun planClass(
        classType: PascalClassType,
        fields: List<PascalFieldDecl>,
        kind: PascalAccessorKind,
        edits: MutableList<PascalAccessorEdit>,
        skipped: MutableList<String>,
    ) {
        val owner = PsiTreeUtil.getParentOfType(classType, PascalTypeDecl::class.java)?.name
        if (owner == null) {
            fields.forEach { skipped += skip(Skip.NOT_A_CLASS, nameOf(it)) }
            return
        }

        val existing = PascalMemberExistence.of(classType, owner)

        val protectedLines = mutableListOf<String>()
        val publicLines = mutableListOf<String>()
        val bodies = mutableListOf<String>()

        for (field in fields) {
            if (PsiTreeUtil.getParentOfType(field, PascalClassVarSection::class.java) != null) {
                skipped += skip(Skip.CLASS_VAR, nameOf(field))
                continue
            }
            val type = field.typeRef?.text?.trim()
            if (type.isNullOrEmpty()) {
                skipped += skip(Skip.NO_TYPE, nameOf(field))
                continue
            }

            for (fieldName in PascalMemberExistence.declaredNamesOf(field)) {
                // Without the `F` the property would carry the field's own name, and a class cannot
                // declare both. Guessing a different name would invent a convention the user does not
                // use, so the field is reported instead.
                if (fieldName.length < 2 || !fieldName.startsWith("F", ignoreCase = true)) {
                    skipped += skip(Skip.NO_PREFIX, fieldName)
                    continue
                }
                val base = fieldName.substring(1)

                if (kind.getters) {
                    if ("Get$base".toPascalKey() !in existing.routines) {
                        protectedLines += PascalAccessorText.getterDecl(base, type)
                    }
                    if (!existing.implements("Get$base", 0)) {
                        bodies += PascalAccessorText.getterBody(owner, base, type, fieldName)
                    }
                }
                if (kind.setters) {
                    if ("Set$base".toPascalKey() !in existing.routines) {
                        protectedLines += PascalAccessorText.setterDecl(base, type)
                    }
                    if (!existing.implements("Set$base", 1)) {
                        bodies += PascalAccessorText.setterBody(owner, base, type, fieldName)
                    }
                }
                if (kind.properties && base.toPascalKey() !in existing.properties) {
                    publicLines += PascalAccessorText.propertyDecl(base, type)
                }
            }
        }

        if (protectedLines.isNotEmpty()) {
            edits += PascalClassSections.sectionEdit(classType, PascalVisibility.PROTECTED, "protected", protectedLines)
        }
        if (publicLines.isNotEmpty()) {
            edits += PascalClassSections.sectionEdit(classType, PascalVisibility.PUBLIC, "public", publicLines)
        }
        if (bodies.isNotEmpty()) {
            val anchor = PascalClassSections.implementationAnchor(classType.containingFile, owner)
            if (anchor == null) {
                skipped += skip(Skip.NO_IMPLEMENTATION, owner)
            } else {
                edits += PascalAccessorEdit(anchor, "\n\n" + bodies.joinToString("\n\n"))
            }
        }
    }

    private fun nameOf(field: PascalFieldDecl): String =
        PascalMemberExistence.declaredNamesOf(field).firstOrNull() ?: field.text.trim()

    /** The nearest enclosing type, but only when it is a plain `class`. */
    private fun classOf(field: PascalFieldDecl): PascalClassType? {
        val type = PsiTreeUtil.getParentOfType(
            field,
            PascalClassType::class.java,
            PascalRecordType::class.java,
        ) as? PascalClassType ?: return null

        // `class helper for TFoo` has no fields of its own to generate against, and `object` /
        // `interface` are different declarations with different rules.
        if (type.helperSuffix != null) return null
        return if (PascalClassSections.kindToken(type)?.node?.elementType == PascalTypes.CLASS) type else null
    }

    /**
     * Edits sharing an offset are concatenated in the order they were generated.
     *
     * They really do collide: in a class with only `private` and `public`, a new `protected` section
     * and an appended `public` member both anchor to the end of the same member. Merging decides the
     * order here, where it is visible, instead of leaving it to a sort that has no opinion.
     */
    private fun merge(edits: List<PascalAccessorEdit>): List<PascalAccessorEdit> =
        edits.groupBy { it.offset }
            .map { (offset, group) -> PascalAccessorEdit(offset, group.joinToString("") { it.text }) }
            .sortedByDescending { it.offset }

    /**
     * Reasons are worded from the bundle, never built from a computed key.
     *
     * `@PropertyKey` only validates a literal, so composing `"generate.accessors.skip.$reason"` would
     * silently give up the check that every key exists — exactly the check that catches a renamed key
     * before a user sees a raw identifier in a balloon.
     */
    private fun skip(reason: Skip, name: String): String = when (reason) {
        Skip.NO_PREFIX -> PascalBundle.message("generate.accessors.skip.noPrefix", name)
        Skip.CLASS_VAR -> PascalBundle.message("generate.accessors.skip.classVar", name)
        Skip.NO_TYPE -> PascalBundle.message("generate.accessors.skip.noType", name)
        Skip.NOT_A_CLASS -> PascalBundle.message("generate.accessors.skip.notAClass", name)
        Skip.NO_IMPLEMENTATION -> PascalBundle.message("generate.accessors.skip.noImplementation", name)
    }

    private enum class Skip { NO_PREFIX, CLASS_VAR, NO_TYPE, NOT_A_CLASS, NO_IMPLEMENTATION }
}
