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

/**
 * A class/record member's stub: field, property, method or enum member.
 *
 * Members reuse [PascalDeclarationStub] rather than getting a shape of their own. `interfaceVisible`
 * means the same thing — whether the DECLARING type sits in a unit's interface section — which is
 * exactly what an importer needs to know before offering the member.
 *
 * Pascal member visibility (`private`/`protected`/…) is deliberately NOT stored. It is decided by the
 * last marker preceding the member in the body, so recording it would mean either duplicating that scan
 * into the stub or storing a value that a later edit invalidates. Member visibility is only consulted
 * once a type is already being inspected, at which point the body is loaded anyway.
 */
class PascalFieldDeclStubImpl(
    parent: StubElement<*>?,
    names: List<String>,
    interfaceVisible: Boolean,
) : PascalDeclarationStubBase<com.activemind.intellij.pascal.psi.PascalFieldDecl>(
    parent, PascalTypes.FIELD_DECL, names, interfaceVisible,
)

class PascalPropertyDeclStubImpl(
    parent: StubElement<*>?,
    names: List<String>,
    interfaceVisible: Boolean,
) : PascalDeclarationStubBase<com.activemind.intellij.pascal.psi.PascalPropertyDecl>(
    parent, PascalTypes.PROPERTY_DECL, names, interfaceVisible,
)

class PascalEnumMemberStubImpl(
    parent: StubElement<*>?,
    names: List<String>,
    interfaceVisible: Boolean,
) : PascalDeclarationStubBase<com.activemind.intellij.pascal.psi.PascalEnumMember>(
    parent, PascalTypes.ENUM_MEMBER, names, interfaceVisible,
)
