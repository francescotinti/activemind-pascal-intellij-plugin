package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.refactoring.PascalRoutinePairs
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.psi.util.PsiTreeUtil

/**
 * What a class already declares, normalised.
 *
 * Every generator has to answer the same question before writing anything — "is this name taken?" —
 * and the answer decides between generating, skipping, and producing a unit that no longer compiles.
 * One place to ask it, because two places would eventually disagree, and the way they would disagree is
 * a duplicate method: the file stops compiling and the generator looks like it corrupted the code.
 *
 * All keys go through `toPascalKey()`: Pascal is case-insensitive, so `GetImporto` and `getimporto` are
 * the same member and must collide.
 */
internal data class PascalExistingMembers(
    /** Method names, declared in the class body. */
    val routines: Set<String>,
    val properties: Set<String>,
    val fields: Set<String>,
    /** Methods that already have a body in the implementation section: name and arity. */
    val implemented: Set<Pair<String, Int>>,
) {

    /**
     * Whether the class already declares [name] as anything at all.
     *
     * Deliberately indifferent to *what* kind of member it is. A class cannot declare a field and a
     * property with the same name, nor a property and a method, so for deciding whether a new name is
     * free the distinction does not exist.
     */
    fun declares(name: String): Boolean {
        val key = name.toPascalKey()
        return key in routines || key in properties || key in fields
    }

    fun implements(name: String, arity: Int): Boolean = (name.toPascalKey() to arity) in implemented
}

internal object PascalMemberExistence {

    fun of(classType: PascalClassType, owner: String): PascalExistingMembers = PascalExistingMembers(
        routines = PsiTreeUtil.findChildrenOfType(classType, PascalRoutineDecl::class.java)
            .mapNotNull { it.name?.toPascalKey() }
            .toSet(),
        properties = PsiTreeUtil.findChildrenOfType(classType, PascalPropertyDecl::class.java)
            .mapNotNull { it.name?.toPascalKey() }
            .toSet(),
        fields = PsiTreeUtil.findChildrenOfType(classType, PascalFieldDecl::class.java)
            .flatMap { declaredNamesOf(it) }
            .map { it.toPascalKey() }
            .toSet(),
        implemented = implementedMethods(classType, owner),
    )

    /**
     * Every name a field declaration introduces.
     *
     * `FA, FB: String;` is a single `fieldDecl` and `PascalFieldDecl.name` returns only `FA`, so asking
     * for the name would report `FB` as free and generate a second declaration of it.
     */
    fun declaredNamesOf(field: PascalFieldDecl): List<String> =
        field.identifierList.node.getChildren(null)
            .filter { it.elementType == PascalTypes.IDENTIFIER }
            .map { it.text }

    /**
     * Methods of [owner] that already have a body, by name and arity.
     *
     * Arity matters because overloads share a name: `SetImporto(Currency)` and `SetImporto(Currency,
     * Boolean)` are different methods, and treating them as one would suppress a body that is missing.
     * Filtered by owning type rather than by name alone, so another class's `GetImporto` in the same
     * unit does not count as this one's.
     */
    private fun implementedMethods(classType: PascalClassType, owner: String): Set<Pair<String, Int>> {
        val file = classType.containingFile ?: return emptySet()
        return PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java)
            .filter { PascalRoutinePairs.ownerOf(it)?.toPascalKey() == owner.toPascalKey() }
            .filter { it.block != null }
            .mapNotNull { routine -> routine.name?.toPascalKey()?.let { it to PascalRoutinePairs.arityOf(routine) } }
            .toSet()
    }
}
