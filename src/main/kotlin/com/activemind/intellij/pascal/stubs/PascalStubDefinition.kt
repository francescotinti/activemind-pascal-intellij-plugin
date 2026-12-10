package com.activemind.intellij.pascal.stubs

import com.activemind.intellij.pascal.index.PascalAncestorIndex
import com.activemind.intellij.pascal.index.PascalConstantIndex
import com.activemind.intellij.pascal.index.PascalHelperIndex
import com.activemind.intellij.pascal.index.PascalMemberIndex
import com.activemind.intellij.pascal.index.PascalDeclarationVisibility
import com.activemind.intellij.pascal.index.PascalRoutineIndex
import com.activemind.intellij.pascal.index.PascalTypeIndex
import com.activemind.intellij.pascal.index.PascalUnitIndex
import com.activemind.intellij.pascal.index.namesOf
import com.activemind.intellij.pascal.psi.PascalConstDecl
import com.activemind.intellij.pascal.psi.PascalEnumMember
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.activemind.intellij.pascal.psi.impl.PascalConstDeclImpl
import com.activemind.intellij.pascal.psi.impl.PascalEnumMemberImpl
import com.activemind.intellij.pascal.psi.impl.PascalFieldDeclImpl
import com.activemind.intellij.pascal.psi.impl.PascalPropertyDeclImpl
import com.activemind.intellij.pascal.psi.impl.PascalRoutineDeclImpl
import com.activemind.intellij.pascal.psi.impl.PascalTypeDeclImpl
import com.activemind.intellij.pascal.psi.impl.PascalVarDeclImpl
import com.intellij.psi.stubs.StubIndexKey
import com.intellij.psi.tree.IElementType
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.PascalUnitHeader
import com.activemind.intellij.pascal.psi.impl.PascalUnitHeaderImpl
import com.activemind.intellij.pascal.util.toPascalAncestorKey
import com.activemind.intellij.pascal.util.toPascalKey
import com.activemind.intellij.pascal.parser.PascalParserDefinition
import com.activemind.intellij.pascal.psi.PascalFile
import com.intellij.psi.PsiFile
import com.intellij.lang.ASTNode
import com.activemind.intellij.pascal.directives.PascalConditionalBranches
import com.activemind.intellij.pascal.directives.PascalInactiveBranch
import com.activemind.intellij.pascal.directives.PascalInactiveRanges
import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.intellij.psi.StubBuilder
import com.intellij.psi.stubs.PsiFileStub
import com.intellij.psi.stubs.PsiFileStubImpl
import com.intellij.psi.stubs.Stub
import com.intellij.psi.stubs.ObjectStubSerializer
import com.intellij.psi.stubs.DefaultStubBuilder
import com.intellij.psi.stubs.IndexSink
import com.intellij.psi.stubs.LanguageStubDefinition
import com.intellij.psi.stubs.StubElement
import com.intellij.psi.stubs.StubInputStream
import com.intellij.psi.stubs.StubOutputStream
import com.intellij.psi.stubs.StubRegistry
import com.intellij.psi.stubs.StubRegistryExtension
import com.intellij.psi.stubs.StubSerializingElementFactory

/**
 * Declares that Object Pascal files have stubs, and how old ones are invalidated.
 *
 * This is the CURRENT API (`languageStubDefinition` + `stubElementRegistryExtension`). The older
 * `IStubFileElementType` route that the SDK documentation still shows is `@ApiStatus.Obsolete` in
 * 2026.2 and therefore off limits under §0.6; it also logs an error when constructed after index
 * initialisation, and a logged error fails a test.
 *
 * Because of that, `PascalParserDefinition.getFileNodeType()` stays an ordinary `IFileElementType`:
 * the platform learns about Pascal stubs from this extension, not from the file node type.
 */
class PascalStubDefinition : LanguageStubDefinition {

