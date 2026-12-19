package com.activemind.intellij.pascal.psi

import com.activemind.intellij.pascal.lang.PascalFileType
import com.activemind.intellij.pascal.lang.PascalLanguage
import com.intellij.extapi.psi.PsiFileBase
import com.intellij.lang.Language
import com.intellij.openapi.util.Key
import com.intellij.psi.FileViewProvider
import com.intellij.psi.PsiElement
import com.intellij.psi.SmartPsiElementPointer

/**
 * Root PSI element of an Object Pascal file.
 *
 * Deliberately does no project scanning and caches nothing derivable from the PSI
 * (CLAUDE.md §9.6).
 *
 * A file may be a **debugger fragment** (1.43.0): the text of an Evaluate, watch or condition field, parsed
 * on its own (`fragmentFile` in the grammar) and resolved as if written at [fragmentContext], a leaf of the
 * real file at the frame's line. The context travels as *copyable* user data so the copy completion makes
 * of the file keeps it; nothing in the resolver reads [getContext] — the hop to the host is explicit
 * (`PascalFragmentHosts`, `PascalScopes.visibleDeclarations`), because the walk climbs parents and stops here.
 *
 * Open for one subclass: a Pascal Server Page (`psp/PspFile`), the same tree under its own language.
 */
open class PascalFile(viewProvider: FileViewProvider, language: Language = PascalLanguage) : PsiFileBase(viewProvider, language) {

    override fun getFileType(): com.intellij.openapi.fileTypes.FileType = PascalFileType

    /** A debugger fragment: parsed as one expression (`PascalFileElementType`), completed with expression words only. */
    val isDebuggerFragment: Boolean
        get() = getCopyableUserData(DEBUGGER_FRAGMENT) == true

    /** The element of the real file a debugger fragment is resolved from; null for an ordinary file or without a position. */
    val fragmentContext: PsiElement?
        get() = getCopyableUserData(FRAGMENT_CONTEXT)?.element

    /**
     * The compiler of this file when it is not the project's: null for every Pascal file, the server's interpreter for a
     * page (`psp/PspFile`). Asked before the project's `PascalCompilerDriver` wherever names are provided.
     */
    open val ownCompiler: com.activemind.intellij.pascal.resolve.PascalFileCompiler?
        get() = null

    /** Whether the project's compiler puts its implicit units (`System`…) before this file. */
    val hasImplicitUnits: Boolean
        get() = ownCompiler == null && getUserData(COMPILER_PROVIDED) != true

    override fun getContext(): PsiElement? = fragmentContext ?: super.getContext()

    override fun toString(): String = if (isDebuggerFragment) "Object Pascal Fragment" else "Object Pascal File"

    companion object {
        /** Set by `PascalExpressionFragments.create` before the tree is built; copied to the completion copy. */
        val DEBUGGER_FRAGMENT: Key<Boolean> = Key.create("pascal.fragment")

        /**
         * Set on a file of declarations a compiler other than the project's provides (the server's API for a
         * page, `psp/PspServerApi`): nothing of the project's compiler applies in it — no implicit `System`
         * unit, no implicit `TObject` under its classes.
         */
        val COMPILER_PROVIDED: Key<Boolean> = Key.create("pascal.compilerProvided")

        /** Set by `PascalExpressionFragments.create`; a smart pointer survives edits of the host and goes null with its line. */
        val FRAGMENT_CONTEXT: Key<SmartPsiElementPointer<PsiElement>> = Key.create("pascal.fragment.context")
    }
}
