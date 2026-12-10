package com.activemind.intellij.pascal.completion.postfix

import com.activemind.intellij.pascal.lang.PascalDialect
import com.activemind.intellij.pascal.util.PascalIdentifiers
import com.intellij.codeInsight.template.Template
import com.intellij.codeInsight.template.TemplateManager
import com.intellij.codeInsight.template.postfix.templates.PostfixTemplateProvider
import com.intellij.codeInsight.template.postfix.templates.StringBasedPostfixTemplate
import com.intellij.openapi.util.Condition
import com.intellij.psi.PsiElement

/**
 * One postfix template: a key, a live-template string with `$expr$` and `$END$`, and a type gate.
 *
 * `StringBasedPostfixTemplate` does the work — it removes the expression, inserts the template with the
 * expression text bound to `$expr$`, and leaves the caret at `$END$` — so a Pascal template is only its
 * text. The constructors that take a provider are the ones used; the ones without are deprecated.
 *
 * The five-argument constructor is `(name, key, example, selector, provider)`: the **key carries the
 * dot**. Read as `(id, name, example, …)` it silently produces a template keyed `if` that the engine,
 * which looks up `.if`, never finds. Verified with `javap`; the signature alone does not say which is which.
 */
internal open class PascalPostfixTemplate(
    name: String,
    example: String,
    private val text: String,
    provider: PostfixTemplateProvider,
    gate: Condition<in PsiElement> = Condition { true },
) : StringBasedPostfixTemplate(name, ".$name", example, PascalPostfixExpressionSelector(gate), provider) {

    override fun getTemplateString(element: PsiElement): String = PascalPostfixIndent.apply(text, element)

    override fun shouldReformat(): Boolean = false

    override fun createTemplate(manager: TemplateManager, templateString: String): Template =
        PascalPostfixIndent.ownIndentation(super.createTemplate(manager, templateString))
}

/**
 * Re-bases a template's continuation lines on the statement's own indentation.
 *
 * The template text is written with the body one level in (`"\n  $END$"`), as if the statement sat
 * in column zero. The engine inserts that text literally, so a statement indented by two spaces would
 * get a body indented by two — the same column as the `if`, not inside it. Reformatting afterwards
 * (`shouldReformat`) was tried first and put the empty body line at a different column depending on
 * what followed it, so the indentation is computed here, once, from the line the statement is on.
 */
internal object PascalPostfixIndent {

    /**
     * The engine's own line indentation is switched off along with reformatting. Left on, it asks the
     * formatter to adjust each new line, and the formatter's answer for an empty line after `then` or
     * `do` depended on what followed it: two different columns for the same template.
     */
    fun ownIndentation(template: Template): Template = template.also { it.setToIndent(false) }

    fun apply(text: String, element: PsiElement): String {
        val document = element.containingFile?.fileDocument ?: return text
        val start = element.textRange.startOffset
        val lineStart = document.getLineStartOffset(document.getLineNumber(start))
        val indent = document.charsSequence.subSequence(lineStart, start).takeWhile { it == ' ' || it == '\t' }
        return text.replace("\n", "\n$indent")
    }
}

/**
 * `.for`: the one template whose text depends on the type.
 *
 * An integer counts `0` to `expr - 1`; an array runs `Low(expr)` to `High(expr)`. Anything else — and
 * in particular Unknown — is not offered, because the two texts are not interchangeable and a wrong
 * guess compiles into the wrong loop. The loop variable is `I`, as the `fori` live template has it, and
 * declaring it stays the user's job.
 */
internal class PascalForPostfixTemplate(provider: PostfixTemplateProvider) : StringBasedPostfixTemplate(
    "for",
    ".for",
    "for I := 0 to expr - 1 do",
    PascalPostfixExpressionSelector(Condition { element ->
        val type = PascalPostfixTyping.typeOf(element)
        PascalPostfixTyping.isIntegerLike(type) || PascalPostfixTyping.isArray(type)
    }),
    provider,
) {
    override fun getTemplateString(element: PsiElement): String = PascalPostfixIndent.apply(
        if (PascalPostfixTyping.isArray(PascalPostfixTyping.typeOf(element))) {
            "for \$VAR\$ := Low(\$expr\$) to High(\$expr\$) do\n  \$END\$"
        } else {
            "for \$VAR\$ := 0 to \$expr\$ - 1 do\n  \$END\$"
        },
        element,
    )

    override fun shouldReformat(): Boolean = false

    override fun createTemplate(manager: TemplateManager, templateString: String): Template =
        PascalPostfixIndent.ownIndentation(super.createTemplate(manager, templateString))

    override fun setVariables(template: Template, element: PsiElement) {
        template.addVariable("VAR", "", "\"I\"", true)
    }
}

internal object PascalPostfixTemplateSet {

    fun of(provider: PostfixTemplateProvider): Set<com.intellij.codeInsight.template.postfix.templates.PostfixTemplate> = setOf(
        PascalPostfixTemplate("if", "if expr then", "if \$expr\$ then\n  \$END\$", provider),
        PascalPostfixTemplate("ifn", "if not (expr) then", "if not (\$expr\$) then\n  \$END\$", provider),
        PascalPostfixTemplate(
            "nil", "if expr = nil then", "if \$expr\$ = nil then\n  \$END\$", provider,
            Condition { PascalPostfixTyping.canBeNil(PascalPostfixTyping.typeOf(it)) },
        ),
        PascalPostfixTemplate(
            "notnil", "if expr <> nil then", "if \$expr\$ <> nil then\n  \$END\$", provider,
            Condition { PascalPostfixTyping.canBeNil(PascalPostfixTyping.typeOf(it)) },
        ),
        PascalForPostfixTemplate(provider),
        PascalPostfixTemplate("while", "while expr do", "while \$expr\$ do\n  \$END\$", provider),
        PascalPostfixTemplate(
            "with", "with expr do", "with \$expr\$ do\n  \$END\$", provider,
            // Not in a Blaise file: "'with' is not supported in Blaise" (0.16.2), and the key would write an error.
            Condition {
                PascalIdentifiers.dialectOf(it) != PascalDialect.BLAISE && PascalPostfixTyping.hasMembers(PascalPostfixTyping.typeOf(it))
            },
        ),
    )
}
