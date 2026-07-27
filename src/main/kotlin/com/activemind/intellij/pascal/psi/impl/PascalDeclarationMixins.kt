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
}

abstract class PascalConstDeclMixin : PascalStubbedNamedElementImpl<PascalConstDeclStubImpl> {
    constructor(node: ASTNode) : super(node)
    constructor(stub: PascalConstDeclStubImpl, nodeType: IElementType) : super(stub, nodeType)
}

abstract class PascalVarDeclMixin : PascalStubbedNamedElementImpl<PascalVarDeclStubImpl> {
    constructor(node: ASTNode) : super(node)
    constructor(stub: PascalVarDeclStubImpl, nodeType: IElementType) : super(stub, nodeType)
}
