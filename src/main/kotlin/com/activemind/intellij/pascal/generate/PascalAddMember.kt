package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.types.PascalVisibility
import com.activemind.intellij.pascal.util.PascalIdentifiers
import com.intellij.psi.util.PsiTreeUtil

/** What the user asked to add to a class. */
enum class PascalNewMemberKind { FIELD, PROPERTY_WITH_ACCESSORS }

/**
 * The request, as the dialog collected it.
 *
 * For [PascalNewMemberKind.FIELD], [name] is the field's own name and [visibility] is where it goes.
 * For [PascalNewMemberKind.PROPERTY_WITH_ACCESSORS], [name] is the **property** name — `Importo`, not
 * `FImporto` — and [visibility] is ignored, because a property with accessors occupies three sections
 * at once and the user is not choosing between them.
 */
data class PascalNewMemberRequest(
    val name: String,
    val typeText: String,
    val visibility: PascalVisibility = PascalVisibility.PRIVATE,
)

/**
 * Adding a member a class does not have yet.
 *
 * The counterpart of [PascalGenerateAccessors], which starts from a field that already exists. Here
 * nothing exists yet, which changes exactly one thing and it is the important one: a property is **one
 * plan**, not a field followed by a second pass over the new PSI.
 *
 * That matters because of undo. Inserting the field, committing, re-reading the tree and planning the
 * accessors from it would be two commands and two `Ctrl+Z` for one thing the user asked for once. All
 * four insertions — the field in `private`, the accessors in `protected`, the property in `public`, the
 * bodies in `implementation` — are therefore built as text here and merged into one plan, which
 * `PascalAccessorWriter` applies in a single write command.
 *
 * Nothing existing is ever rewritten. A name that is taken is **refused with a reason**, because a
 * duplicate member is a unit that stops compiling, and that is worse than a dialog saying no.
 */
internal object PascalAddMember {

    fun plan(
        classType: PascalClassType,
        request: PascalNewMemberRequest,
        kind: PascalNewMemberKind,
    ): PascalAccessorPlan {
        val owner = PsiTreeUtil.getParentOfType(classType, PascalTypeDecl::class.java)?.name
            ?: return refuse(Refusal.NOT_A_CLASS, request.name)

        val name = request.name.trim()
        val type = request.typeText.trim()

        if (!PascalIdentifiers.isValidIdentifier(name, classType)) return refuse(Refusal.INVALID_NAME, name)
        if (type.isEmpty()) return refuse(Refusal.NO_TYPE, name)

        val existing = PascalMemberExistence.of(classType, owner)

        return when (kind) {
            PascalNewMemberKind.FIELD -> planField(classType, name, type, request.visibility, existing)
            PascalNewMemberKind.PROPERTY_WITH_ACCESSORS -> planProperty(classType, owner, name, type, existing)
        }
    }

    private fun planField(
        classType: PascalClassType,
        name: String,
        type: String,
        visibility: PascalVisibility,
        existing: PascalExistingMembers,
    ): PascalAccessorPlan {
        if (existing.declares(name)) return refuse(Refusal.TAKEN, name)

        val edit = PascalClassSections.sectionEdit(
            classType,
            visibility,
            keywordFor(visibility),
            listOf(PascalAccessorText.fieldDecl(name, type)),
        )
        return PascalAccessorPlan(listOf(edit), emptyList())
    }

