package com.activemind.intellij.pascal.debugger.gdb

/**
 * The RTL's containers as their contents (1.44.0): which class is one, where its count and its elements
 * are, and what an element is. Pure text rules, measured on GDB 18.1 / fpc 3.2.3 (`docs/HISTORY.md`, 1.44.0):
 *
 * - `TStringList` keeps `FCount` and `FList: PStringItemList`; `L^.FLIST^[i]` prints the item record
 *   `{FSTRING = 0x… 'alpha\000', FOBJECT = 0x0}` — and `.FSTRING` after the index is a parse error in GDB's
 *   Pascal mode, so the text is read out of the printed record;
 * - `TList` and `TObjectList` wrap a `TFPList` in `FList`: count `FLIST^.FCOUNT`, element `FLIST^.FLIST^[i]`;
 *   `TFPList` has them directly; `TFPObjectList` wraps a `TFPList` too;
 * - an element of an object list is a `POINTER`; its class is in the VMT (`GdbObjects`), and `^TThing(ptr)`
 *   is then an object like any other;
 * - a variable declared `TStrings` is a `TStringList` only at run time: its class is read from the VMT and
 *   the fields reached through `^TSTRINGLIST(S)^`.
 */
object PascalRtlContainers {

    enum class Kind { STRINGS, POINTERS, OBJECTS }

    /** [countPath] and [elementPath] follow the dereferenced object; `%d` is the index. */
    data class Container(val className: String, val kind: Kind, val countPath: String, val elementPath: String)

    private val KNOWN = listOf(
        Container("TSTRINGLIST", Kind.STRINGS, "FCOUNT", "FLIST^[%d]"),
        Container("TFPLIST", Kind.POINTERS, "FCOUNT", "FLIST^[%d]"),
        Container("TLIST", Kind.POINTERS, "FLIST^.FCOUNT", "FLIST^.FLIST^[%d]"),
        Container("TOBJECTLIST", Kind.OBJECTS, "FLIST^.FCOUNT", "FLIST^.FLIST^[%d]"),
        Container("TFPOBJECTLIST", Kind.OBJECTS, "FLIST^.FCOUNT", "FLIST^.FLIST^[%d]"),
    ).associateBy { it.className }

    /** Declared types whose run-time class may be a container: worth one VMT read. */
    private val DYNAMIC = setOf("TSTRINGS")

    fun of(typeName: String?): Container? = typeName?.uppercase()?.let(KNOWN::get)

    fun mayBeDynamic(typeName: String?): Boolean = typeName?.uppercase() in DYNAMIC

    /** The object's fields as an expression: the variable itself when its type is the class, a cast otherwise. */
    fun base(objectExpression: String, declaredType: String?, container: Container): String =
        if (declaredType?.equals(container.className, ignoreCase = true) == true) "$objectExpression^"
        else "^${container.className}($objectExpression)^"

    fun countExpression(base: String, container: Container): String = "$base.${container.countPath}"

    fun elementExpression(base: String, container: Container, index: Int): String =
        "$base." + container.elementPath.replace("%d", index.toString())

    private val STRING_ITEM = Regex("""FSTRING = (0x[0-9a-fA-F]+ '.*?'|0x0)(?=, FOBJECT = )""", RegexOption.DOT_MATCHES_ALL)
    private val ITEM_OBJECT = Regex("""FOBJECT = (0x[0-9a-fA-F]+)""")

    /** The text of a `TStringItem` as GDB prints the record, or null when the text is not one. */
    fun stringItemText(printedRecord: String): String? =
        STRING_ITEM.find(printedRecord)?.groupValues?.get(1)?.let(PascalGdbValues::cleanString)

    /** Whether the item carries an object (`AddObject`): then it is worth expanding. */
    fun stringItemHasObject(printedRecord: String): Boolean =
        ITEM_OBJECT.find(printedRecord)?.groupValues?.get(1)?.let { it != "0x0" } ?: false

    const val STRING_ITEM_TYPE = "TSTRINGITEM"
}
