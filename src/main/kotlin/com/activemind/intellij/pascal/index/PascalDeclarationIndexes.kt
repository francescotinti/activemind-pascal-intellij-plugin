package com.activemind.intellij.pascal.index

import com.activemind.intellij.pascal.psi.PascalConstDecl
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.activemind.intellij.pascal.stubs.PascalDeclarationStub
import com.activemind.intellij.pascal.psi.PascalImplementationSection
import com.activemind.intellij.pascal.psi.PascalInterfaceSection
import com.activemind.intellij.pascal.psi.PascalLibraryHeader
import com.activemind.intellij.pascal.psi.PascalProgramHeader
import com.activemind.intellij.pascal.psi.PascalUnitHeader
import com.intellij.psi.PsiElement
import com.intellij.psi.StubBasedPsiElement
import com.intellij.psi.stubs.StringStubIndexExtension
import com.intellij.psi.stubs.StubIndexKey
import com.intellij.psi.util.PsiTreeUtil

/** Top-level type declarations, by normalised name (CLAUDE.md §11.5). */
class PascalTypeIndex : StringStubIndexExtension<PascalTypeDecl>() {
    override fun getKey(): StubIndexKey<String, PascalTypeDecl> = KEY
    // 2: include fragments now contribute public declarations (see PascalDeclarationVisibility).
    override fun getVersion(): Int = 2

    companion object {
        val KEY: StubIndexKey<String, PascalTypeDecl> = StubIndexKey.createIndexKey("pascal.type.name")
    }
}

/** Top-level routines, by normalised name. Overloads share a key, which is correct: they share a name. */
class PascalRoutineIndex : StringStubIndexExtension<PascalRoutineDecl>() {
    override fun getKey(): StubIndexKey<String, PascalRoutineDecl> = KEY
    override fun getVersion(): Int = 2

    companion object {
        val KEY: StubIndexKey<String, PascalRoutineDecl> =
            StubIndexKey.createIndexKey("pascal.routine.name")
    }
}

/**
 * Top-level constants **and** variables.
 *
 * §11.5 names only `PascalConstantIndex`, and one index serves both because callers always want the
 * same thing from them — a value-carrying name visible from another unit — and never need to know
 * which keyword declared it. A second index would double the on-disk cost to express a distinction
 * no query makes.
 */
class PascalConstantIndex : StringStubIndexExtension<PsiElement>() {
    override fun getKey(): StubIndexKey<String, PsiElement> = KEY
    override fun getVersion(): Int = 2

    companion object {
        val KEY: StubIndexKey<String, PsiElement> = StubIndexKey.createIndexKey("pascal.constant.name")
    }
}

/**
 * Whether a declaration is visible to a unit that imports it (CLAUDE.md §12.2).
 *
 * Reads the stub when there is one — the point of the exercise, since it answers without a parse — and
 * falls back to the PSI for a file that is already open, where the AST is present anyway.
 */
object PascalDeclarationVisibility {

    fun isInterfaceVisible(declaration: PsiElement): Boolean {
        (declaration as? StubBasedPsiElement<*>)?.stub?.let { stub ->
            if (stub is PascalDeclarationStub<*>) return stub.interfaceVisible
        }
        return computeFromPsi(declaration)
    }

    /**
     * Also used at stub-building time, when there is no stub yet by definition.
     *
     * A declaration in an include fragment counts as public. It has no interface section to sit in —
     * a `.inc` has no sections at all — yet most of the RTL's public interface is written in one:
     * `IntToStr` lives in `sysstrh.inc`, which `SysUtils` reaches through two levels of `{$i}`.
     * Requiring an interface ancestor made every one of those declarations private and invisible.
     *
     * The trade-off is deliberate and one-sided. A fragment included *only* from an implementation
     * section is now treated as public, so a name may be offered that the compiler would reject. The
     * opposite error — hiding the entire public interface of the standard library — costs far more, and
     * §17.2's demand for few false positives applies to what is *reported*, while this decides what is
     * *offered*.
     */
    fun computeFromPsi(declaration: PsiElement): Boolean {
        if (PsiTreeUtil.getParentOfType(declaration, PascalInterfaceSection::class.java) != null) return true
        if (PsiTreeUtil.getParentOfType(declaration, PascalImplementationSection::class.java) != null) return false
        return isFragment(declaration.containingFile)
    }

