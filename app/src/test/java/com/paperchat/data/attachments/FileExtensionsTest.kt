package com.paperchat.data.attachments

import org.junit.Assert.assertThrows
import org.junit.Test

class FileExtensionsTest {
    @Test
    fun acceptsUuidLikeSegments() {
        FileExtensions.requireSafePathSegment("4c8c3b6e-9a51-4f1f-8c5e-2f6b9d0e1a2b")
        FileExtensions.requireSafePathSegment("library_doc-1.v2")
    }

    @Test
    fun rejectsTraversalAndSeparators() {
        listOf("", ".", "..", "../../shared_prefs/x", "a/b", "a\\b", "a:b", "a\nb").forEach { id ->
            assertThrows(IllegalArgumentException::class.java) {
                FileExtensions.requireSafePathSegment(id)
            }
        }
    }
}
