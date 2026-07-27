package com.activemind.intellij.pascal.psi.impl

import com.activemind.intellij.pascal.stubs.PascalConstDeclStubImpl
import com.activemind.intellij.pascal.stubs.PascalRoutineDeclStubImpl
import com.activemind.intellij.pascal.stubs.PascalTypeDeclStubImpl
import com.activemind.intellij.pascal.stubs.PascalVarDeclStubImpl
import com.intellij.lang.ASTNode
import com.intellij.psi.tree.IElementType

/**
 * Stub-backed bases for the top-level declarations.
 *
 * Grammar-Kit needs a concrete, non-generic class per rule, so each of these does nothing but fix the
 * stub type; all behaviour is in [PascalStubbedNamedElementImpl].
 */
abstract class PascalTypeDeclMixin : PascalStubbedNamedElementImpl<PascalTypeDeclStubImpl> {
    constructor(node: ASTNode) : super(node)
    constructor(stub: PascalTypeDeclStubImpl, nodeType: IElementType) : super(stub, nodeType)
}

abstract class PascalRoutineDeclMixin : PascalStubbedNamedElementImpl<PascalRoutineDeclStubImpl> {
    constructor(node: ASTNode) : super(node)
    constructor(stub: PascalRoutineDeclStubImpl, nodeType: IElementType) : super(stub, nodeType)

    /**
     * The type in `procedure TPerson.Describe;`.
     *
     * A declaration usually refers to nothing, but a method implementation names the type it belongs
     * to, and that name is a genuine mention of it: without this, Ctrl+Click on it went nowhere and
     * renaming the class left every implementation pointing at a type that no longer existed.
     */
    override fun getReference(): com.intellij.psi.PsiReference? =
        com.activemind.intellij.pascal.resolve.PascalTypeNameReferences.ownerSegmentOf(this)
}

abstract class PascalConstDeclMixin : PascalStubbedNamedElementImpl<PascalConstDeclStubImpl> {
    constructor(node: ASTNode) : super(node)
    constructor(stub: PascalConstDeclStubImpl, nodeType: IElementType) : super(stub, nodeType)
}

abstract class PascalVarDeclMixin : PascalStubbedNamedElementImpl<PascalVarDeclStubImpl> {
    constructor(node: ASTNode) : super(node)
    constructor(stub: PascalVarDeclStubImpl, nodeType: IElementType) : super(stub, nodeType)
}

abstract class PascalFieldDeclMixin :
    PascalStubbedNamedElementImpl<com.activemind.intellij.pascal.stubs.PascalFieldDeclStubImpl> {
    constructor(node: ASTNode) : super(node)
    constructor(
        stub: com.activemind.intellij.pascal.stubs.PascalFieldDeclStubImpl,
        nodeType: IElementType,
    ) : super(stub, nodeType)
}

abstract class PascalPropertyDeclMixin :
    PascalStubbedNamedElementImpl<com.activemind.intellij.pascal.stubs.PascalPropertyDeclStubImpl> {
    constructor(node: ASTNode) : super(node)
    constructor(
        stub: com.activemind.intellij.pascal.stubs.PascalPropertyDeclStubImpl,
        nodeType: IElementType,
    ) : super(stub, nodeType)
}

abstract class PascalEnumMemberMixin :
    PascalStubbedNamedElementImpl<com.activemind.intellij.pascal.stubs.PascalEnumMemberStubImpl> {
    constructor(node: ASTNode) : super(node)
    constructor(
        stub: com.activemind.intellij.pascal.stubs.PascalEnumMemberStubImpl,
        nodeType: IElementType,
    ) : super(stub, nodeType)
}
