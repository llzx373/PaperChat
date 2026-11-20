package com.paperchat.data.library

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.io.File
import java.nio.file.Files

class LibraryRulesTest {

    @Test
    fun sha256MatchesKnownDigestAndFileBytes() {
        val bytes = "abc".toByteArray()
        val expected = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

        assertThat(LibraryRules.sha256(bytes)).isEqualTo(expected)
        assertThat(LibraryRules.sha256(bytes)).isEqualTo(LibraryRules.sha256(bytes))

        val file = Files.createTempFile("library-hash", ".bin").toFile()
        try {
            file.writeBytes(bytes)
            assertThat(LibraryRules.sha256(file)).isEqualTo(expected)
        } finally {
            file.delete()
        }
    }

    @Test
    fun sha256DiffersForDifferentContent() {
        val a = LibraryRules.sha256("资料甲".toByteArray())
        val b = LibraryRules.sha256("资料乙".toByteArray())

        assertThat(a).hasLength(64)
        assertThat(a).isNotEqualTo(b)
        assertThat(LibraryRules.isContentHash(a)).isTrue()
        assertThat(LibraryRules.isContentHash("ABC")).isFalse()
        assertThat(LibraryRules.isContentHash(a.uppercase())).isTrue()
    }

    @Test
    fun sanitizeExtensionKeepsAlphanumericUpToTwelveCharacters() {
        assertThat(LibraryRules.sanitizeExtension("PDF")).isEqualTo("pdf")
        assertThat(LibraryRules.sanitizeExtension(".md")).isEqualTo("md")
        assertThat(LibraryRules.sanitizeExtension("a.b")).isEqualTo("ab")
        assertThat(LibraryRules.sanitizeExtension("../pdf")).isEqualTo("pdf")
        assertThat(LibraryRules.sanitizeExtension("tar.gz")).isEqualTo("targz")
        assertThat(LibraryRules.sanitizeExtension("abcdefghijklmnop")).isEqualTo("abcdefghijkl")
        assertThat(LibraryRules.sanitizeExtension("")).isEqualTo("bin")
        assertThat(LibraryRules.sanitizeExtension("...")).isEqualTo("bin")
    }

    @Test
    fun quotaRejectsAtDocumentAndByteLimits() {
        assertThat(LibraryRules.quota(0, 0, 1024)).isEqualTo(LibraryRules.Quota.OK)
        assertThat(LibraryRules.quota(499, 0, 1024)).isEqualTo(LibraryRules.Quota.OK)
        assertThat(LibraryRules.quota(500, 0, 1024)).isEqualTo(LibraryRules.Quota.MAX_DOCUMENTS)
        assertThat(LibraryRules.quota(0, LibraryRules.MAX_TOTAL_BYTES - 10, 10))
            .isEqualTo(LibraryRules.Quota.OK)
        assertThat(LibraryRules.quota(0, LibraryRules.MAX_TOTAL_BYTES - 10, 11))
            .isEqualTo(LibraryRules.Quota.MAX_BYTES)
        assertThat(LibraryRules.quotaMessage(LibraryRules.Quota.MAX_DOCUMENTS))
            .isEqualTo("资料架已满（500 份），请先删除部分资料")
        assertThat(LibraryRules.quotaMessage(LibraryRules.Quota.MAX_BYTES))
            .isEqualTo("资料架已满（1GB），请先删除部分资料")
        assertThat(LibraryRules.quotaMessage(LibraryRules.Quota.OK)).isNull()
    }

    @Test
    fun backupEntryUsesLibraryIdAndSanitizedExtension() {
        assertThat(LibraryRules.backupEntry("doc-1", "pdf")).isEqualTo("library/doc-1/original.pdf")
        assertThat(LibraryRules.backupEntry("doc-1", ".PDF")).isEqualTo("library/doc-1/original.pdf")
        assertThat(LibraryRules.backupEntry("doc-1", "")).isEqualTo("library/doc-1/original.bin")
        assertThat(LibraryRules.isLibraryEntry("library/doc-1/original.pdf")).isTrue()
        assertThat(LibraryRules.isLibraryEntry("attachments/doc-1/local")).isFalse()
        assertThat(LibraryRules.isLibraryEntry("library/../secret")).isFalse()
    }

    @Test
    fun safeSourceUrlNormalizesAndRejectsInvalidValues() {
        assertThat(LibraryRules.safeSourceUrl("https://example.com/a#frag"))
            .isEqualTo("https://example.com/a")
        assertThat(LibraryRules.safeSourceUrl("  https://example.com/a?q=1  "))
            .isEqualTo("https://example.com/a?q=1")
        assertThat(LibraryRules.safeSourceUrl("http://example.com/a"))
            .isEqualTo("http://example.com/a")
        assertThat(LibraryRules.safeSourceUrl("https://user:pass@example.com/a")).isNull()
        assertThat(LibraryRules.safeSourceUrl("javascript:alert(1)")).isNull()
        assertThat(LibraryRules.safeSourceUrl("not a url")).isNull()
        assertThat(LibraryRules.safeSourceUrl("https://example.com/" + "a".repeat(3_000))).isNull()
        assertThat(LibraryRules.safeSourceUrl(null)).isNull()
        assertThat(LibraryRules.safeSourceUrl("   ")).isNull()
    }

