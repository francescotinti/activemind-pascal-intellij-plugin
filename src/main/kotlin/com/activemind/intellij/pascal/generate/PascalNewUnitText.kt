package com.activemind.intellij.pascal.generate

/**
 * The interface block of a brand-new unit, verbatim.
 *
 * Inserted immediately after the `interface` keyword of a unit the file template has just produced, so
 * it starts with the blank line that separates it from that keyword and ends without one — the template
 * already has a blank line before `implementation`.
 *
 * Every indent is hard-coded and every one was **measured**, not guessed: the candidate text was
 * reformatted and compared until *Reformat Code* was a no-op. Two layouts parse and compile identically
 * and only one agrees with the formatter:
 *
 * - `type` and the declaration on **one** line, at indent 2. Putting `type` on a line of its own pushes
 *   the declaration to 4 and therefore its members to 6, while [PascalAccessorText.MEMBER_INDENT] is 4
 *   — so a field added later by the diagram would be indented wrongly in a file this object wrote.
 *   One layout for the whole feature set, or the two generators disagree about the same class.
 * - `uses` at 2 and its item at 4, because `INTERFACE_SECTION` is an indenting parent.
 *
 * `PascalNewClassTest.testReformattingTheGeneratedUnitChangesNothing` pins the agreement, so a change to
 * either side fails instead of drifting.
 */
internal object PascalNewUnitText {

    private const val SECTION_INDENT = "  "
    private const val ITEM_INDENT = "    "

    fun interfaceBlock(parentUnit: String?, className: String, parentName: String): String = buildString {
        append('\n')
        if (parentUnit != null) {
            append('\n').append(SECTION_INDENT).append("uses")
            append('\n').append(ITEM_INDENT).append(parentUnit).append(';')
        }
        append('\n')
        append('\n').append(SECTION_INDENT).append("type $className = class($parentName)")
        append('\n').append(SECTION_INDENT).append("public")
        append('\n').append(SECTION_INDENT).append("end;")
    }
}
