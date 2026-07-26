package com.activemind.intellij.pascal.lang

import com.intellij.openapi.fileTypes.FileTypeManager
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Task 3 acceptance: IDEA must recognize every Object Pascal source extension
 * (CLAUDE.md §3.2, §8.3) and map it to [PascalFileType].
 */
class PascalFileTypeTest : BasePlatformTestCase() {

    fun testPasFileIsRecognizedAsObjectPascal() {
        val fileType = FileTypeManager.getInstance().getFileTypeByFileName("Example.pas")

        assertEquals(PascalFileType, fileType)
    }

    fun testEveryPascalExtensionIsRecognized() {
        val extensions = listOf("pas", "pp", "p", "lpr", "dpr", "dpk", "inc")

        val unrecognized = extensions.filter { extension ->
            FileTypeManager.getInstance().getFileTypeByFileName("Example.$extension") != PascalFileType
        }

        assertEquals("extensions not mapped to Object Pascal", emptyList<String>(), unrecognized)
    }

    fun testFileTypeExposesExpectedMetadata() {
        assertEquals("Object Pascal", PascalFileType.name)
        assertEquals("pas", PascalFileType.defaultExtension)
        assertEquals(PascalLanguage, PascalFileType.language)
        assertFalse("description must come from the message bundle", PascalFileType.description.isBlank())
    }

    /**
     * Catches icons that are missing from the packaged artifact.
     *
     * Scope, verified by deliberately mutating the code:
     * - a wrong path in [PascalIcons] is NOT caught here — `IconLoader` silently returns a
     *   placeholder of valid size, and the SVG resource still exists, so both this test and an
     *   assertion on the icon object keep passing. That failure mode is only visible in the IDE
     *   (manual sandbox check);
     * - a resource that is deleted or not packaged IS caught.
     */
    fun testIconResourcesArePackaged() {
        val missing = listOf("/icons/pascal.svg", "/icons/pascal_dark.svg")
            .filter { path -> PascalIcons::class.java.getResource(path) == null }

        assertEquals("icon resources missing from the classpath", emptyList<String>(), missing)
        assertNotNull(PascalFileType.icon)
    }
}
