package com.activemind.intellij.pascal.toolchain

import java.nio.file.Files
import java.nio.file.Path

/**
 * Where Blaise's standard library and RTL sources are (ADR-0004). Platform-free; no process is run.
 *
 * Blaise is distributed with its sources and compiles them itself, so the directories the IDE should
 * index are exactly the ones the compiler searches — and the compiler says where it learns them:
 * `blaise.cfg` next to the binary, `unit-path=<dir>` (repeatable) and `rtl-src=<dir>` one per line, a
 * relative path resolved against the file's directory, `rtl-src` beside the binary when not said
 * (`blaise --help`, 0.16.2). `--print-unit-paths` answers with the same list, standard library first and
 * RTL last, around the directory of the source being compiled; that order is kept.
 *
 * Not read: `~/.blaise.cfg`, which the compiler consults second — a file outside both the project and
 * the toolchain is not this plugin's to go looking for — and `$BLAISE_RTL_SRC`.
 *
 * A file beside an executable the user pointed at, but still somebody else's text: bounded, and a
 * directory counts only if it exists.
 */
object BlaiseLibrarySources {

    const val MAX_CONFIG_BYTES = 64 * 1024
    const val MAX_ROOTS = 64
    private const val CONFIG_NAME = "blaise.cfg"
    private const val DEFAULT_RTL = "rtl-src"

    fun rootsFor(executable: Path): List<Path> {
        val home = executable.toAbsolutePath().normalize().parent ?: return emptyList()
        val lines = configLines(home.resolve(CONFIG_NAME))
        fun valuesOf(key: String): List<Path> = lines
            .filter { it.first == key }
            .mapNotNull { (_, value) -> runCatching { home.resolve(value).normalize() }.getOrNull() }

        val rtl = valuesOf("rtl-src").lastOrNull() ?: home.resolve(DEFAULT_RTL)
        // `listOf`: a Path is an Iterable of its own segments, and `+ rtl` would add those.
        return (valuesOf("unit-path") + listOf(rtl)).distinct().filter { Files.isDirectory(it) }.take(MAX_ROOTS)
    }

    /** `key=value` pairs; a comment, a blank line or a line with no `=` is nothing. */
    private fun configLines(config: Path): List<Pair<String, String>> {
        val text = runCatching {
            if (!Files.isRegularFile(config) || Files.size(config) > MAX_CONFIG_BYTES) return emptyList()
            Files.readString(config)
        }.getOrNull() ?: return emptyList()
        return text.lineSequence()
            .map(String::trim)
            .filter { it.isNotEmpty() && !it.startsWith("#") && '=' in it }
            .map { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
            .filter { it.second.isNotEmpty() }
            .toList()
    }
}
