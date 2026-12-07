package com.activemind.intellij.pascal.pasbuild

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.nio.file.Path

/** A dependency as PasBuild located it: a sibling module (`local`, with sources) or the repository (`external`). */
data class PasBuildResolvedDependency(
    val name: String,
    val version: String?,
    val type: String?,
    /** Present for a `local` dependency only; an `external` one is compiled units and nothing else. */
    val sourceDirectory: Path?,
)

/** One buildable module of `pasbuild resolve`, every path absolute. */
data class PasBuildResolvedModule(
    val name: String?,
    val directory: Path,
    val type: PasBuildProjectType,
    val defines: List<String>,
    val unitPaths: List<Path>,
    val dependencies: List<PasBuildResolvedDependency>,
    val sourceDirectory: Path?,
    val testSourceDirectory: Path?,
    val outputDirectory: Path?,
    val executable: Path?,
)

data class PasBuildResolved(val modules: List<PasBuildResolvedModule>)

/**
 * Reads the JSON of `pasbuild resolve` (ADR-0004). Platform-free.
 *
 * The shape was measured on PasBuild 1.11.1, not taken from its documentation: a single project is one
 * flat object whose identity is under `project`; an aggregator carries a `modules` array whose entries
 * hold the same fields inline. Paths are relative to each `projectDir` unless they leave it.
 *
 * The text is another program's output about a project the user opened: it is bounded, parsed by a JSON
 * parser, and a field of an unexpected shape is dropped rather than trusted.
 */
object PasBuildResolveReader {

    /** Blaise's own six-module reactor resolves to some 6 kB; this is a bound, not an expectation. */
    const val MAX_CHARACTERS = 4 * 1024 * 1024

    fun read(json: String): PasBuildResolved? {
        if (json.length > MAX_CHARACTERS) return null
        val root = runCatching { JsonParser.parseString(json) }.getOrNull()?.asObjectOrNull() ?: return null
        val project = root.obj("project") ?: return null

        val modules = root.array("modules")
        val resolved = if (modules != null) {
            modules.mapNotNull { it.asObjectOrNull() }.mapNotNull { module(it, it) }
        } else {
            listOfNotNull(module(project, root))
        }
        return resolved.takeIf { it.isNotEmpty() }?.let(::PasBuildResolved)
    }

    /** @param identity where name, type and directory are; @param body where everything else is. */
    private fun module(identity: JsonObject, body: JsonObject): PasBuildResolvedModule? {
        val directory = identity.string("projectDir")?.let(::pathOf)?.takeIf { it.isAbsolute }?.normalize() ?: return null
        fun resolve(text: String?): Path? = text?.let(::pathOf)?.let { directory.resolve(it).normalize() }

        val directories = body.obj("directories")
        val output = body.obj("output")
        return PasBuildResolvedModule(
            name = identity.string("name"),
            directory = directory,
            type = PasBuildProjectType.of(identity.string("projectType")),
            defines = body.strings("defines"),
            unitPaths = body.strings("unitPaths").mapNotNull(::resolve),
            dependencies = body.elements("dependencies").mapNotNull { it.asObjectOrNull() }.mapNotNull { dependency ->
                PasBuildResolvedDependency(
                    name = dependency.string("name") ?: return@mapNotNull null,
                    version = dependency.string("version"),
                    type = dependency.string("type"),
                    sourceDirectory = resolve(dependency.string("sourceDir")),
                )
            },
            sourceDirectory = resolve(directories?.string("source")),
            testSourceDirectory = resolve(directories?.string("testSource")),
            outputDirectory = resolve(output?.string("directory")),
            executable = resolve(output?.string("executable")),
        )
    }

    private fun pathOf(text: String): Path? = runCatching { Path.of(text) }.getOrNull()

    private fun JsonElement.asObjectOrNull(): JsonObject? = if (isJsonObject) asJsonObject else null

    private fun JsonObject.obj(name: String): JsonObject? = get(name)?.asObjectOrNull()

    private fun JsonObject.array(name: String): JsonArray? = get(name)?.takeIf { it.isJsonArray }?.asJsonArray

    private fun JsonObject.elements(name: String): List<JsonElement> = array(name)?.toList().orEmpty()

    private fun JsonObject.string(name: String): String? = get(name)?.asStringOrNull()

    private fun JsonObject.strings(name: String): List<String> = elements(name).mapNotNull { it.asStringOrNull() }

    private fun JsonElement.asStringOrNull(): String? =
        takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString?.trim()?.takeIf { it.isNotEmpty() }
}
