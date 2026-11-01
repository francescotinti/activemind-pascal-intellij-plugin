package com.activemind.intellij.pascal.index

import com.activemind.intellij.pascal.directives.PascalDirective
import com.activemind.intellij.pascal.directives.PascalDirectiveKind
import com.activemind.intellij.pascal.lang.PascalFileType
import com.activemind.intellij.pascal.lexer.PascalLexerAdapter
import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.util.indexing.DataIndexer
import com.intellij.util.indexing.DefaultFileTypeSpecificInputFilter
import com.intellij.util.indexing.FileBasedIndex
import com.intellij.util.indexing.FileContent
import com.intellij.util.indexing.ID
import com.intellij.util.indexing.ScalarIndexExtension
import com.intellij.util.io.EnumeratorStringDescriptor
import com.intellij.util.io.KeyDescriptor

/**
 * Which files each source includes, keyed on the included file's name (CLAUDE.md §20.5).
 *
 * It exists to answer the question backwards: *which unit does this fragment belong to?* Most of the
 * RTL's public interface is not written in the unit that exports it — `SysUtils` declares almost nothing
 * itself and reaches `IntToStr` through `{$i sysutilh.inc}` and then `{$i sysstrh.inc}`. Without this
 * index a declaration found in a fragment has no unit, so it cannot be offered for import and cannot be
 * said to be public.
 *
 * A file-based index rather than a stub: the relation is between files, has no PSI to hang off, and is
 * needed for `.inc` files, which contribute no unit stub of their own.
 */
class PascalIncludeIndex : ScalarIndexExtension<String>() {

    override fun getName(): ID<String, Void?> = NAME

    /**
     * Lexes rather than pattern-matching the text.
     *
     * The lexer is the component that already knows a directive from a comment and from an apostrophe
     * inside a string; a regular expression over raw source would find `{$I x.inc}` written inside a
     * comment, and Appendix E forbids regular expressions for structural parsing for exactly this
     * reason. Lexing is cheap enough for indexing — no PSI is built.
     */
    override fun getIndexer(): DataIndexer<String, Void?, FileContent> = DataIndexer { content ->
        includedNamesIn(content.contentAsText).associateWith { null }
    }

    override fun getKeyDescriptor(): KeyDescriptor<String> = EnumeratorStringDescriptor.INSTANCE

    override fun getVersion(): Int = 1

    override fun getInputFilter(): FileBasedIndex.InputFilter =
        DefaultFileTypeSpecificInputFilter(PascalFileType)

    override fun dependsOnFileContent(): Boolean = true

    companion object {
        val NAME: ID<String, Void?> = ID.create("pascal.include.edges")

        /**
         * Names of the files included by [text], normalised to the bare file name in lower case.
         *
         * The bare name is the key because that is what a lookup has to go on: `{$i sysutilh.inc}` and
         * `{$i objpas/sysutilh.inc}` name the same file, and the directory part is a search hint rather
         * than an identity.
         */
        fun includedNamesIn(text: CharSequence): Set<String> {
            val lexer = PascalLexerAdapter()
            lexer.start(text)
            val names = mutableSetOf<String>()

            while (lexer.tokenType != null) {
                if (lexer.tokenType == PascalTypes.COMPILER_DIRECTIVE) {
                    includedNameIn(text.subSequence(lexer.tokenStart, lexer.tokenEnd).toString())
                        ?.let(names::add)
                }
                lexer.advance()
            }
            return names
        }

        /** The bare file name an include directive names, or null when the directive is not one. */
        fun includedNameIn(directiveText: String): String? = includedNameOf(PascalDirective.parse(directiveText) ?: return null)

        fun includedNameOf(directive: PascalDirective): String? {
            if (directive.kind != PascalDirectiveKind.INCLUDE) return null

            val path = directive.argument.trim().trim('\'')
            // `{$I+}` and `{$I-}` are the I/O-checking switch; they share the letter with the include.
            if (path.isEmpty() || path == "+" || path == "-") return null

            return path.replace('\\', '/').substringAfterLast('/').lowercase()
        }
    }
}
