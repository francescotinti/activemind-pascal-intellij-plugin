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
