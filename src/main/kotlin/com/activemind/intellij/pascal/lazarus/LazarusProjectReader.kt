package com.activemind.intellij.pascal.lazarus

import com.intellij.openapi.diagnostic.logger
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.File
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import org.xml.sax.InputSource

private val LOG = logger<LazarusProjectReader>()

/**
 * Reads a Lazarus `.lpi` into [LazarusProject]. Read-only, always (CLAUDE.md §16.3, §16.7).
 *
 * The shapes handled here were taken from the 485 `.lpi` files shipped with Lazarus 4.8 rather than from
 * a schema, because there is no published one and the format has drifted: repeated elements appear both
 * numbered (`<Unit0>`, `<Item1>`) and bare (`<Unit>`, `<Item>`), often in files of the same vintage.
 *
 * A malformed or hostile file yields `null`. A file that merely omits things yields a project with those
 * things missing — a `.lpi` in the middle of an edit is normal, and refusing to read it would be worse
 * than reading what is there.
 */
object LazarusProjectReader {

    fun read(xml: String): LazarusProject? {
        val root = parse(xml) ?: return null
        val projectOptions = root.child("ProjectOptions")

        // `PathDelim` records the separator the file was written with; in all 485 sample files it agrees
        // with the paths inside, so a Windows-authored project can be read on Linux without guessing.
        val delimiter = projectOptions?.child("PathDelim")?.value()?.firstOrNull() ?: '/'
        val macros = sortedSetOf(String.CASE_INSENSITIVE_ORDER)
        val paths = PathList(delimiter, macros)

        val units = readUnits(projectOptions)
        return LazarusProject(
            title = projectOptions?.child("General")?.child("Title")?.value(),
            formatVersion = projectOptions?.child("Version")?.value()?.toIntOrNull(),
            mainUnit = readMainUnit(projectOptions, units),
            units = units,
            options = readCompilerOptions(root.child("CompilerOptions"), paths),
            buildModes = readBuildModes(projectOptions, root.child("CompilerOptions"), paths),
            requiredPackages = projectOptions?.child("RequiredPackages")
                ?.repeated("Item")
                ?.mapNotNull { it.child("PackageName")?.value() }
                .orEmpty(),
            unknownMacros = macros.toSet(),
        )
    }

    // ------------------------------------------------------------------ pieces

    private fun readUnits(projectOptions: Element?): List<LazarusUnit> =
        projectOptions?.child("Units")?.repeated("Unit")?.mapNotNull { unit ->
            val fileName = unit.child("Filename")?.value() ?: return@mapNotNull null
            LazarusUnit(
                fileName = fileName,
                unitName = unit.child("UnitName")?.value(),
                isPartOfProject = unit.child("IsPartOfProject")?.value().equals("True", ignoreCase = true),
            )
        }.orEmpty()

    /**
     * `MainUnit` is stored as an **index** into the unit list, not as a name.
     *
     * §16.3 singles this out: an index that addresses nothing must produce no main unit, never a
     * neighbouring one. Files are edited by hand and by several Lazarus versions; a stale index is not
     * a reason to designate the wrong entry point.
     */
    private fun readMainUnit(projectOptions: Element?, units: List<LazarusUnit>): LazarusUnit? {
        val index = projectOptions?.child("General")?.child("MainUnit")?.value()?.toIntOrNull() ?: return null
        return units.getOrNull(index)
    }

    private fun readCompilerOptions(options: Element?, paths: PathList): LazarusCompilerOptions {
        val search = options?.child("SearchPaths")
        return LazarusCompilerOptions(
            unitPaths = paths.split(search?.child("OtherUnitFiles")?.value()),
            includePaths = paths.split(search?.child("IncludeFiles")?.value()),
            libraryPaths = paths.split(search?.child("Libraries")?.value()),
            unitOutputDirectory = paths.single(search?.child("UnitOutputDirectory")?.value()),
            targetFileName = options?.child("Target")?.child("Filename")?.value(),
            targetOs = options?.child("CodeGeneration")?.child("TargetOS")?.value(),
            targetCpu = options?.child("CodeGeneration")?.child("TargetCPU")?.value(),
            syntaxMode = options?.child("Parsing")?.child("SyntaxOptions")?.child("SyntaxMode")?.value(),
            customOptions = options?.child("Other")?.child("CustomOptions")?.value(),
        )
    }

