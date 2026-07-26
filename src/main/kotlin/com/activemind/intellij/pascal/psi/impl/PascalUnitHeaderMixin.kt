package com.activemind.intellij.pascal.psi.impl

import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.lang.ASTNode

/**
 * `unit X;` — the one declaration whose name is a whole dotted string.
 *
 * Everywhere else the last segment of a qualified name is the declared name and the earlier segments
 * name an owner (`TPerson.Describe` declares `Describe`). A unit called `Models.Person` is called
 * exactly that, and that is the name a `uses` clause has to write, so the inherited behaviour is
 * overridden here rather than special-cased in the shared base.
 */
abstract class PascalUnitHeaderMixin(node: ASTNode) : PascalNamedElementImpl(node) {

    override fun getName(): String? =
        node.findChildByType(PascalTypes.QUALIFIED_NAME)?.text?.trim() ?: super.getName()
}
