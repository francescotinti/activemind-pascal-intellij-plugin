package com.activemind.intellij.pascal.util

import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/**
 * The one XML parse for project files the plugin did not write (`.lpi`, PasBuild's `project.xml`),
 * hardened per CLAUDE.md §27.2: no DTD, no external entities, no network, a bounded input.
 *
 * `disallow-doctype-decl` refuses the whole file when a DOCTYPE is present rather than merely declining
 * to expand it. A project file has no legitimate use for one, so its presence is the attack rather than
 * an inconvenience, and refusing outright leaves no expansion path to reason about.
 *
 * A malformed, hostile or oversized file yields `null`; the caller decides what that means and logs it.
 */
object PascalSafeXml {

    /**
     * The largest text read as a project file. The biggest `.lpi` shipped with Lazarus 4.8 is under
     * 200 KiB; a file a hundred times that is not a project description.
     */
    const val MAX_LENGTH: Int = 16 * 1024 * 1024

    fun parse(xml: String, maxLength: Int = MAX_LENGTH): Element? {
        if (xml.length > maxLength) return null
        return try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                setFeature("http://xml.org/sax/features/external-general-entities", false)
                setFeature("http://xml.org/sax/features/external-parameter-entities", false)
                setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
                setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "")
                setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
                isXIncludeAware = false
                isExpandEntityReferences = false
                isNamespaceAware = false
            }
            val builder = factory.newDocumentBuilder()
            builder.setEntityResolver { _, _ -> InputSource(StringReader("")) }
            // The JDK's default handler prints every fatal error to stderr; a half-typed file is not news.
            builder.setErrorHandler(null)
            builder.parse(InputSource(StringReader(xml))).documentElement
        } catch (_: Exception) {
            null
        }
    }

    /** Element children in document order; text, comments and processing instructions are not children. */
    fun childrenOf(element: Element): List<Element> =
        (0 until element.childNodes.length)
            .map { element.childNodes.item(it) }
            .filterIsInstance<Element>()

    fun childOf(element: Element, name: String): Element? =
        childrenOf(element).firstOrNull { it.tagName == name }

    fun childrenOf(element: Element, name: String): List<Element> =
        childrenOf(element).filter { it.tagName == name }

    /** The element's own text, trimmed; `null` when there is none, so a caller can default it. */
    fun textOf(element: Element?): String? =
        element?.textContent?.trim()?.ifEmpty { null }
}