    /**
     * Increment on ANY change to what is serialized or indexed — **and on any change to the grammar.**
     *
     * The grammar clause is the one that was learned the hard way. A stub tree records which AST nodes
     * carried stubs; change a rule and the same text parses into a different shape, so a stub tree built
     * by the old grammar no longer lines up with the new parse. The platform then throws
     * `Stub count (N) doesn't match stubbed node length (M)` from deep inside `loadTreeElement`, names
     * this plugin as the one to blame, and — because it surfaces while a completion contributor is
     * running — takes the whole completion session down with it. The user sees an empty popup and no
     * reason for it.
     *
     * Version 7 exists because 1.6.0 and 1.7.0 changed `exceptPart`, `propertyDecl` and `classBody`
     * while this number stayed at 6. `PascalStubVersionTest` now fails whenever `Pascal.bnf` changes
     * without this being touched, so the lesson does not have to be learned twice.
     *
     * Version 8 is not a grammar change: `PascalAncestorIndex` made every type occur under the names
     * it derives from, and an index whose contents changed while its version did not is an index that
     * answers from stale data for every file the user does not happen to edit. The grammar fingerprint
     * in `PascalStubVersionTest` is unchanged for exactly that reason — it pins `Pascal.bnf`, not this
     * number.
     *
     * Version 9 is a grammar change again: `inheritedStatement` and `inheritedExpr` gained a mixin so
     * `inherited Foo` is a reference. No stub format changed, but a mixin changes the PSI class the
     * parser instantiates for those nodes, and the rule is the rule — every edit to `Pascal.bnf` bumps.
     *
     * Version 10 is the version-8 kind again: neither grammar nor format changed, but **which nodes get a
     * stub** did — declarations inside a conditional branch the configuration proves dead no longer do.
     * A stub tree persisted by 1.27.0 has them; the tree 1.28.0 derives from the same AST does not, and
     * binding one to the other is the `Stub count doesn't match` error. Bumping makes every file reindex
     * once at the first start.
     *
     * Version 11 is a grammar change: `constDecl`, `typeDecl`, `varDecl` and `fieldDecl` accept hint
     * directives (`deprecated 'msg'`, `platform`, …) before their `;`, and `recordType` tolerates a stray
     * `;` between members. The rule is the rule.
     *
     * Version 12 is a grammar change: `class of T`, `type T`, an interface GUID (`['{…}']` or a constant),
     * variant records and `type`/`const` sections inside a class body. The RTL headers open with them, and
     * everything after them used to be lost.
     *
     * Version 13 is the version-8 kind: no grammar change, but the parser now skips every provably dead
     * conditional branch (ADR-0002, `PascalConditionalLexer`), so the same text parses into a different tree.
     *
     * Version 14: the typeDecl stub records the type's kind (class, object, interface, record), so the stub
     * path can give a class without an ancestor clause the members of the implicit `TObject` without loading
     * its file — and a grammar change (`string[N]`, codepage strings, global properties, `[directives]`).
     *
     * Version 15 is a grammar change: juxtaposed string literals, `absolute` and variable directives, the
     * C-style compound assignments, a calling convention after a procedural type, and the `uses` recovery.
     *
     * Version 16 is a grammar change: `asm … end` as the body of a routine.
     *
     * Version 17 is the version-13 kind: no grammar change, but in a project whose compiler is Blaise the
     * lexer reads multi-line strings and digit separators as one token each (ADR-0005), so a file already
     * indexed there parses into a different tree.
     *
     * Version 18 is a grammar change: the declarations of the Blaise dialect — member attributes, `static`
     * methods, generic methods defined outside their class, `reference to` routine types — each behind
     * the dialect guard, so a Free Pascal file parses as it did.
     *
     * Version 19 is a grammar change: the expressions and statements of the Blaise dialect — lambdas,
     * anonymous routines, a `var` among statements — behind the same guard.
     *
     * Version 20 is a grammar change: a class body does not begin at the `;` that ends `E = class(TObject);`.
     *
     * Version 21 is a grammar change: the forms Blaise does not have are behind the Free-Pascal-only
     * guard (ADR-0005), so a Blaise project's files parse into a different tree; a Free Pascal file does not.
     *
     * Version 22 is a grammar change: `file of T`.
     *
     * Version 23 is a grammar change: under Blaise `operator` opens a routine only after `class`, and
     * a statement that is a bare reference carries an error.
     *
     * Version 24 is a grammar change: an argument may carry a width and decimals (`WriteLn(D:0:2)`).
     *
     * Version 25 is a grammar change: `var` among the members of a class or record.
     *
     * Version 26 is a grammar change: Blaise's `static property` and a field called `property`.
     *
     * Version 27 is a grammar change: Blaise's attributes before a type and a variable, and the capture
     * list of an anonymous routine.
     *
     * Version 28 is a grammar change: a local section in a Blaise lambda and `TList<>.Create()`.
     *
     * Version 29 is a grammar change: Blaise's `{$EMBED}` and `{$EMBEDSTR}` are a literal.
     *
     * Version 30 is a grammar change: the declarations Blaise refuses are marked in a Blaise file.
     *
     * Version 31 is a grammar change: the statements, expressions and names Blaise refuses are marked.
     *
     * Version 32 has no grammar change: in a Blaise file the dead branches are the ones Blaise skips
     * (`{$IF}` opens nothing), so which declarations carry a stub changed.
     */
    override val stubVersion: Int get() = 32

