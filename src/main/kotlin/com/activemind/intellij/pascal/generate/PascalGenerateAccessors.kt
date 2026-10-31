package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalClassVarSection
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalRecordType
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.refactoring.PascalRoutinePairs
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

/** One insertion: text to put at an offset in the original document. */
data class PascalAccessorEdit(val offset: Int, val text: String)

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

        val declared = PsiTreeUtil.findChildrenOfType(classType, PascalRoutineDecl::class.java)
            .mapNotNull { it.name?.toPascalKey() }
            .toSet()
        val propertyNames = PsiTreeUtil.findChildrenOfType(classType, PascalPropertyDecl::class.java)
            .mapNotNull { it.name?.toPascalKey() }
            .toSet()
        val implemented = implementedAccessors(classType, owner)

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

            for (fieldName in declaredNames(field)) {
                // Without the `F` the property would carry the field's own name, and a class cannot
                // declare both. Guessing a different name would invent a convention the user does not
                // use, so the field is reported instead.
                if (fieldName.length < 2 || !fieldName.startsWith("F", ignoreCase = true)) {
                    skipped += skip(Skip.NO_PREFIX, fieldName)
                    continue
                }
                val base = fieldName.substring(1)

                if (kind.getters) {
                    if ("Get$base".toPascalKey() !in declared) {
                        protectedLines += PascalAccessorText.getterDecl(base, type)
                    }
                    if (("Get$base".toPascalKey() to 0) !in implemented) {
                        bodies += PascalAccessorText.getterBody(owner, base, type, fieldName)
                    }
                }
                if (kind.setters) {
                    if ("Set$base".toPascalKey() !in declared) {
                        protectedLines += PascalAccessorText.setterDecl(base, type)
                    }
                    if (("Set$base".toPascalKey() to 1) !in implemented) {
                        bodies += PascalAccessorText.setterBody(owner, base, type, fieldName)
                    }
                }
                if (kind.properties && base.toPascalKey() !in propertyNames) {
                    publicLines += PascalAccessorText.propertyDecl(base, type)
                }
            }
        }

        if (protectedLines.isNotEmpty()) {
            edits += sectionEdit(classType, PascalVisibility.PROTECTED, "protected", protectedLines)
        }
        if (publicLines.isNotEmpty()) {
            edits += sectionEdit(classType, PascalVisibility.PUBLIC, "public", publicLines)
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

    /**
     * Appends to the section when it exists, creates it when it does not.
     *
     * Creating the marker and filling it is deliberately **one** edit: two edits at the same anchor
     * would depend on their relative order surviving a sort, and the failure would be a class whose
     * members sit above their own `protected` keyword.
     */
    private fun sectionEdit(
        classType: PascalClassType,
        visibility: PascalVisibility,
        keyword: String,
        lines: List<String>,
    ): PascalAccessorEdit {
        val existing = PascalClassSections.appendOffsetFor(classType, visibility)
        val body = lines.joinToString("\n")
        return if (existing != null) {
            PascalAccessorEdit(existing, "\n$body")
        } else {
            PascalAccessorEdit(
                PascalClassSections.newSectionAnchor(classType, visibility),
                "\n" + PascalAccessorText.marker(keyword) + "\n" + body,
            )
        }
    }

    /** Accessor name and arity of every method of [owner] that already has a body. */
    private fun implementedAccessors(classType: PascalClassType, owner: String): Set<Pair<String, Int>> {
        val file = classType.containingFile ?: return emptySet()
        return PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java)
            .filter { PascalRoutinePairs.ownerOf(it)?.toPascalKey() == owner.toPascalKey() }
            .filter { it.block != null }
            .mapNotNull { routine -> routine.name?.toPascalKey()?.let { it to PascalRoutinePairs.arityOf(routine) } }
            .toSet()
    }

    /**
     * Every name the declaration introduces.
     *
     * `FA, FB: String;` is a single `fieldDecl`, and `PascalFieldDecl.name` returns only the first
     * identifier — so asking for the name would silently generate accessors for half the fields the
     * user selected.
     */
    private fun declaredNames(field: PascalFieldDecl): List<String> =
        field.identifierList.node.getChildren(null)
            .filter { it.elementType == PascalTypes.IDENTIFIER }
            .map { it.text }

    private fun nameOf(field: PascalFieldDecl): String =
        declaredNames(field).firstOrNull() ?: field.text.trim()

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
