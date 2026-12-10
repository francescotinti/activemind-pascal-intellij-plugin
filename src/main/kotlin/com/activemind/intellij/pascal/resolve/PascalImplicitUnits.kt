package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.toolchain.PascalMode
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.psi.search.GlobalSearchScope

/**
 * The units every Pascal file uses without saying so: `System` always, `ObjPas` in the `objfpc` and `delphi`
 * modes (it redefines `Integer` as `LongInt` and brings the Delphi-style string routines). FPC inserts them
 * before the `uses` clause, so anything the file names explicitly shadows them.
 *
 * Resolved through the unit index like a `uses` entry: with the FPC sources configured, `System` is
 * `rtl/<os>/system.pp` and `TObject` is two includes below it (`sysunixh.inc` → `systemh.inc` → `objpash.inc`).
 * Without them there is nothing to import, and resolution behaves as it did before 1.32.0. A unit never imports
 * itself: `system.pp` is the one file in which `System` is not implicit.
 */
object PascalImplicitUnits {

    fun namesFor(file: PascalFile): List<String> {
        // The implicit units are the project's compiler's. A page is compiled by Pascal Script, which has no
        // `System` unit, and the server's declarations stand outside any compiler of the project.
        if (!file.hasImplicitUnits) return emptyList()
        val settings = PascalToolchainSettings.getInstance(file.project)
        return settings.driver.implicitUnitNames(settings.mode)
    }

    /** The `System` unit of the project, or null when no FPC sources are configured. */
    fun systemUnit(project: com.intellij.openapi.project.Project): PascalFile? {
        if (project.isDefault) return null
        return PascalUnitResolver.findUnit(project, "System", GlobalSearchScope.allScope(project))
    }

    /**
     * The `TObject` every ancestor-less class descends from: the complete declaration exported by the `System`
     * unit. Looked up there and not through the scope of the class — a class is never declared inside a `with`,
     * and walking the scope of a member reference that sits in one would re-enter member lookup.
     */
    fun implicitTObject(project: com.intellij.openapi.project.Project): com.activemind.intellij.pascal.psi.PascalTypeDecl? {
        val system = systemUnit(project) ?: return null
        val candidates = PascalImportedSymbols.publicDeclarationsCached(system)
            .filterIsInstance<com.activemind.intellij.pascal.psi.PascalTypeDecl>()
            .filter { it.name.equals("TObject", ignoreCase = true) }
        return PascalForwardDeclarations.preferComplete(candidates).firstOrNull()
    }

    fun unitsFor(file: PascalFile): List<PascalFile> {
        if (file.project.isDefault) return emptyList()
        val scope = GlobalSearchScope.allScope(file.project)
        return namesFor(file)
            .mapNotNull { PascalUnitResolver.findUnit(file.project, it, scope) }
            .filter { it != file }
    }
}