    override val builder: StubBuilder get() = PascalStubBuilder()
}

/** Binds each stubbed element type to the factory that serializes it. */
class PascalStubRegistryExtension : StubRegistryExtension {

    override fun register(registry: StubRegistry) {
        // The ROOT of the stub tree needs a serializer of its own, keyed on the file element type:
        // `LanguageStubDescriptor` exposes `fileElementSerializer`, and without this registration the
        // tree cannot be persisted, so the index silently stays empty.
        registry.registerStubSerializer(PascalParserDefinition.FILE, PascalFileStubSerializer)
        registry.registerStubSerializingFactory(PascalTypes.UNIT_HEADER, PascalUnitHeaderStubFactory)
        registry.registerStubSerializingFactory(PascalTypes.TYPE_DECL, PascalTypeDeclStubFactory)
        registry.registerStubSerializingFactory(PascalTypes.ROUTINE_DECL, PascalRoutineDeclStubFactory)
        registry.registerStubSerializingFactory(PascalTypes.CONST_DECL, PascalConstDeclStubFactory)
        registry.registerStubSerializingFactory(PascalTypes.VAR_DECL, PascalVarDeclStubFactory)
        registry.registerStubSerializingFactory(PascalTypes.FIELD_DECL, PascalFieldDeclStubFactory)
        registry.registerStubSerializingFactory(PascalTypes.PROPERTY_DECL, PascalPropertyDeclStubFactory)
        registry.registerStubSerializingFactory(PascalTypes.ENUM_MEMBER, PascalEnumMemberStubFactory)
    }
}

/**
 * Creates, serializes and indexes the stub of a `unit X;` header.
 *
 * The external id is a persisted identifier: changing it orphans every existing index entry, so it
 * is written out literally rather than derived from a class name that a refactoring could rename.
 */
