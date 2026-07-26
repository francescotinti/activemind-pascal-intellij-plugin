package com.activemind.intellij.pascal.index

import com.activemind.intellij.pascal.psi.PascalUnitHeader
import com.intellij.psi.stubs.StringStubIndexExtension
import com.intellij.psi.stubs.StubIndexKey

/**
 * Unit name -> the file that declares it.
 *
 * Keyed on the name written in `unit X;`, normalised with `toPascalKey()`. That is deliberately not
 * the file name: it is the declaration that is authoritative, and a dotted unit such as
 * `unit Models.Person;` cannot be recovered from a file name by guessing where the namespace ends.
 */
class PascalUnitIndex : StringStubIndexExtension<PascalUnitHeader>() {

    override fun getKey(): StubIndexKey<String, PascalUnitHeader> = KEY

    /** Bump when the set of indexed keys changes, so existing indexes are rebuilt. */
    override fun getVersion(): Int = 1

    companion object {
        val KEY: StubIndexKey<String, PascalUnitHeader> =
            StubIndexKey.createIndexKey("pascal.unit.name")
    }
}
