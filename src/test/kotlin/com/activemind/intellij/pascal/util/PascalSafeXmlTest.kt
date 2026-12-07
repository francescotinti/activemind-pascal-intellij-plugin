package com.activemind.intellij.pascal.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** §27.2 for every project file the plugin reads: the hardening lives in one place and is tested there. */
class PascalSafeXmlTest {

    @Test
    fun `a plain document gives its root`() {
        val root = PascalSafeXml.parse("<project><name> demo </name></project>")
        assertNotNull(root)
        assertEquals("project", root!!.tagName)
        assertEquals("demo", PascalSafeXml.textOf(PascalSafeXml.childOf(root, "name")))
    }

    @Test
    fun `a doctype is refused`() {
        assertNull(PascalSafeXml.parse("""<!DOCTYPE project SYSTEM "http://example.invalid/p.dtd"><project/>"""))
    }

    @Test
    fun `an external entity is refused rather than expanded`() {
        val xml = """
            <?xml version="1.0"?>
            <!DOCTYPE project [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
            <project><name>&xxe;</name></project>
        """.trimIndent()
        assertNull(PascalSafeXml.parse(xml))
    }

    @Test
    fun `an entity bomb is refused`() {
        val xml = """
            <!DOCTYPE project [ <!ENTITY a "aaaaaaaaaa"> <!ENTITY b "&a;&a;&a;&a;&a;&a;&a;&a;"> ]>
            <project><name>&b;&b;&b;&b;</name></project>
        """.trimIndent()
        assertNull(PascalSafeXml.parse(xml))
    }

    @Test
    fun `a text over the limit is not parsed at all`() {
        val xml = "<project><name>demo</name></project>"
        assertNotNull(PascalSafeXml.parse(xml, maxLength = xml.length))
        assertNull("one character over the limit", PascalSafeXml.parse(xml, maxLength = xml.length - 1))
    }

    @Test
    fun `malformed input gives nothing instead of throwing`() {
        assertNull(PascalSafeXml.parse("<project><name>"))
        assertNull(PascalSafeXml.parse(""))
        assertNull(PascalSafeXml.parse("not xml at all"))
    }

    @Test
    fun `children are elements only, in document order`() {
        val root = PascalSafeXml.parse("<modules> <module>a</module><!-- x --><module>b</module><other/></modules>")!!
        assertEquals(listOf("a", "b"), PascalSafeXml.childrenOf(root, "module").map { PascalSafeXml.textOf(it) })
        assertEquals(3, PascalSafeXml.childrenOf(root).size)
        assertNull(PascalSafeXml.textOf(PascalSafeXml.childOf(root, "other")))
    }
}