object PascalUnitHeaderStubFactory :
    StubSerializingElementFactory<PascalUnitHeaderStub, PascalUnitHeader> {

    override fun getExternalId(): String = "pascal.unitHeader"

    override fun createStub(psi: PascalUnitHeader, parentStub: StubElement<*>?): PascalUnitHeaderStub =
        PascalUnitHeaderStubImpl(parentStub, listOfNotNull(psi.name))

    override fun createPsi(stub: PascalUnitHeaderStub): PascalUnitHeader =
        PascalUnitHeaderImpl(stub, PascalTypes.UNIT_HEADER)

    override fun serialize(stub: PascalUnitHeaderStub, dataStream: StubOutputStream) {
        dataStream.writeVarInt(stub.names.size)
        stub.names.forEach { dataStream.writeName(it) }
    }

    override fun deserialize(
        dataStream: StubInputStream,
        parentStub: StubElement<*>?,
    ): PascalUnitHeaderStub {
        val count = dataStream.readVarInt()
        val names = ArrayList<String>(count)
        repeat(count) { dataStream.readNameString()?.let(names::add) }
        return PascalUnitHeaderStubImpl(parentStub, names)
    }

    /** Keys are normalised, because Pascal is case-insensitive and lookups must be too. */
    override fun indexStub(stub: PascalUnitHeaderStub, sink: IndexSink) {
        stub.names.forEach { sink.occurrence(PascalUnitIndex.KEY, it.toPascalKey()) }
    }
}

/** Root of a Pascal stub tree. Carries no data — the file's identity is the virtual file itself. */
class PascalFileStub(file: PascalFile?) : PsiFileStubImpl<PascalFile>(file)

/**
 * Serializer for the stub-tree root.
 *
 * Nothing is written: the root exists only to parent the declaration stubs. It still needs a stable
 * external id, because that id is what the persisted index refers to.
 */
object PascalFileStubSerializer : ObjectStubSerializer<PsiFileStub<PascalFile>, Stub> {

    override fun getExternalId(): String = "pascal.file"

    override fun serialize(stub: PsiFileStub<PascalFile>, dataStream: StubOutputStream) = Unit

    override fun deserialize(dataStream: StubInputStream, parentStub: Stub?): PsiFileStub<PascalFile> =
        PascalFileStub(null)

    override fun indexStub(stub: PsiFileStub<PascalFile>, sink: IndexSink) = Unit
}

/**
 * Builds the tree with [PascalFileStub] as its root, so the serializer above is the one used — and leaves
 * out every node inside a conditional branch the project's configuration can prove dead (§20.4: "non
 * indicizzare simboli inattivi come attivi nella configurazione selezionata").
 *
 * **Where the verdict lives matters.** The platform compares the stub tree it reads from the index with
 * the *stubbed spine* of the AST — the nodes whose element type has a stub factory — and the spine does not
 * go through this builder: it asks each factory `shouldCreateStub(node)`. A builder that skipped nodes on
 * its own produced `Stub count (4) doesn't match stubbed node length (6)` the moment a tree was loaded.
 * So the decision is [PascalDeclarationStubFactory.shouldCreateStub], the same predicate for the index
 * and for the spine, and [skipChildProcessingWhenBuildingStubs] only prunes dead subtrees early — a whole
 * `classType` body rather than its leaves one by one — which is consistent because every stubbed node
 * inside a dead range fails `shouldCreateStub` too.
 *
 * The ranges come from `PascalInactiveRanges`, computed from the file's **text** through the lexer and
 * cached on the file — including the throwaway copy an indexer hands over, whose tree must not be loaded
 * to find a handful of directive leaves. Nothing here resolves or reads another file (SPEC §11.5).
 */
class PascalStubBuilder : DefaultStubBuilder() {

    private var inactive: List<PascalInactiveBranch> = emptyList()

    override fun createStubForFile(file: PsiFile): StubElement<*> {
        inactive = PascalInactiveRanges.of(file)
        return PascalFileStub(file as PascalFile)
    }

    /** Pruning only: the verdict per stubbed node is [PascalDeclarationStubFactory.shouldCreateStub]'s. */
    override fun skipChildProcessingWhenBuildingStubs(parent: ASTNode, node: ASTNode): Boolean =
        inactive.isNotEmpty() && PascalInactiveRanges.covers(inactive, node.textRange)
}

/**
 * Ancestor names written in a type's heritage clause, or empty.
 *
 * Only the NAMES: resolving them would mean resolution during stub building, which §11.5 forbids. They
 * exist so member enumeration can distinguish "this type inherits nothing, so its stub children are all
 * of it" from "ancestors must be walked", which still needs the PSI.
 */
