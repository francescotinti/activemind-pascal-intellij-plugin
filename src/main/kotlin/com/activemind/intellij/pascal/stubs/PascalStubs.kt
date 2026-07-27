package com.activemind.intellij.pascal.stubs

import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.PascalUnitHeader
import com.intellij.psi.PsiElement
import com.intellij.psi.stubs.StubBase
import com.intellij.psi.stubs.StubElement

/**
 * A stub for a declaration that introduces names.
 *
 * [names] is a list from the very beginning even where a single name is all that can occur today: a
 * `varDecl` or `fieldDecl` declares several (`A, B: Integer`), and widening the shape later would
 * force a stub-version bump — an index rebuild for every user — over a one-line change.
 */
interface PascalNamedStub<T : PsiElement> : StubElement<T> {
    val names: List<String>
}

interface PascalUnitHeaderStub : PascalNamedStub<PascalUnitHeader>

class PascalUnitHeaderStubImpl(
    parent: StubElement<*>?,
    override val names: List<String>,
) : StubBase<PascalUnitHeader>(parent, PascalTypes.UNIT_HEADER), PascalUnitHeaderStub

/**
 * A top-level declaration's stub.
 *
 * [interfaceVisible] carries CLAUDE.md §12.2 into the index: only declarations inside a unit's
 * `interface` section are public. Storing it here rather than deriving it at query time is the whole
 * point — deriving it would need the section structure, i.e. a parse, which is what stubs exist to
 * avoid.
 *
 * Implementation-section declarations ARE still indexed. They are real declarations that Go to Symbol
 * should reach; it is importers that must filter, and this flag is what lets them.
 */
interface PascalDeclarationStub<T : PsiElement> : PascalNamedStub<T> {
    val interfaceVisible: Boolean
}

/**
 * Shared base for declaration stubs: they differ only in their PSI type and element type.
 *
 * `StubBase` needs the element type at construction, so each concrete stub supplies its own; nothing
 * else varies.
 */
abstract class PascalDeclarationStubBase<T : PsiElement>(
    parent: StubElement<*>?,
    elementType: com.intellij.psi.tree.IElementType,
    override val names: List<String>,
    override val interfaceVisible: Boolean,
) : StubBase<T>(parent, elementType), PascalDeclarationStub<T>

class PascalTypeDeclStubImpl(
    parent: StubElement<*>?,
    names: List<String>,
    interfaceVisible: Boolean,
) : PascalDeclarationStubBase<com.activemind.intellij.pascal.psi.PascalTypeDecl>(
    parent, PascalTypes.TYPE_DECL, names, interfaceVisible,
)

class PascalRoutineDeclStubImpl(
    parent: StubElement<*>?,
    names: List<String>,
    interfaceVisible: Boolean,
) : PascalDeclarationStubBase<com.activemind.intellij.pascal.psi.PascalRoutineDecl>(
    parent, PascalTypes.ROUTINE_DECL, names, interfaceVisible,
)

class PascalConstDeclStubImpl(
    parent: StubElement<*>?,
    names: List<String>,
    interfaceVisible: Boolean,
) : PascalDeclarationStubBase<com.activemind.intellij.pascal.psi.PascalConstDecl>(
    parent, PascalTypes.CONST_DECL, names, interfaceVisible,
)

class PascalVarDeclStubImpl(
    parent: StubElement<*>?,
    names: List<String>,
    interfaceVisible: Boolean,
) : PascalDeclarationStubBase<com.activemind.intellij.pascal.psi.PascalVarDecl>(
    parent, PascalTypes.VAR_DECL, names, interfaceVisible,
)