    /**
     * The property, its backing field, both accessors and both bodies — one plan.
     *
     * Every one of the four names is checked before anything is generated, and a single collision
     * refuses the whole thing. Generating the parts that happen to be free would leave a class with a
     * field and no property, or a property pointing at accessors that are not there: worse than
     * refusing, because it looks like it worked.
     */
    private fun planProperty(
        classType: PascalClassType,
        owner: String,
        base: String,
        type: String,
        existing: PascalExistingMembers,
    ): PascalAccessorPlan {
        val field = "F$base"
        val getter = "Get$base"
        val setter = "Set$base"

        listOf(base, field, getter, setter).firstOrNull { existing.declares(it) }
            ?.let { return refuse(Refusal.TAKEN, it) }

        val implementation = PascalClassSections.implementationAnchor(classType.containingFile, owner)
            ?: return refuse(Refusal.NO_IMPLEMENTATION, owner)

        val edits = listOf(
            PascalClassSections.sectionEdit(
                classType,
                PascalVisibility.PRIVATE,
                "private",
                listOf(PascalAccessorText.fieldDecl(field, type)),
            ),
            PascalClassSections.sectionEdit(
                classType,
                PascalVisibility.PROTECTED,
                "protected",
                listOf(
                    PascalAccessorText.getterDecl(base, type),
                    PascalAccessorText.setterDecl(base, type),
                ),
            ),
            PascalClassSections.sectionEdit(
                classType,
                PascalVisibility.PUBLIC,
                "public",
                listOf(PascalAccessorText.propertyDecl(base, type)),
            ),
            PascalAccessorEdit(
                implementation,
                "\n\n" + listOf(
                    PascalAccessorText.getterBody(owner, base, type, field),
                    PascalAccessorText.setterBody(owner, base, type, field),
                ).joinToString("\n\n"),
            ),
        )

        return PascalAccessorPlan(merge(edits), emptyList())
    }

    /**
     * Edits sharing an offset are concatenated in the order they were generated, then sorted
     * descending.
     *
     * The same rule as [PascalGenerateAccessors], and it is needed for the same reason: in a class with
     * only `private` declared, a new `protected` section and a new `public` section both anchor to the
     * end of the same member, and the order they are written in has to be the order they were planned
     * in — private, protected, public — not whatever a sort of equal keys happens to produce.
     */
    private fun merge(edits: List<PascalAccessorEdit>): List<PascalAccessorEdit> =
        edits.groupBy { it.offset }
            .map { (offset, group) -> PascalAccessorEdit(offset, group.joinToString("") { it.text }) }
            .sortedByDescending { it.offset }

    private fun keywordFor(visibility: PascalVisibility): String = when (visibility) {
        PascalVisibility.STRICT_PRIVATE -> "strict private"
        PascalVisibility.PRIVATE -> "private"
        PascalVisibility.STRICT_PROTECTED -> "strict protected"
        PascalVisibility.PROTECTED -> "protected"
        PascalVisibility.PUBLISHED -> "published"
        PascalVisibility.AUTOMATED -> "automated"
        PascalVisibility.PUBLIC -> "public"
    }

    /** A refusal is a plan with no edits and one reason, so the caller has one shape to handle. */
    private fun refuse(reason: Refusal, name: String): PascalAccessorPlan =
        PascalAccessorPlan(emptyList(), listOf(message(reason, name)))

    /**
     * Reasons come from literal bundle keys, never composed ones.
     *
     * `@PropertyKey` only validates a literal, so building `"generate.member.skip.$reason"` would give
     * up the check that every key exists — the check that catches a renamed key before a user sees a
     * raw identifier in a dialog.
     */
    private fun message(reason: Refusal, name: String): String = when (reason) {
        Refusal.INVALID_NAME -> PascalBundle.message("generate.member.refuse.invalidName", name)
        Refusal.TAKEN -> PascalBundle.message("generate.member.refuse.taken", name)
        Refusal.NO_TYPE -> PascalBundle.message("generate.member.refuse.noType", name)
        Refusal.NOT_A_CLASS -> PascalBundle.message("generate.member.refuse.notAClass", name)
        Refusal.NO_IMPLEMENTATION -> PascalBundle.message("generate.member.refuse.noImplementation", name)
    }

    private enum class Refusal { INVALID_NAME, TAKEN, NO_TYPE, NOT_A_CLASS, NO_IMPLEMENTATION }
}