private fun ancestorNamesOf(psi: com.intellij.psi.PsiElement): List<String> {
    val typeDecl = psi as? com.activemind.intellij.pascal.psi.PascalTypeDecl ?: return emptyList()
    val classType = typeDecl.typeRef?.classType ?: return emptyList()
    val heritage = classType.classHeritage ?: classType.helperSuffix?.classHeritage ?: return emptyList()
    return heritage.ancestorRefList.map { it.text.trim() }
}

/** The type a helper extends (`class helper for TBar` -> "TBar"), or null when this is not a helper. */
private fun helperTargetNameOf(psi: com.intellij.psi.PsiElement): String? {
    val typeRef = (psi as? com.activemind.intellij.pascal.psi.PascalTypeDecl)?.typeRef ?: return null
    val body: com.intellij.psi.PsiElement =
        typeRef.classType ?: typeRef.recordType ?: typeRef.typeHelperType ?: return null
    val suffix = when (body) {
        is com.activemind.intellij.pascal.psi.PascalClassType -> body.helperSuffix
        is com.activemind.intellij.pascal.psi.PascalRecordType -> body.helperSuffix
        is com.activemind.intellij.pascal.psi.PascalTypeHelperType -> body.helperSuffix
        else -> null
    } ?: return null
    return suffix.typeRef?.text?.trim()?.substringAfterLast('.')
}

/** The kind of type a `typeDecl` declares, read from its own body without resolving anything (§11.5). */
private fun kindOf(psi: com.intellij.psi.PsiElement): com.activemind.intellij.pascal.types.PascalTypeKind {
    val typeRef = (psi as? com.activemind.intellij.pascal.psi.PascalTypeDecl)?.typeRef
        ?: return com.activemind.intellij.pascal.types.PascalTypeKind.UNKNOWN
    typeRef.classType?.let { return com.activemind.intellij.pascal.types.PascalHeritageResolver.kindOf(it) }
    if (typeRef.recordType != null) return com.activemind.intellij.pascal.types.PascalTypeKind.RECORD
    return com.activemind.intellij.pascal.types.PascalTypeKind.UNKNOWN
}

/**
 * True when the declaration is `X = class/record/… end` rather than an alias to another type — or a forward
 * declaration. `TStream = class;` has a classType but no `end`: it declares no body, and from 1.31.0 the stub
 * says so, which is what lets a name with a forward and a complete declaration resolve to the complete one
 * without loading the file (`PascalForwardDeclarations`).
 */
internal fun declaresBodyOf(psi: com.intellij.psi.PsiElement): Boolean {
    val typeRef = (psi as? com.activemind.intellij.pascal.psi.PascalTypeDecl)?.typeRef ?: return false
    typeRef.classType?.let { return it.node.findChildByType(com.activemind.intellij.pascal.psi.PascalTypes.END) != null }
    return typeRef.recordType != null || typeRef.typeHelperType != null
}

/**
 * Shared serialization for top-level declaration stubs.
 *
 * They differ only in PSI type, element type, external id and target index, so the format lives in one
 * place: a format defined per-rule would drift, and a drifting stub format is corruption that surfaces
 * as wrong navigation rather than as an error.
 *
 * The external id is persisted, so it is spelled out literally rather than derived from a class name a
 * refactoring could change.
 */
