package com.activemind.intellij.pascal.psp

import com.activemind.intellij.pascal.lang.PascalLanguage
import com.activemind.intellij.pascal.psi.PascalConstDecl
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalInterfaceSection
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiFileFactory
import com.intellij.psi.util.PsiTreeUtil

/**
 * What the server gives every page: `Request`, `Response`, `Server`, `Session`, `Application`, `DB`, their
 * classes and the global functions (`Write`, `FormatDateTime`…).
 *
 * The server registers them with Pascal Script at run time, so no source the project holds declares them.
 * They are declared here instead, in `resources/psp/PspServerApi.pas`: a transcription of the server's
 * `ScriptOnUses` (the commit is named in that file), read once per project into a Pascal tree of its own.
 * Real declarations and not a list of names, because member completion, Parameter Info and the documentation
 * card all work from a declaration (CLAUDE.md Appendice E: through PSI and resolve, never around them).
 *
 * The tree is not in the project and not indexed: its names reach a page through the scope walk
 * (`PascalScopes.visibleDeclarations`, by way of `PascalFile.ownCompiler`), and its own type names resolve
 * inside it. It is marked [PascalFile.COMPILER_PROVIDED], so its classes get no implicit `TObject`: measured,
 * `Request.Free` is "Unknown identifier" on the server.
 */
@Service(Service.Level.PROJECT)
class PspServerApi(private val project: Project) {

    private val file: PascalFile by lazy {
        val text = PspServerApi::class.java.getResource(RESOURCE)!!.readText()
        (PsiFileFactory.getInstance(project).createFileFromText(FILE_NAME, PascalLanguage, text, false, true) as PascalFile)
            .also { it.putUserData(PascalFile.COMPILER_PROVIDED, true) }
    }

    /** The classes, the variables and the functions: what the unit's interface declares at its top level. */
    val declarations: List<PascalNamedElement> by lazy {
        val section = PsiTreeUtil.findChildOfType(file, PascalInterfaceSection::class.java) ?: return@lazy emptyList()
        PsiTreeUtil.findChildrenOfType(section, PascalNamedElement::class.java).filter { declaration ->
            (declaration is PascalTypeDecl || declaration is PascalVarDecl || declaration is PascalRoutineDecl || declaration is PascalConstDecl) &&
                PsiTreeUtil.getParentOfType(declaration, PascalTypeDecl::class.java, true) == null
        }
    }

    companion object {
        const val FILE_NAME: String = "PspServerApi.pas"
        private const val RESOURCE = "/psp/PspServerApi.pas"

        fun getInstance(project: Project): PspServerApi = project.service()
    }
}
