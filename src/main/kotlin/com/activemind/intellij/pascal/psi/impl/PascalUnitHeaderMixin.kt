package com.activemind.intellij.pascal.psi.impl

import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.stubs.PascalUnitHeaderStub
import com.intellij.lang.ASTNode
import com.intellij.psi.tree.IElementType

/**
 * `unit X;` — stub-backed, and the one declaration whose name is a whole dotted string.
 *
 * Everywhere else the last segment of a qualified name is the declared name and the earlier segments
 * name an owner (`TPerson.Describe` declares `Describe`). A unit called `Models.Person` is called
 * exactly that, and that is the name a `uses` clause must write.
 *
 * The stub and the AST must agree on that name: [getName] reads the stub when one is loaded, so a
 * disagreement would make the answer depend on whether the file happened to be parsed.
 */
abstract class PascalUnitHeaderMixin :
    PascalStubbedNamedElementImpl<PascalUnitHeaderStub> {

    constructor(node: ASTNode) : super(node)

    constructor(stub: PascalUnitHeaderStub, nodeType: IElementType) : super(stub, nodeType)

    override fun getName(): String? =
        greenStub?.names?.firstOrNull() ?: nameFromAst() ?: super.getName()

    private fun nameFromAst(): String? =
        node.findChildByType(PascalTypes.QUALIFIED_NAME)?.text?.trim()
}
