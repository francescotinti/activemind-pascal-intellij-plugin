package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.psi.util.PsiTreeUtil

/** One `read` or `write` clause that would stop naming a field and start naming an accessor. */
internal data class PascalPropertyRewrite(
    val propertyName: String,
    /** `read` or `write`, in the casing the author wrote. */
    val keyword: String,
    val from: String,
    val to: String,
    val edit: PascalAccessorEdit,
) {
    /** `Nome: read FNome -> GetNome`, for the dialog's list. */
    fun describe(): String = "$propertyName: $keyword $from → $to"
}

/**
 * Routing an existing property through the accessors being generated.
 *
 * `property Nome: string read FNome write FNome;` next to a freshly generated `GetNome`/`SetNome` leaves
 * the accessors as dead code — the property still touches the field. This finds those clauses so they
 * can be rewritten.
 *
 * **This is the one place in the plugin that rewrites existing code**, which is why it is offered rather
 * than applied: the rule since 1.12.0 is that nothing existing is touched, and that rule is what makes
 * generating twice harmless. Two consequences the user is choosing to accept, recorded here because
 * nobody will remember them later:
 *
 * - a direct-access property can be passed as a `var`/`out` argument and one with a function getter
 *   **cannot**, so a rewrite can break a call site this code never looks at;
 * - for a `published` property of a `TPersistent` descendant, RTTI streaming reads and writes through
 *   the property, so `write SetX` makes the setter run during deserialization. That is usually wanted
 *   and it is still a behavioural change, not a cosmetic one.
 *
 * Only the side whose accessor will actually exist is offered: rewriting `write` while generating
 * getters only would point the property at a `SetX` that was never written.
 */
internal object PascalPropertyRouting {

    private const val READ = "read"
    private const val WRITE = "write"

    /**
     * The clauses that would change, for the fields being given accessors.
     *
     * [willHaveGetter] and [willHaveSetter] answer, per field name, whether the accessor exists after
     * this generation — either because it was already declared or because it is being written now.
     */
    fun candidates(
        classType: PascalClassType,
        fieldNames: Collection<String>,
        willHaveGetter: (String) -> Boolean,
        willHaveSetter: (String) -> Boolean,
    ): List<PascalPropertyRewrite> {
        val byKey = fieldNames.associateBy { it.toPascalKey() }
        val rewrites = mutableListOf<PascalPropertyRewrite>()

        PsiTreeUtil.findChildrenOfType(classType, PascalPropertyDecl::class.java).forEach { property ->
            val propertyName = property.name ?: return@forEach

            accessorClausesOf(property).forEach { clause ->
                val field = byKey[clause.target.toPascalKey()] ?: return@forEach
                if (field.length < 2 || !field.startsWith("F", ignoreCase = true)) return@forEach
                val base = field.substring(1)

                val replacement = when (clause.keyword.toPascalKey()) {
                    READ -> if (willHaveGetter(field)) "Get$base" else null
                    WRITE -> if (willHaveSetter(field)) "Set$base" else null
                    else -> null
                } ?: return@forEach

                rewrites += PascalPropertyRewrite(
                    propertyName = propertyName,
                    keyword = clause.keyword,
                    from = clause.target,
                    to = replacement,
                    edit = PascalAccessorEdit(clause.offset, replacement, clause.target.length),
                )
            }
        }
        return rewrites
    }

    /** A `read`/`write` clause: the keyword as written, the name it points at, and where that name is. */
    private data class AccessorClause(val keyword: String, val target: String, val offset: Int)

    /**
     * The accessor clauses of a property, read by walking its **direct** children in order.
     *
     * `propertyAccessor ::= IDENTIFIER (qualifiedName | INTEGER_LITERAL)?` is a *private* rule, so there
     * is no node to ask: the keywords and their targets are flattened into `propertyDecl` as a run of
     * siblings, and the only way to know which keyword a name belongs to is document order.
     *
     * Direct children only, which is what makes this safe: the property's type is wrapped in a
     * `typeRef`, so the sole `qualifiedName` children at this level are accessor targets — the type's
     * own name is one level down and never mistaken for one.
     */
    private fun accessorClausesOf(property: PascalPropertyDecl): List<AccessorClause> {
        val clauses = mutableListOf<AccessorClause>()
        var keyword: String? = null
        var seenOwnName = false

        property.node.getChildren(null).forEach { child ->
            when (child.elementType) {
                PascalTypes.IDENTIFIER ->
                    // The first identifier is the property's own name, not a keyword.
                    if (seenOwnName) keyword = child.text else seenOwnName = true

                PascalTypes.QUALIFIED_NAME -> {
                    keyword?.let { clauses += AccessorClause(it, child.text, child.startOffset) }
                    keyword = null
                }
            }
        }
        return clauses
    }
}
