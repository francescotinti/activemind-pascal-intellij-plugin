package com.activemind.intellij.pascal.lang

import com.activemind.intellij.pascal.toolchain.PascalCompilerDriver
import com.intellij.openapi.project.Project

/**
 * Which skeleton File | New and New Class write (ADR-0005): the project's compiler decides. Free Pascal's
 * carry `{$mode objfpc}{$H+}`; Blaise has no modes and ignores the directive, so its skeletons do not say it.
 */
object PascalFileTemplates {

    fun unit(project: Project): String = if (isBlaise(project)) "Pascal Blaise Unit" else "Pascal Unit"

    fun program(project: Project): String = if (isBlaise(project)) "Pascal Blaise Program" else "Pascal Program"

    private fun isBlaise(project: Project): Boolean = PascalCompilerDriver.forProject(project).dialect == PascalDialect.BLAISE
}
