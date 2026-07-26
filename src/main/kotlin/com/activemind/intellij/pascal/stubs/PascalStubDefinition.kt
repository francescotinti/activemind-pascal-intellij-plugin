package com.activemind.intellij.pascal.stubs

import com.activemind.intellij.pascal.index.PascalUnitIndex
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.PascalUnitHeader
import com.activemind.intellij.pascal.psi.impl.PascalUnitHeaderImpl
import com.activemind.intellij.pascal.util.toPascalKey
import com.activemind.intellij.pascal.parser.PascalParserDefinition
import com.activemind.intellij.pascal.psi.PascalFile
import com.intellij.psi.PsiFile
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
     * Increment on ANY change to what is serialized or indexed — the field set, the key set, the
     * order. A stale index that is silently accepted resolves names to the wrong files.
     */
    override val stubVersion: Int get() = 1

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

/** Builds the tree with [PascalFileStub] as its root, so the serializer above is the one used. */
class PascalStubBuilder : DefaultStubBuilder() {

    override fun createStubForFile(file: PsiFile): StubElement<*> =
        PascalFileStub(file as PascalFile)
}
