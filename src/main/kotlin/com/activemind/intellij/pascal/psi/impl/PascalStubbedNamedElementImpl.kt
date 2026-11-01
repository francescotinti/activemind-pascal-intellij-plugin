package com.activemind.intellij.pascal.psi.impl

import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.stubs.PascalNamedStub
import com.intellij.extapi.psi.StubBasedPsiElementBase
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElement
import com.intellij.psi.StubBasedPsiElement
import com.intellij.psi.tree.IElementType

/**
 * Base for a named declaration whose name is also stored in a stub.
 *
 * The point of the stub is that [getName] answers without touching the AST: during a cross-unit
 * lookup the file's text is never parsed, which is what makes navigation scale to thousands of units
 * (CLAUDE.md §11, §18.2). The AST path remains for a file that is already open, and for rename,
 * which must edit real text.
 *
 * Both constructors are required: Grammar-Kit generates one call for each — from the AST while
 * parsing, and from a stub while loading an index.
 */
abstract class PascalStubbedNamedElementImpl<T : PascalNamedStub<*>> :
    StubBasedPsiElementBase<T>, PascalNamedElement, StubBasedPsiElement<T> {

    constructor(node: ASTNode) : super(node)

    constructor(stub: T, nodeType: IElementType) : super(stub, nodeType)

    /**
     * Required by the current stub API, and not optional.
     *
     * The inherited `getElementType()` casts to `IStubElementType`, the obsolete type this plugin
     * does not use, and fails with *"Not a stub type: UNIT_HEADER"* the first time the highlighting
     * pass asks. `getElementTypeImpl()` returns the plain `IElementType` the element was actually
     * built with.
     */
    override fun getIElementType(): IElementType = elementTypeImpl

    override fun getNameIdentifier(): PsiElement? = PascalNamedElementSupport.nameIdentifierOf(node)

    /**
     * The stub first — that is the whole point.
     *
     * Reading the name off the stub is what lets a cross-unit lookup answer without parsing the used
     * unit. Falling back to the AST here would quietly undo the entire exercise, and nothing would
     * fail: results would still be correct, just paid for with a parse per lookup.
     */
    override fun getName(): String? = greenStub?.names?.firstOrNull() ?: nameIdentifier?.text

    override fun setName(name: String): PsiElement =
        PascalNamedElementSupport.rename(this, nameIdentifier, name)

    override fun getTextOffset(): Int = nameIdentifier?.textOffset ?: super.getTextOffset()

    /**
     * Deleting a declaration deletes what the text needs gone with it — its wrapper, and its section
     * when it was the last thing in it. The platform's Safe Delete calls exactly this, one element at a
     * time, and knows nothing about `const` keywords left standing alone.
     */
    override fun delete() {
        val unit = PascalDeletion.unitOf(this)
        if (unit === this) super.delete() else unit.delete()
    }
}