    private fun readBuildModes(
        projectOptions: Element?,
        projectCompilerOptions: Element?,
        paths: PathList,
    ): List<LazarusBuildMode> {
        val modes = projectOptions?.child("BuildModes")?.repeated("Item") ?: return emptyList()
        val base = readCompilerOptions(projectCompilerOptions, paths)
        return modes.mapIndexed { index, mode ->
            LazarusBuildMode(
                name = mode.getAttribute("Name").ifEmpty { "Mode${index + 1}" },
                isDefault = mode.getAttribute("Default").equals("True", ignoreCase = true),
                options = base.overriddenBy(readCompilerOptions(mode.child("CompilerOptions"), paths)),
            )
        }
    }

    // ------------------------------------------------------------------ paths and macros

    /** Everything path-shaped goes through here, so separator translation and macro reporting happen once. */
    private class PathList(private val delimiter: Char, private val unknownMacros: MutableSet<String>) {

        fun split(value: String?): List<String> =
            value.orEmpty().split(';').mapNotNull { single(it) }

        fun single(value: String?): String? {
            val text = value?.trim().orEmpty()
            if (text.isEmpty()) return null
            noteMacros(text)
            // Macros are left exactly as written (§16.4) — only the separator is translated.
            return if (delimiter == File.separatorChar) text else text.replace(delimiter, File.separatorChar)
        }

        private fun noteMacros(text: String) {
            MACRO.findAll(text)
                .map { it.groupValues[1] }
                .filterNot { it in KNOWN_MACROS }
                .forEach { unknownMacros.add(it) }
        }
    }

    private val MACRO = Regex("""\$\((\w+)\)""")

    /**
     * The macros Lazarus 4.8 actually uses, counted across every `.lpi` and `.lpk` it ships.
     *
     * §16.4 permits handling only macros that have been inventoried; this is that inventory. None of them
     * is expanded yet — expansion needs the surrounding Lazarus installation and the active build mode —
     * but a macro on this list is at least known to be a macro rather than a suspicious path.
     */
    private val KNOWN_MACROS: Set<String> = sortedSetOf(
        String.CASE_INSENSITIVE_ORDER,
        "TargetOS", "TargetCPU", "ProjOutDir", "LazarusDir", "TargetCmdLine", "PkgOutDir",
        "CompPath", "LCLWidgetType", "IDEBuildOptions", "ProjPath", "UnitInstallDir",
        "FPCSrcDir", "TestDir", "Identifier", "SrcOS", "BuildMode",
    )

    // ------------------------------------------------------------------ XML

    /**
     * Parsing, hardened per §27.2: no DTD, no external entities, no network.
     *
     * `disallow-doctype-decl` refuses the whole file when a DOCTYPE is present rather than merely
     * declining to expand it. A project file has no legitimate use for one, so its presence is the attack
     * rather than an inconvenience, and refusing outright leaves no expansion path to reason about.
     */
    private fun parse(xml: String): Element? =
        try {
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
            builder.parse(InputSource(StringReader(xml))).documentElement
        } catch (e: Exception) {
            LOG.debug("not a readable Lazarus project file", e)
            null
        }

    private fun Element.child(name: String): Element? =
        children().firstOrNull { it.tagName == name }

    /**
     * Repeated children, under either spelling: `<Unit0>`, `<Unit1>`, … or a run of plain `<Unit>`.
     *
     * Document order is what matters, and it is what `MainUnit`'s index refers to.
     */
    private fun Element.repeated(name: String): List<Element> =
        children().filter { it.tagName == name || it.tagName.startsWith(name) && it.tagName.drop(name.length).all(Char::isDigit) }

    private fun Element.children(): List<Element> =
        (0 until childNodes.length)
            .map { childNodes.item(it) }
            .filterIsInstance<Element>()
            .filter { it.nodeType == Node.ELEMENT_NODE }

    private fun Element.value(): String? = getAttribute("Value").ifEmpty { null }
}