abstract class PascalDeclarationStubFactory<S : PascalDeclarationStub<P>, P : com.intellij.psi.PsiElement>(
    private val externalId: String,
    private val elementType: IElementType,
) : StubSerializingElementFactory<S, P> {

    protected abstract fun create(
        parent: StubElement<*>?,
        names: List<String>,
        visible: Boolean,
        visibility: com.activemind.intellij.pascal.types.PascalVisibility,
        ancestorNames: List<String>,
        declaresBody: Boolean,
        helperTargetName: String?,
        kind: com.activemind.intellij.pascal.types.PascalTypeKind,
    ): S

    protected abstract fun indexKeys(): List<StubIndexKey<String, out com.intellij.psi.PsiElement>>

    override fun getExternalId(): String = externalId

    /**
     * A declaration inside a conditional branch the configuration proves dead gets no stub. Consulted by the
     * platform both when indexing and when binding a loaded tree to its stubs: see [PascalStubBuilder].
     */
    override fun shouldCreateStub(node: ASTNode): Boolean = !PascalInactiveRanges.isInactive(node.psi)

    override fun createStub(psi: P, parentStub: StubElement<*>?): S = create(
        parentStub,
        namesOf(psi),
        PascalDeclarationVisibility.computeFromPsi(psi),
        // Computed here, where the body is loaded anyway because the file is being parsed to build
        // stubs in the first place — so this costs nothing and saves a parse per lookup later.
        com.activemind.intellij.pascal.types.PascalVisibility.of(psi),
        ancestorNamesOf(psi),
        declaresBodyOf(psi),
        helperTargetNameOf(psi),
        kindOf(psi),
    )

    override fun serialize(stub: S, dataStream: StubOutputStream) {
        dataStream.writeVarInt(stub.names.size)
        stub.names.forEach { dataStream.writeName(it) }
        dataStream.writeBoolean(stub.interfaceVisible)
        dataStream.writeVarInt(stub.visibility.ordinal)
        dataStream.writeVarInt(stub.ancestorNames.size)
        stub.ancestorNames.forEach { dataStream.writeName(it) }
        dataStream.writeBoolean(stub.declaresBody)
        dataStream.writeName(stub.helperTargetName)
        dataStream.writeVarInt(stub.kind.ordinal)
    }

    override fun deserialize(dataStream: StubInputStream, parentStub: StubElement<*>?): S {
        val count = dataStream.readVarInt()
        val names = ArrayList<String>(count)
        repeat(count) { dataStream.readNameString()?.let(names::add) }
        val interfaceVisible = dataStream.readBoolean()
        val visibilityOrdinal = dataStream.readVarInt()
        val ancestorCount = dataStream.readVarInt()
        val ancestors = ArrayList<String>(ancestorCount)
        repeat(ancestorCount) { dataStream.readNameString()?.let(ancestors::add) }
        return create(
            parentStub,
            names,
            interfaceVisible,
            com.activemind.intellij.pascal.types.PascalVisibility.entries
                .getOrElse(visibilityOrdinal) { com.activemind.intellij.pascal.types.PascalVisibility.PUBLIC },
            ancestors,
            dataStream.readBoolean(),
            dataStream.readNameString(),
            com.activemind.intellij.pascal.types.PascalTypeKind.entries
                .getOrElse(dataStream.readVarInt()) { com.activemind.intellij.pascal.types.PascalTypeKind.UNKNOWN },
        )
    }

    /**
     * Every name is indexed, including implementation-section ones: the stub records visibility and
     * importers filter on it, so Go to Symbol can still reach a private declaration (§12.2 is about
     * what an IMPORTER sees, not about what exists).
     */
    /** Extra occurrences that are not keyed on the declaration's own name. */
    protected open fun extraKeys(stub: S): List<Pair<StubIndexKey<String, out com.intellij.psi.PsiElement>, String>> =
        emptyList()

    @Suppress("UNCHECKED_CAST")
    override fun indexStub(stub: S, sink: IndexSink) {
        val keys = indexKeys()
        stub.names.forEach { name ->
            val key = name.toPascalKey()
            keys.forEach { sink.occurrence(it as StubIndexKey<String, com.intellij.psi.PsiElement>, key) }
        }
        extraKeys(stub).forEach { (indexKey, key) ->
            sink.occurrence(indexKey as StubIndexKey<String, com.intellij.psi.PsiElement>, key)
        }
    }
}

