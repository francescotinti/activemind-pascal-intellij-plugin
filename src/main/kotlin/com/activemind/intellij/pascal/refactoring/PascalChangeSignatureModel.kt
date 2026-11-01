package com.activemind.intellij.pascal.refactoring

/** How a parameter is passed. [keyword] is what the heading shows, null for by-value. */
enum class PascalParameterModifier(val keyword: String?) {
    NONE(null),
    CONST("const"),
    VAR("var"),
    OUT("out"),
    CONSTREF("constref"),
    ;

    companion object {
        fun fromKeyword(text: String?): PascalParameterModifier =
            entries.firstOrNull { it.keyword != null && it.keyword.equals(text, ignoreCase = true) } ?: NONE
    }
}

/**
 * One parameter of the signature being built — one **name**, never a group: `A, B: Integer` is two of
 * these, and the renderer regroups what still belongs together.
 *
 * [originalIndex] ties the entry to the parameter it was before the change (by position, which is what
 * a call site knows); null means it is new. A new parameter needs either a [defaultText] in the heading or
 * a [callSiteValue] to write at every call, or the calls would stop compiling.
 */
data class PascalParameterModel(
    val name: String,
    val typeText: String,
    val modifier: PascalParameterModifier = PascalParameterModifier.NONE,
    val defaultText: String? = null,
    val originalIndex: Int? = null,
    val callSiteValue: String? = null,
) {
    val isNew: Boolean get() = originalIndex == null
}

/** The whole signature: the parameters in their new order, and the result type (read-only in 1.23.0). */
data class PascalSignatureModel(
    val parameters: List<PascalParameterModel>,
    val resultTypeText: String?,
)
