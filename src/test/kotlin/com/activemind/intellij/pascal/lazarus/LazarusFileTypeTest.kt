package com.activemind.intellij.pascal.lazarus

import com.intellij.openapi.fileTypes.FileTypeManager
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Lazarus configuration files open as XML (CLAUDE.md §16.2).
 *
 * They are XML and the IDE already knows how to show XML; what matters is that they are not treated as
 * unknown or binary, since §16.7 requires them to survive untouched.
 */
class LazarusFileTypeTest : BasePlatformTestCase() {

    private fun typeOf(name: String) = FileTypeManager.getInstance().getFileTypeByFileName(name).name

    fun testLazarusConfigurationFilesAreRecognisedAsXml() {
        assertEquals("XML", typeOf("project1.lpi"))
        assertEquals("XML", typeOf("mypackage.lpk"))
    }

    fun testPascalSourcesAreUnaffected() {
        assertEquals("Object Pascal", typeOf("project1.lpr"))
        assertEquals("Object Pascal", typeOf("unit1.pas"))
    }
}