object PascalTypeDeclStubFactory :
    PascalDeclarationStubFactory<PascalTypeDeclStubImpl, PascalTypeDecl>("pascal.typeDecl", PascalTypes.TYPE_DECL) {
    override fun create(
        parent: StubElement<*>?,
        names: List<String>,
        visible: Boolean,
        visibility: com.activemind.intellij.pascal.types.PascalVisibility,
        ancestorNames: List<String>,
        declaresBody: Boolean,
        helperTargetName: String?,
        kind: com.activemind.intellij.pascal.types.PascalTypeKind,
    ) = PascalTypeDeclStubImpl(parent, names, visible, visibility, ancestorNames, declaresBody, helperTargetName, kind)
    override fun indexKeys() = listOf(PascalTypeIndex.KEY)

    /**
     * A type declaration occurs under two kinds of key that are not its own name: the type a helper
     * extends, and every type it derives from.
     *
     * The ancestor keys are what make "who derives from this?" a lookup. They are the names **as
     * written**, reduced by `toPascalAncestorKey()`: nothing is resolved here, because resolution
     * during stub building is forbidden (§11.5) and because an ancestor that resolves to nothing is
     * still a fact about this type worth indexing.
     */
    override fun extraKeys(stub: PascalTypeDeclStubImpl) =
        stub.helperTargetName?.let { listOf(PascalHelperIndex.KEY to it.toPascalKey()) }.orEmpty() +
            stub.ancestorNames
                .map { it.toPascalAncestorKey() }
                .filter { it.isNotEmpty() }
                .distinct()
                .map { PascalAncestorIndex.KEY to it }
    override fun createPsi(stub: PascalTypeDeclStubImpl): PascalTypeDecl =
        PascalTypeDeclImpl(stub, PascalTypes.TYPE_DECL)
}

object PascalRoutineDeclStubFactory :
    PascalDeclarationStubFactory<PascalRoutineDeclStubImpl, PascalRoutineDecl>("pascal.routineDecl", PascalTypes.ROUTINE_DECL) {
    override fun create(
        parent: StubElement<*>?,
        names: List<String>,
        visible: Boolean,
        visibility: com.activemind.intellij.pascal.types.PascalVisibility,
        ancestorNames: List<String>,
        declaresBody: Boolean,
        helperTargetName: String?,
        kind: com.activemind.intellij.pascal.types.PascalTypeKind,
    ) = PascalRoutineDeclStubImpl(parent, names, visible, visibility, ancestorNames, declaresBody, helperTargetName, kind)
    // Both indices: a routine inside a class body is a routine AND a member, and which one a caller
    // reaches for depends on whether it is resolving `Something.Method` or a bare name.
    override fun indexKeys() = listOf(PascalRoutineIndex.KEY, PascalMemberIndex.KEY)
    override fun createPsi(stub: PascalRoutineDeclStubImpl): PascalRoutineDecl =
        PascalRoutineDeclImpl(stub, PascalTypes.ROUTINE_DECL)
}

object PascalConstDeclStubFactory :
    PascalDeclarationStubFactory<PascalConstDeclStubImpl, PascalConstDecl>("pascal.constDecl", PascalTypes.CONST_DECL) {
    override fun create(
        parent: StubElement<*>?,
        names: List<String>,
        visible: Boolean,
        visibility: com.activemind.intellij.pascal.types.PascalVisibility,
        ancestorNames: List<String>,
        declaresBody: Boolean,
        helperTargetName: String?,
        kind: com.activemind.intellij.pascal.types.PascalTypeKind,
    ) = PascalConstDeclStubImpl(parent, names, visible, visibility, ancestorNames, declaresBody, helperTargetName, kind)
    override fun indexKeys() = listOf(PascalConstantIndex.KEY)
    override fun createPsi(stub: PascalConstDeclStubImpl): PascalConstDecl =
        PascalConstDeclImpl(stub, PascalTypes.CONST_DECL)
}