    /** A file with no header of its own: an include fragment, never a unit, program or library. */
    private fun isFragment(file: PsiElement?): Boolean {
        if (file == null) return false
        return PsiTreeUtil.findChildOfAnyType(
            file,
            PascalUnitHeader::class.java,
            PascalProgramHeader::class.java,
            PascalLibraryHeader::class.java,
        ) == null
    }
}

/** Every index key a declaration of the given kind contributes to. */
internal fun namesOf(declaration: PsiElement): List<String> {
    val named = declaration as? com.activemind.intellij.pascal.psi.PascalNamedElement
    // A declaration list introduces several names (`A, B: Integer`); each must be its own key, or
    // only the first would ever be found.
    val identifiers = declaration.node
        ?.findChildByType(com.activemind.intellij.pascal.psi.PascalTypes.IDENTIFIER_LIST)
        ?.getChildren(null)
        ?.filter { it.elementType == com.activemind.intellij.pascal.psi.PascalTypes.IDENTIFIER }
        ?.map { it.text }
        .orEmpty()
    return identifiers.ifEmpty { listOfNotNull(named?.name) }
}

/**
 * Class and record members — fields, properties, methods and enum members — by normalised name
 * (CLAUDE.md §11.5).
 *
 * One index for all member kinds, because every query asks the same question: "is there a member called
 * this?". Splitting by kind would multiply the on-disk cost to express a distinction the caller then
 * discards by checking the PSI type anyway.
 *
 * Methods appear here as well as in `PascalRoutineIndex`: a `routineDecl` inside a class body is both a
 * routine and a member, and which index a caller reaches for depends on whether it is resolving
 * `Something.Method` or a bare name.
 */
class PascalMemberIndex : StringStubIndexExtension<PsiElement>() {
    override fun getKey(): StubIndexKey<String, PsiElement> = KEY
    override fun getVersion(): Int = 1

    companion object {
        val KEY: StubIndexKey<String, PsiElement> = StubIndexKey.createIndexKey("pascal.member.name")
    }
}

/**
 * Types keyed on the normalised name of each type they DERIVE FROM — not on their own name.
 *
 * The inverse of what a type's own stub already knows. `PascalDeclarationStub.ancestorNames` has
 * carried the heritage clause since stubs existed, but it was only ever readable *from* a type, so
 * "which types derive from this one?" had no answer short of enumerating every type in the project and
 * reading each one's ancestors — the project-wide scan §0.1 forbids. `docs/ROADMAP.md` names the same gap
 * from the interface side: implementors were unreachable, so that navigation only worked downwards.
 *
 * Base classes and interfaces share one key space, because `classHeritage` does not distinguish them
 * (`class(TParent, IFoo)` is one flat list) and resolving them here would mean resolution during stub
 * building, which §11.5 forbids. Callers that need the distinction get it from
 * `PascalHeritageResolver.heritageOf`, which has the body in hand and can decide it properly.
 *
 * Keys go through `toPascalAncestorKey()`, so the written form — qualified, generic, `specialize`d —
 * reduces to the same bare name a lookup starts from.
 */
class PascalAncestorIndex : StringStubIndexExtension<PascalTypeDecl>() {
    override fun getKey(): StubIndexKey<String, PascalTypeDecl> = KEY
    override fun getVersion(): Int = 1

    companion object {
        val KEY: StubIndexKey<String, PascalTypeDecl> =
            StubIndexKey.createIndexKey("pascal.ancestor.name")
    }
}

/**
 * Helpers, keyed on the normalised name of the type they EXTEND — not on their own name.
 *
 * "Which helper applies to TBar?" is the only question ever asked of helpers, and answering it by
 * enumerating every declaration of every used unit was a full PSI walk sitting on the member-completion
 * path. Keying the index by target turns it into a lookup.
 */
class PascalHelperIndex : StringStubIndexExtension<PascalTypeDecl>() {
    override fun getKey(): StubIndexKey<String, PascalTypeDecl> = KEY
    override fun getVersion(): Int = 1

    companion object {
        val KEY: StubIndexKey<String, PascalTypeDecl> =
            StubIndexKey.createIndexKey("pascal.helper.target")
    }
}
