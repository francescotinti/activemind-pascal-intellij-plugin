package com.activemind.intellij.pascal.types

/**
 * The primitive types of one compiler and the types it gives its literals (ADR-0005): ask the project's
 * driver — `PascalCompilerDriver.forProject(project).primitives`. A name is a [PascalType.Primitive] only
 * under the compiler that has it, so `Integer` in a Blaise project stays the unresolved name it is.
 */
interface PascalPrimitiveTypes {

    /** Normalised names (`toPascalKey`). */
    val names: Set<String>

    val integerLiteral: String
    val realLiteral: String

    /** The type of `'a'` and `#65`. */
    val characterLiteral: String
}

/** Free Pascal: the table type inference has always had. */
object FreePascalPrimitiveTypes : PascalPrimitiveTypes {
    override val names: Set<String> = setOf(
        "integer", "cardinal", "byte", "word", "longint", "longword", "int64", "qword",
        "shortint", "smallint", "single", "double", "extended", "real", "currency",
        "boolean", "bytebool", "wordbool", "longbool", "char", "widechar", "ansichar",
        "string", "ansistring", "widestring", "unicodestring", "shortstring", "pointer",
        "variant", "text",
    )
    override val integerLiteral: String = "Integer"
    override val realLiteral: String = "Double"
    override val characterLiteral: String = "Char"
}

/**
 * Blaise 0.16.2, measured from its own "Type mismatch … got '<type>'" messages (2026-12-07): an integer
 * literal is `Int64`, a real one `Float64`, and there is no character type — `'a'` and `#65` are `string`.
 */
object BlaisePrimitiveTypes : PascalPrimitiveTypes {
    override val names: Set<String> = setOf(
        "boolean", "byte", "float", "float32", "float64",
        "int", "int8", "int16", "int32", "int64", "uint", "uint8", "uint16", "uint32", "uint64",
        "pchar", "pointer", "string",
    )
    override val integerLiteral: String = "Int64"
    override val realLiteral: String = "Float64"
    override val characterLiteral: String = "string"
}