object PascalVarDeclStubFactory :
    PascalDeclarationStubFactory<PascalVarDeclStubImpl, PascalVarDecl>("pascal.varDecl", PascalTypes.VAR_DECL) {
    override fun create(
        parent: StubElement<*>?,
        names: List<String>,
        visible: Boolean,
        visibility: com.activemind.intellij.pascal.types.PascalVisibility,
        ancestorNames: List<String>,
        declaresBody: Boolean,
        helperTargetName: String?,
        kind: com.activemind.intellij.pascal.types.PascalTypeKind,
    ) = PascalVarDeclStubImpl(parent, names, visible, visibility, ancestorNames, declaresBody, helperTargetName, kind)
    override fun indexKeys() = listOf(PascalConstantIndex.KEY)
    override fun createPsi(stub: PascalVarDeclStubImpl): PascalVarDecl =
        PascalVarDeclImpl(stub, PascalTypes.VAR_DECL)
}

object PascalFieldDeclStubFactory :
    PascalDeclarationStubFactory<PascalFieldDeclStubImpl, PascalFieldDecl>("pascal.fieldDecl", PascalTypes.FIELD_DECL) {
    override fun create(
        parent: StubElement<*>?,
        names: List<String>,
        visible: Boolean,
        visibility: com.activemind.intellij.pascal.types.PascalVisibility,
        ancestorNames: List<String>,
        declaresBody: Boolean,
        helperTargetName: String?,
        kind: com.activemind.intellij.pascal.types.PascalTypeKind,
    ) = PascalFieldDeclStubImpl(parent, names, visible, visibility, ancestorNames, declaresBody, helperTargetName, kind)
    override fun indexKeys() = listOf(PascalMemberIndex.KEY)
    override fun createPsi(stub: PascalFieldDeclStubImpl): PascalFieldDecl =
        PascalFieldDeclImpl(stub, PascalTypes.FIELD_DECL)
}

object PascalPropertyDeclStubFactory :
    PascalDeclarationStubFactory<PascalPropertyDeclStubImpl, PascalPropertyDecl>("pascal.propertyDecl", PascalTypes.PROPERTY_DECL) {
    override fun create(
        parent: StubElement<*>?,
        names: List<String>,
        visible: Boolean,
        visibility: com.activemind.intellij.pascal.types.PascalVisibility,
        ancestorNames: List<String>,
        declaresBody: Boolean,
        helperTargetName: String?,
        kind: com.activemind.intellij.pascal.types.PascalTypeKind,
    ) = PascalPropertyDeclStubImpl(parent, names, visible, visibility, ancestorNames, declaresBody, helperTargetName, kind)
    override fun indexKeys() = listOf(PascalMemberIndex.KEY)
    override fun createPsi(stub: PascalPropertyDeclStubImpl): PascalPropertyDecl =
        PascalPropertyDeclImpl(stub, PascalTypes.PROPERTY_DECL)
}

object PascalEnumMemberStubFactory :
    PascalDeclarationStubFactory<PascalEnumMemberStubImpl, PascalEnumMember>("pascal.enumMember", PascalTypes.ENUM_MEMBER) {
    override fun create(
        parent: StubElement<*>?,
        names: List<String>,
        visible: Boolean,
        visibility: com.activemind.intellij.pascal.types.PascalVisibility,
        ancestorNames: List<String>,
        declaresBody: Boolean,
        helperTargetName: String?,
        kind: com.activemind.intellij.pascal.types.PascalTypeKind,
    ) = PascalEnumMemberStubImpl(parent, names, visible, visibility, ancestorNames, declaresBody, helperTargetName, kind)
    override fun indexKeys() = listOf(PascalMemberIndex.KEY)
    override fun createPsi(stub: PascalEnumMemberStubImpl): PascalEnumMember =
        PascalEnumMemberImpl(stub, PascalTypes.ENUM_MEMBER)
}
