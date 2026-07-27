package com.activemind.intellij.pascal.inspections

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalBlock
import com.activemind.intellij.pascal.psi.PascalImplementationSection
import com.activemind.intellij.pascal.psi.PascalInterfaceSection
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.codeInspection.LocalInspectionTool
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.util.PsiTreeUtil

/**
 * A routine declared in the `interface` with no implementation (CLAUDE.md §17.1 point 4).
 *
 * Free Pascal rejects this outright, so it is a compile error rather than a matter of taste — but the
 * plugin only says so when it can see the whole unit. §20.6 forbids pairing by name alone, so the match
 * is on name **and** parameter count.
 *
 * Silent in a file that uses `{$I}` includes: the implementation may legitimately arrive from an included
 * fragment, which is not composed into the unit yet (§20.5).
 */
class PascalMissingImplementationInspection : LocalInspectionTool() {

    override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): PsiElementVisitor =
        object : PsiElementVisitor() {
            override fun visitElement(element: PsiElement) {
                val interfaceSection = element as? PascalInterfaceSection ?: return
                val file = interfaceSection.containingFile
                if (!PascalInspectionGuards.canReasonAbout(file)) return

                val implementation = PsiTreeUtil.findChildOfType(file, PascalImplementationSection::class.java)
                    ?: return
                val implemented = PsiTreeUtil.findChildrenOfType(implementation, PascalRoutineDecl::class.java)
                    .filter { hasBody(it) }
                    .map { signatureOf(it) }
                    .toSet()

                PsiTreeUtil.findChildrenOfType(interfaceSection, PascalRoutineDecl::class.java)
                    .filterNot { hasBody(it) }
                    .forEach { declared ->
                        if (signatureOf(declared) in implemented) return@forEach
                        val name = declared.name ?: return@forEach
                        holder.registerProblem(
                            declared.nameIdentifier ?: declared,
                            PascalBundle.message("inspection.missingImplementation.message", name),
                            PascalImplementRoutineFix(),
                        )
                    }
            }
        }

    private companion object {
        fun hasBody(routine: PascalRoutineDecl): Boolean =
            PsiTreeUtil.findChildOfType(routine, PascalBlock::class.java) != null

        /**
         * Name plus parameter count.
         *
         * §20.6 is explicit that declaration and implementation must not be paired by name alone —
         * overloads share a name, and reporting one of them as unimplemented because another was found
         * would be exactly the false positive §17.2 rules out.
         */
        fun signatureOf(routine: PascalRoutineDecl): String {
            val name = routine.name?.toPascalKey().orEmpty()
            val parameters = PsiTreeUtil.findChildOfType(
                routine,
                com.activemind.intellij.pascal.psi.PascalParameterList::class.java,
            )
            // Counted inside the IDENTIFIER_LISTs only. Counting every identifier in the parameter list
            // also counts the TYPE names, so `(A: Integer)` came out as arity 2 and every single-parameter
            // routine matched every two-parameter one.
            val arity = parameters
                ?.let { PsiTreeUtil.findChildrenOfType(it, com.activemind.intellij.pascal.psi.PascalParameter::class.java) }
                ?.sumOf { parameter ->
                    parameter.node.findChildByType(PascalTypes.IDENTIFIER_LIST)
                        ?.getChildren(null)
                        ?.count { it.elementType == PascalTypes.IDENTIFIER }
                        ?: 0
                }
                ?: 0
            return "$name/$arity"
        }
    }
}
