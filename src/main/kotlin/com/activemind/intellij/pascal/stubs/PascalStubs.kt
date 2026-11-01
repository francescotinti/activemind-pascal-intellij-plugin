package com.activemind.intellij.pascal.stubs

import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.PascalUnitHeader
import com.activemind.intellij.pascal.types.PascalTypeKind
import com.activemind.intellij.pascal.types.PascalVisibility
import com.intellij.psi.PsiElement
import com.intellij.psi.stubs.StubBase
import com.intellij.psi.stubs.StubElement

/**
 * A stub for a declaration that introduces names.
 *
 * [names] is a list from the very beginning even where a single name is all that can occur today: a
 * `varDecl` or `fieldDecl` declares several (`A, B: Integer`), and widening the shape later would
 * force a stub-version bump — an index rebuild for every user — over a one-line change.
 */
interface PascalNamedStub<T : PsiElement> : StubElement<T> {
    val names: List<String>
}

interface PascalUnitHeaderStub : PascalNamedStub<PascalUnitHeader>

class PascalUnitHeaderStubImpl(
    parent: StubElement<*>?,
    override val names: List<String>,
) : StubBase<PascalUnitHeader>(parent, PascalTypes.UNIT_HEADER), PascalUnitHeaderStub

/**
 * A top-level declaration's stub.
 *
 * [interfaceVisible] carries CLAUDE.md §12.2 into the index: only declarations inside a unit's
 * `interface` section are public. Storing it here rather than deriving it at query time is the whole
 * point — deriving it would need the section structure, i.e. a parse, which is what stubs exist to
 * avoid.
 *
 * Implementation-section declarations ARE still indexed. They are real declarations that Go to Symbol
 * should reach; it is importers that must filter, and this flag is what lets them.
 */
interface PascalDeclarationStub<T : PsiElement> : PascalNamedStub<T> {
    val interfaceVisible: Boolean

    /**
     * Pascal member visibility, stored so a member can be filtered without loading its type's body.
     *
     * An earlier round argued against storing this, on the grounds that it is derived from the last
     * marker preceding the member and "a later edit would invalidate it". That reasoning was wrong:
     * stubs are rebuilt whenever the file changes, so a stored derivation cannot go stale. Without it
     * the choice is between parsing the declaring unit on every member lookup and silently offering
     * private members to importers — and the second is worse than slow.
     *
     * Top-level declarations are `PUBLIC`: they have no enclosing type and their unit-level visibility
     * is [interfaceVisible].
     */
    val visibility: PascalVisibility

    /**
     * Names of the ancestors this type declares, empty for anything that is not a class with a heritage
     * clause.
     *
     * Present so member enumeration can tell "this type inherits nothing, the stub children are all of
     * it" from "ancestors must be walked", which still needs the PSI. Storing the names rather than
     * resolving them keeps stub building free of resolution, as §11.5 requires.
     */
    val ancestorNames: List<String>

    /**
     * Whether the declaration carries a class/record/helper body of its own.
     *
     * Distinguishes `TWidget = class … end` from an alias such as `TId = Integer`, which the stub cannot
     * otherwise tell apart — and must, because an alias has to be followed to the type it names while a
     * body-carrying declaration is answerable from the stub alone.
     */
    val declaresBody: Boolean

    /**
     * For `TFoo = class helper for TBar`, the name `TBar`; null for everything else.
     *
     * Indexed, so "which helper extends this type" is a keyed lookup. Without it, helper discovery has to
     * enumerate every declaration of every used unit — a full PSI walk that reintroduces the parse this
     * layer exists to avoid, on the member-completion path of all things.
     */
    val helperTargetName: String?

    /**
     * What kind of type a `typeDecl` declares — class, object, interface, record — and UNKNOWN for an alias or
     * for any other declaration. Read straight off the AST at stub time (no resolution, §11.5): it is what lets
     * the stub path give a class without an ancestor clause the members of the implicit `TObject`, and not a
     * record. `classType` itself is still not stubbed (CLAUDE.md 0-bis 13); this is one enum, not the clause.
     */
    val kind: PascalTypeKind
}

/**
 * Shared base for declaration stubs: they differ only in their PSI type and element type.
 *
 * `StubBase` needs the element type at construction, so each concrete stub supplies its own; nothing
 * else varies.
 */
abstract class PascalDeclarationStubBase<T : PsiElement>(
    parent: StubElement<*>?,
    elementType: com.intellij.psi.tree.IElementType,
    override val names: List<String>,
    override val interfaceVisible: Boolean,
    override val visibility: PascalVisibility = PascalVisibility.PUBLIC,
    override val ancestorNames: List<String> = emptyList(),
    override val declaresBody: Boolean = false,
    override val helperTargetName: String? = null,
    override val kind: PascalTypeKind = PascalTypeKind.UNKNOWN,
) : StubBase<T>(parent, elementType), PascalDeclarationStub<T>

