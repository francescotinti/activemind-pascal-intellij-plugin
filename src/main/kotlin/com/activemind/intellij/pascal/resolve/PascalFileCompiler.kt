package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.intellij.openapi.project.Project

/**
 * The compiler of ONE file, when it is not the project's (`PascalFile.ownCompiler`).
 *
 * A Pascal file is compiled by the project's compiler and asks the `PascalCompilerDriver` what that provides.
 * A Pascal Server Page is not: its compiler is the interpreter inside the server, whatever the project builds
 * its units with (CLAUDE.md 0-bis 20). What such a compiler gives a file is answered here, and every place
 * that would otherwise ask the project's compiler — the scope walk, the implicit units, completion — asks
 * the file first.
 */
interface PascalFileCompiler {

    /** The names the compiler knows by itself, offered by completion as "builtin". */
    val builtins: PascalBuiltinNames

    /** The declarations in scope in every such file, after the file's own: innermost first, these come last. */
    fun declarations(project: Project): List<PascalNamedElement>

    /** The keywords completion offers in such a file. */
    val keywords: List<String>
}