    @Test
    fun sourceHostReturnsDomainOrNull() {
        assertThat(LibraryRules.sourceHost("https://example.com/a/b")).isEqualTo("example.com")
        assertThat(LibraryRules.sourceHost("https://sub.example.com:8443/a"))
            .isEqualTo("sub.example.com")
        assertThat(LibraryRules.sourceHost("javascript:alert(1)")).isNull()
        assertThat(LibraryRules.sourceHost(null)).isNull()
    }

    @Test
    fun duplicateDetectionComparesContentHashOnly() {
        val hash = LibraryRules.sha256("同一份文件".toByteArray())
        assertThat(LibraryRules.isDuplicate(hash, null)).isFalse()
        assertThat(LibraryRules.isDuplicate(hash, hash)).isTrue()
        assertThat(LibraryRules.isDuplicate(hash, hash.uppercase())).isTrue()
        assertThat(LibraryRules.isDuplicate(hash, LibraryRules.sha256("另一份".toByteArray())))
            .isFalse()
    }

    @Test
    fun displayNameStripsExtensionAndTruncatesTo120Characters() {
        assertThat(LibraryRules.defaultDisplayName("论文 2024.pdf")).isEqualTo("论文 2024")
        assertThat(LibraryRules.defaultDisplayName("无扩展名")).isEqualTo("无扩展名")
        assertThat(LibraryRules.defaultDisplayName(".hidden")).isEqualTo(".hidden")
        assertThat(LibraryRules.defaultDisplayName("".trim())).isEqualTo("未命名资料")

        val longName = "长".repeat(200) + ".pdf"
        assertThat(LibraryRules.truncateDisplayName(LibraryRules.defaultDisplayName(longName)))
            .hasLength(LibraryRules.MAX_DISPLAY_NAME_CHARS)
        assertThat(LibraryRules.truncateDisplayName("  ")).isEqualTo("未命名资料")
        assertThat(LibraryRules.isValidDisplayName("a")).isTrue()
        assertThat(LibraryRules.isValidDisplayName("a".repeat(120))).isTrue()
        assertThat(LibraryRules.isValidDisplayName("a".repeat(121))).isFalse()
        assertThat(LibraryRules.isValidDisplayName("   ")).isFalse()
    }

    @Test
    fun formatOfRecognizesOnlySupportedDocuments() {
        assertThat(LibraryRules.formatOf("a.pdf")).isEqualTo("pdf")
        assertThat(LibraryRules.formatOf("a.DOCX")).isEqualTo("docx")
        assertThat(LibraryRules.formatOf("a.markdown")).isEqualTo("md")
        assertThat(LibraryRules.formatOf("a.md")).isEqualTo("md")
        assertThat(LibraryRules.formatOf("a.csv")).isEqualTo("csv")
        assertThat(LibraryRules.formatOf("a.xlsx")).isEqualTo("xlsx")
        assertThat(LibraryRules.formatOf("a.pptx")).isEqualTo("pptx")
        assertThat(LibraryRules.formatOf("a.png")).isNull()
        assertThat(LibraryRules.formatOf("a")).isNull()
        // 没有扩展名时按 MIME 兜底
        assertThat(LibraryRules.formatOf("a", "text/plain")).isEqualTo("txt")
        assertThat(LibraryRules.formatOf("a", "application/pdf")).isEqualTo("pdf")
        assertThat(LibraryRules.mimeTypeOf("docx"))
            .isEqualTo(com.paperchat.data.attachments.AttachmentMimeTypes.DOCX)
        assertThat(LibraryRules.badge("pdf")).isEqualTo("PDF")
        assertThat(LibraryRules.SUPPORTED_FORMATS)
            .containsExactly("pdf", "docx", "txt", "md", "csv", "xlsx", "pptx")
            .inOrder()
    }

    @Test
    fun likePatternEscapesWildcards() {
        assertThat(LibraryRules.likePattern("论文")).isEqualTo("%论文%")
        assertThat(LibraryRules.likePattern("50%_a\\b")).isEqualTo("%50\\%\\_a\\\\b%")
    }

    @Test
    fun maxFileBytesIsTwentyMegabytes() {
        assertThat(LibraryRules.MAX_FILE_BYTES).isEqualTo(20L * 1024 * 1024)
        assertThat(LibraryRules.MAX_IMPORT_FILES).isEqualTo(10)
        assertThat(File("/tmp/not-exists").length()).isEqualTo(0)
    }
}