class PascalTypeDeclStubImpl(
    parent: StubElement<*>?,
    names: List<String>,
    interfaceVisible: Boolean,
    visibility: PascalVisibility = PascalVisibility.PUBLIC,
    ancestorNames: List<String> = emptyList(),
    declaresBody: Boolean = false,
    helperTargetName: String? = null,
    kind: PascalTypeKind = PascalTypeKind.UNKNOWN,
) : PascalDeclarationStubBase<com.activemind.intellij.pascal.psi.PascalTypeDecl>(
    parent, PascalTypes.TYPE_DECL, names, interfaceVisible, visibility, ancestorNames, declaresBody, helperTargetName, kind,
)

class PascalRoutineDeclStubImpl(
    parent: StubElement<*>?,
    names: List<String>,
    interfaceVisible: Boolean,
    visibility: PascalVisibility = PascalVisibility.PUBLIC,
    ancestorNames: List<String> = emptyList(),
    declaresBody: Boolean = false,
    helperTargetName: String? = null,
    kind: PascalTypeKind = PascalTypeKind.UNKNOWN,
) : PascalDeclarationStubBase<com.activemind.intellij.pascal.psi.PascalRoutineDecl>(
    parent, PascalTypes.ROUTINE_DECL, names, interfaceVisible, visibility, ancestorNames, declaresBody, helperTargetName, kind,
)

class PascalConstDeclStubImpl(
    parent: StubElement<*>?,
    names: List<String>,
    interfaceVisible: Boolean,
    visibility: PascalVisibility = PascalVisibility.PUBLIC,
    ancestorNames: List<String> = emptyList(),
    declaresBody: Boolean = false,
    helperTargetName: String? = null,
    kind: PascalTypeKind = PascalTypeKind.UNKNOWN,
) : PascalDeclarationStubBase<com.activemind.intellij.pascal.psi.PascalConstDecl>(
    parent, PascalTypes.CONST_DECL, names, interfaceVisible, visibility, ancestorNames, declaresBody, helperTargetName, kind,
)

class PascalVarDeclStubImpl(
    parent: StubElement<*>?,
    names: List<String>,
    interfaceVisible: Boolean,
    visibility: PascalVisibility = PascalVisibility.PUBLIC,
    ancestorNames: List<String> = emptyList(),
    declaresBody: Boolean = false,
    helperTargetName: String? = null,
    kind: PascalTypeKind = PascalTypeKind.UNKNOWN,
) : PascalDeclarationStubBase<com.activemind.intellij.pascal.psi.PascalVarDecl>(
    parent, PascalTypes.VAR_DECL, names, interfaceVisible, visibility, ancestorNames, declaresBody, helperTargetName, kind,
)

/**
 * A class/record member's stub: field, property, method or enum member.
 *
 * Members reuse [PascalDeclarationStub] rather than getting a shape of their own. `interfaceVisible`
 * means the same thing — whether the DECLARING type sits in a unit's interface section — which is
 * exactly what an importer needs to know before offering the member.
 *
 * Pascal member visibility (`private`/`protected`/…) is deliberately NOT stored. It is decided by the
 * last marker preceding the member in the body, so recording it would mean either duplicating that scan
 * into the stub or storing a value that a later edit invalidates. Member visibility is only consulted
 * once a type is already being inspected, at which point the body is loaded anyway.
 */
class PascalFieldDeclStubImpl(
    parent: StubElement<*>?,
    names: List<String>,
    interfaceVisible: Boolean,
    visibility: PascalVisibility = PascalVisibility.PUBLIC,
    ancestorNames: List<String> = emptyList(),
    declaresBody: Boolean = false,
    helperTargetName: String? = null,
    kind: PascalTypeKind = PascalTypeKind.UNKNOWN,
) : PascalDeclarationStubBase<com.activemind.intellij.pascal.psi.PascalFieldDecl>(
    parent, PascalTypes.FIELD_DECL, names, interfaceVisible, visibility, ancestorNames, declaresBody, helperTargetName, kind,
)

class PascalPropertyDeclStubImpl(
    parent: StubElement<*>?,
    names: List<String>,
    interfaceVisible: Boolean,
    visibility: PascalVisibility = PascalVisibility.PUBLIC,
    ancestorNames: List<String> = emptyList(),
    declaresBody: Boolean = false,
    helperTargetName: String? = null,
    kind: PascalTypeKind = PascalTypeKind.UNKNOWN,
) : PascalDeclarationStubBase<com.activemind.intellij.pascal.psi.PascalPropertyDecl>(
    parent, PascalTypes.PROPERTY_DECL, names, interfaceVisible, visibility, ancestorNames, declaresBody, helperTargetName, kind,
)

class PascalEnumMemberStubImpl(
    parent: StubElement<*>?,
    names: List<String>,
    interfaceVisible: Boolean,
    visibility: PascalVisibility = PascalVisibility.PUBLIC,
    ancestorNames: List<String> = emptyList(),
    declaresBody: Boolean = false,
    helperTargetName: String? = null,
    kind: PascalTypeKind = PascalTypeKind.UNKNOWN,
) : PascalDeclarationStubBase<com.activemind.intellij.pascal.psi.PascalEnumMember>(
    parent, PascalTypes.ENUM_MEMBER, names, interfaceVisible, visibility, ancestorNames, declaresBody, helperTargetName, kind,
)
