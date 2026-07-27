package com.activemind.intellij.pascal.types

import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.PascalVisibilitySection
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil

/**
 * Member visibility.
 *
 * Markers are **contextual keywords** in Pascal — plain identifiers to the lexer — so they are
 * recognised by text here rather than by token type. A member's visibility is the last marker that
 * appeared before it in the class body; members declared before any marker are `public` in FPC's
 * `objfpc` mode (and `published` for classes in some dialects, which does not change access).
 */
enum class PascalVisibility {
    STRICT_PRIVATE,
    PRIVATE,
    STRICT_PROTECTED,
    PROTECTED,
    PUBLIC,
    PUBLISHED,
    AUTOMATED,
    ;

    /** Whether a member with this visibility can be accessed from outside its declaring type. */
    val isAccessibleFromOutside: Boolean
        get() = this == PUBLIC || this == PUBLISHED || this == AUTOMATED

    companion object {

        private val BY_NAME = mapOf(
            "private" to PRIVATE,
            "protected" to PROTECTED,
            "public" to PUBLIC,
            "published" to PUBLISHED,
            "automated" to AUTOMATED,
        )

        fun fromMarkerText(text: String): PascalVisibility? {
            val words = text.trim().split(Regex("\\s+")).map { it.toPascalKey() }
            return when {
                words.size >= 2 && words[0] == "strict" && words[1] == "private" -> STRICT_PRIVATE
                words.size >= 2 && words[0] == "strict" && words[1] == "protected" -> STRICT_PROTECTED
                else -> BY_NAME[words.firstOrNull()]
            }
        }

        /**
         * Visibility of [member] inside its class/record body.
         *
         * The body's direct children are `memberDecl` wrappers, not the declarations themselves,
         * so both the marker and the member are looked for INSIDE each wrapper — walking
         * `member.parent` alone would never see a marker.
         */
        fun of(member: PsiElement): PascalVisibility {
            // A stub-backed member carries its visibility, because the marker that decides it lives in
            // the body — which is exactly what the stub exists to avoid loading. Without this the filter
            // would default everything to PUBLIC and quietly offer private members to importers.
            (member as? com.intellij.psi.StubBasedPsiElement<*>)?.stub?.let { stub ->
                if (stub is com.activemind.intellij.pascal.stubs.PascalDeclarationStub<*>) {
                    return stub.visibility
                }
            }

            val body = PsiTreeUtil.getParentOfType(
                member,
                com.activemind.intellij.pascal.psi.PascalClassType::class.java,
                com.activemind.intellij.pascal.psi.PascalRecordType::class.java,
            ) ?: return PUBLIC

            var current = PUBLIC
            for (child in body.children) {
                if (PsiTreeUtil.isAncestor(child, member, false)) break

                val marker = child as? PascalVisibilitySection
                    ?: PsiTreeUtil.findChildOfType(child, PascalVisibilitySection::class.java)
                marker?.let { fromMarkerText(it.text)?.let { visibility -> current = visibility } }
            }
            return current
        }
    }
}
