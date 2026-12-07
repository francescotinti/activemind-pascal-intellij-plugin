package com.activemind.intellij.pascal.psi.impl

import com.intellij.lang.ASTNode

/** The segments of the name a routine heading declares, owner first — see `PascalNamedElementSupport`. */
object PascalRoutineNames {
    fun segmentsOf(heading: ASTNode): List<ASTNode> = PascalNamedElementSupport.routineNameSegments(heading)
}
