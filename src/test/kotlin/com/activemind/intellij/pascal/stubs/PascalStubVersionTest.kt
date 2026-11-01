package com.activemind.intellij.pascal.stubs

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

/**
 * The stub version must move whenever the grammar does (CLAUDE.md §11.4).
 *
 * This test exists because of a specific failure. Between 1.5.0 and 1.7.0 the grammar changed three
 * times — `exceptPart`, `propertyDecl`, `classBody` — while `stubVersion` stayed at 6. A stub tree
 * records which AST nodes carried stubs, so a changed rule means the same text parses into a different
 * shape and the persisted tree no longer lines up with the new parse. The platform throws
 * `Stub count (77) doesn't match stubbed node length (248)` while a completion contributor is running,
 * which takes the whole completion session with it: the user sees an empty popup and no reason for it,
 * and the plugin looks broken in a place unrelated to the change that broke it.
 *
 * Nothing in the build could notice, because the two files have no compile-time relationship. This
 * fingerprint is that relationship. When it fails, the fix is to read the diff, decide whether the tree
 * shape changed, and — it almost always did — bump `stubVersion` and record the new fingerprint here.
 */
class PascalStubVersionTest {

    @Test
    fun `the grammar has not changed without the stub version moving`() {
        val grammar = Path.of("src/main/grammar/Pascal.bnf")
        val fingerprint = MessageDigest.getInstance("SHA-256")
            .digest(Files.readAllBytes(grammar))
            .joinToString("") { "%02x".format(it) }

        assertEquals(
            """
            Pascal.bnf has changed since stubVersion was last set.

            A grammar change alters which AST nodes carry stubs, so every persisted stub tree built by
            the previous grammar is now inconsistent with what the parser produces. The platform detects
            that as "Stub count (N) doesn't match stubbed node length (M)" and aborts whatever was
            running — in practice, code completion.

            Do this:
              1. bump `stubVersion` in PascalStubDefinition, which discards the stale index;
              2. replace GRAMMAR_FINGERPRINT below with $fingerprint.
            """.trimIndent(),
            GRAMMAR_FINGERPRINT,
            fingerprint,
        )
    }

    private companion object {
        /** SHA-256 of `src/main/grammar/Pascal.bnf` as of stubVersion 9 (the grammar changed at 9: the `inherited` mixin). */
        const val GRAMMAR_FINGERPRINT = "45341c8c9a09d98d41c67e8bb89c3e12402116ff2dc0d4f1667d44512c3a863c"
    }
}
