package com.activemind.intellij.pascal.toolchain

import java.nio.file.Files
import java.nio.file.Path

/**
 * Where the Free Pascal library sources are, and which parts of them apply to a target.
 *
 * Indexing the RTL is what makes `SysUtils` mean anything to the IDE: without it a `uses SysUtils` names
 * a unit that does not exist as far as the indices are concerned, so nothing it declares can be
 * completed, navigated to or documented. The sources are the authority §12.7 asks for — the real
 * signatures of the *configured* compiler, not a list maintained by hand.
 *
 * Everything here is a pure function of paths and a target. Nothing runs the compiler: this is consulted
 * while the IDE decides what to index, and a process launch there would be both slow and forbidden.
 */
object PascalLibrarySources {

    /**
     * Directories to index for [targetOs] / [targetCpu].
     *
     * The filtering is the whole point. `fpcsrc/rtl` carries a full implementation of the RTL for every
     * platform FPC supports — twenty directories contain a `sysutils.pp` — so indexing the tree whole
     * would put twenty `SysUtils` in the index and let an Atari one answer a question about Linux.
     * Restricted to the target, each unit name appears once.
     *
     * `rtl/inc` and `rtl/objpas` are platform independent and always included; they are also where the
     * include fragments that carry most of the RTL's public interface live.
     */
    fun rootsFor(sourceDirectory: Path, targetOs: String, targetCpu: String): List<Path> {
        val rtl = sourceDirectory.resolve("rtl")
        val os = targetOs.trim().lowercase().ifEmpty { hostOs() }
        val cpu = targetCpu.trim().lowercase().ifEmpty { hostCpu() }

        val rtlRoots = listOfNotNull("inc", "objpas", os, familyOf(os), cpu)
            .distinct()
            .map(rtl::resolve)

        return (rtlRoots + packageRoots(sourceDirectory)).filter { Files.isDirectory(it) }
    }

    /**
     * The `fcl-*` packages, and only those.
     *
     * They are the ones a program written in Pascal actually uses — `Classes`, `contnrs`, `fpjson`,
     * `fcl-xml`. The other hundred and thirty packages are bindings to C libraries: `x11`, `gtk2`,
     * `sdl`, `opengl`. Indexing those costs every user the time to index them so that a few can complete
     * a name they could equally reach by adding the directory to the project.
     */
    private fun packageRoots(sourceDirectory: Path): List<Path> {
        val packages = sourceDirectory.resolve("packages")
        if (!Files.isDirectory(packages)) return emptyList()
        return Files.list(packages).use { entries ->
            entries
                .filter { it.fileName.toString().startsWith("fcl-") }
                .map { it.resolve("src") }
                .toList()
        }
    }

    /**
     * The shared directory a family of targets uses on top of its own.
     *
     * FPC's own source layout works this way: `rtl/unix` holds what every Unix shares and `rtl/linux`
     * only what is specific to Linux, so taking the target's directory alone would miss the file that
     * actually declares most of the platform. The list is explicit rather than a guess at what "looks
     * like Unix": a target absent from it simply gets no family directory, which costs some completions,
     * whereas a wrong guess would index a platform that does not apply.
     */
    private fun familyOf(os: String): String? = when (os) {
        "linux", "freebsd", "netbsd", "openbsd", "dragonfly", "darwin", "ios", "solaris",
        "aix", "haiku", "android", "qnx", "beos",
        -> "unix"

        "win32", "win64", "wince" -> "win"
        else -> null
    }

    /**
     * Locations where the sources are conventionally installed.
     *
     * Ordered, and short on purpose. §15.3 forbids invasive scans, and a recursive search of a home
     * directory for something that looks like the RTL is exactly the kind of thing that makes an IDE
     * feel broken. A user whose sources are somewhere else sets the path.
     *
     * [compiler] contributes the two locations that are relative to it, which is what makes a
     * self-contained or non-system installation work at all.
     */
    fun detect(compiler: Path?): Path? = candidates(compiler).firstOrNull(::looksLikeSources)

    private fun candidates(compiler: Path?): Sequence<Path> = sequence {
        val compilerDirectory = compiler?.parent
        if (compilerDirectory != null) {
            // A relocatable install keeps the sources beside the binaries, one or two levels up.
            yield(compilerDirectory.resolve("../source").normalize())
            yield(compilerDirectory.resolve("../../source").normalize())
            yield(compilerDirectory.resolve("../../fpcsrc").normalize())
        }
        yieldAll(
            listOf(
                "/usr/share/fpcsrc",
                "/usr/lib64/fpc/source",
                "/usr/lib/fpc/source",
                "/usr/local/share/fpcsrc",
                "/Applications/Lazarus/fpcsrc",
                "C:\\lazarus\\fpcsrc",
            ).mapNotNull { runCatching { Path.of(it) }.getOrNull() }
        )
    }

    /**
     * Whether [directory] is a source tree, allowing for one version directory in between.
     *
     * Distributions differ: Fedora puts the tree straight into `/usr/share/fpcsrc`, while a Lazarus
     * install nests it under the compiler version. Recognising both is the difference between detection
     * working out of the box and every user having to find the path themselves.
     */
    private fun looksLikeSources(directory: Path): Boolean = resolveTree(directory) != null

    /** [directory] itself, or the single version directory inside it, whichever holds `rtl/inc`. */
    fun resolveTree(directory: Path): Path? {
        if (!Files.isDirectory(directory)) return null
        if (Files.isDirectory(directory.resolve("rtl/inc"))) return directory

        return Files.list(directory).use { entries ->
            entries
                .filter { Files.isDirectory(it.resolve("rtl/inc")) }
                .findFirst()
                .orElse(null)
        }
    }

    /** The target FPC would build for on this machine, in `fpc -iTO` spelling; the fallback for an empty `targetOs`. */
    fun hostOs(): String {
        val name = System.getProperty("os.name").orEmpty().lowercase()
        return when {
            name.startsWith("windows") -> "win64"
            name.startsWith("mac") || name.contains("darwin") -> "darwin"
            name.contains("freebsd") -> "freebsd"
            else -> "linux"
        }
    }

    /** The host CPU in `fpc -iTP` spelling; the fallback for an empty `targetCpu`. */
    fun hostCpu(): String = when (val arch = System.getProperty("os.arch").orEmpty().lowercase()) {
        "amd64", "x86_64" -> "x86_64"
        "aarch64", "arm64" -> "aarch64"
        "x86", "i386", "i486", "i586", "i686" -> "i386"
        else -> arch
    }
}
