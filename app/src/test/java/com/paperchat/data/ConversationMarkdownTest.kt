package com.paperchat.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationMarkdownTest {

    private val conversation = ConversationEntity(
        id = "conversation",
        title = "论文精读",
        createdAt = 1_000,
        updatedAt = 2_000,
    )

    @Test
    fun includesTitleMessagesAndCitations() {
        val messages = listOf(
            MessageEntity(
                id = "user",
                conversationId = conversation.id,
                role = MessageRole.USER,
                content = "这篇论文讲了什么？",
                createdAt = 1_000,
            ),
            MessageEntity(
                id = "assistant",
                conversationId = conversation.id,
                role = MessageRole.ASSISTANT,
                content = "它提出了一个新的检索方法。[1]",
                createdAt = 2_000,
            ),
        )
        val citations = listOf(
            CitationEntity(
                id = "citation",
                messageId = "assistant",
                idx = 1,
                title = "论文首页",
                url = "https://example.com/paper",
                domain = "example.com",
                snippet = "摘要",
                provider = "deepseek",
            ),
        )

        val export = ConversationMarkdown.build(
            conversation = conversation,
            messages = messages,
            citations = citations,
            exportedAt = 0,
        )

        assertEquals("论文精读.md", export.fileName)
        assertTrue(export.markdown.contains("# 论文精读"))
        assertTrue(export.markdown.contains("## 用户"))
        assertTrue(export.markdown.contains("## 助手"))
        assertTrue(export.markdown.contains("它提出了一个新的检索方法。[1]"))
        assertTrue(export.markdown.contains("[论文首页](https://example.com/paper)"))
    }

    @Test
    fun includesAnsweredClarificationRecordsUnderUserMessage() {
        val messages = listOf(
            MessageEntity(
                id = "user",
                conversationId = conversation.id,
                role = MessageRole.USER,
                content = "帮我做个训练计划",
                createdAt = 1_000,
            ),
            MessageEntity(
                id = "assistant",
                conversationId = conversation.id,
                role = MessageRole.ASSISTANT,
                content = "按你的增肌目标安排。",
                createdAt = 2_000,
            ),
        )
        val clarifications = listOf(
            ClarificationEntity(
                id = "cl1",
                conversationId = conversation.id,
                messageId = "user",
                sourceText = "帮我做个训练计划",
                questionsJson = "[]",
                answersJson = "{}",
                answersText = "训练目标？ —— 增肌\n膝盖状态？ —— 医生有限制",
                status = "ANSWERED",
                createdAt = 3,
                updatedAt = 3,
            ),
            ClarificationEntity(
                id = "cl2",
                conversationId = conversation.id,
                messageId = "user",
                sourceText = "跳过",
                questionsJson = "[]",
                status = "SKIPPED",
                createdAt = 4,
                updatedAt = 4,
            ),
        )

        val export = ConversationMarkdown.build(
            conversation = conversation,
            messages = messages,
            citations = emptyList(),
            clarifications = clarifications,
            exportedAt = 0,
        )

        assertTrue(export.markdown.contains("> **澄清记录**"))
        assertTrue(export.markdown.contains("> 训练目标？ —— 增肌"))
        assertTrue(export.markdown.contains("> 膝盖状态？ —— 医生有限制"))
        assertFalse(export.markdown.contains("跳过"))
    }

    @Test
    fun includesAttachmentLinksAndKeepsAttachmentOnlyMessages() {
        val messages = listOf(
            MessageEntity(
                id = "user",
                conversationId = conversation.id,
                role = MessageRole.USER,
                content = "",
                createdAt = 1_000,
            ),
            MessageEntity(
                id = "assistant",
                conversationId = conversation.id,
                role = MessageRole.ASSISTANT,
                content = "图片和文档都收到了。",
                createdAt = 2_000,
            ),
        )
        val attachments = listOf(
            AttachmentEntity(
                id = "image",
                messageId = "user",
                kind = AttachmentKind.IMAGE,
                fileName = "照片.jpg",
                mimeType = "image/jpeg",
                sizeBytes = 10,
                localPath = "/tmp/photo.jpg",
                createdAt = 1_000,
            ),
            AttachmentEntity(
                id = "document",
                messageId = "assistant",
                kind = AttachmentKind.DOCUMENT,
                fileName = "论文.pdf",
                mimeType = "application/pdf",
                sizeBytes = 20,
                localPath = "/tmp/paper.pdf",
                createdAt = 2_000,
            ),
        )

        val export = ConversationMarkdown.build(
            conversation = conversation,
            messages = messages,
            citations = emptyList(),
            attachments = attachments,
            attachmentEntries = mapOf(
                "image" to "attachments/001-照片.jpg",
                "document" to "attachments/002-论文.pdf",
            ),
            exportedAt = 0,
        )

        assertTrue(export.markdown.contains("## 用户"))
        assertTrue(export.markdown.contains("**附件**"))
        assertTrue(export.markdown.contains("![照片.jpg](attachments/001-照片.jpg)"))
        assertTrue(export.markdown.contains("- [论文.pdf](attachments/002-论文.pdf)"))
    }

    @Test
    fun skipsEmptyPlaceholderMessages() {
        val messages = listOf(
            MessageEntity(
                id = "empty",
                conversationId = conversation.id,
                role = MessageRole.ASSISTANT,
                content = "   ",
                status = MessageStatus.STOPPED,
                createdAt = 1_000,
            ),
        )

        val export = ConversationMarkdown.build(
            conversation = conversation,
            messages = messages,
            citations = emptyList(),
            exportedAt = 0,
        )

        assertFalse(export.markdown.contains("## 助手"))
    }

    @Test
    fun rendersMapFenceAsReadablePlaceLines() {
        val messages = listOf(
            MessageEntity(
                id = "assistant",
                conversationId = conversation.id,
                role = MessageRole.ASSISTANT,
                content = "推荐两个地方：\n\n" +
                    "```map\n" +
                    "[{\"name\": \"西湖\", \"address\": \"杭州西湖区\"}, {\"name\": \"灵隐寺\"}]\n" +
                    "```",
                createdAt = 2_000,
            ),
        )

        val export = ConversationMarkdown.build(
            conversation = conversation,
            messages = messages,
            citations = emptyList(),
            exportedAt = 0,
        )

        assertTrue(export.markdown.contains("推荐两个地方："))
        assertTrue(export.markdown.contains("西湖 · 杭州西湖区"))
        assertTrue(export.markdown.contains("灵隐寺"))
        assertFalse(export.markdown.contains("```map"))
    }

    @Test
    fun appendsMapImagesForPlaceAndRouteCitations() {
        val messages = listOf(
            MessageEntity(
                id = "assistant",
                conversationId = conversation.id,
                role = MessageRole.ASSISTANT,
                content = "推荐西湖，路线如下。",
                createdAt = 2_000,
            ),
        )
        val citations = listOf(
            CitationEntity(
                id = "place",
                messageId = "assistant",
                idx = 1,
                title = "西湖",
                url = "https://uri.amap.com/marker?position=120.14,30.25",
                domain = null,
                snippet = null,
                provider = "amap",
                kind = CitationKind.PLACE,
                latitude = 30.25,
                longitude = 120.14,
                address = "西湖区龙井路",
                distanceMeters = 1_200,
            ),
            CitationEntity(
                id = "route",
                messageId = "assistant",
                idx = 2,
                title = "西湖 → 灵隐寺",
                url = "https://uri.amap.com/navigation?from=120.14,30.25&to=120.1,30.24",
                domain = null,
                snippet = "12.3 km · 26 分钟",
                provider = "amap",
                kind = CitationKind.ROUTE,
                routeJson = "{}",
            ),
        )

        val withImages = ConversationMarkdown.build(
            conversation = conversation,
            messages = messages,
            citations = citations,
            mapImageEntries = mapOf(
                "place" to "maps/001-西湖.jpg",
                "route" to "maps/002-西湖_灵隐寺.jpg",
            ),
            exportedAt = 0,
        )

        assertTrue(
            withImages.markdown.contains(
                "1. [西湖](https://uri.amap.com/marker?position=120.14,30.25) · 西湖区龙井路 · 距离 1.2 km",
            ),
        )
        assertTrue(withImages.markdown.contains("![西湖](maps/001-西湖.jpg)"))
        assertTrue(withImages.markdown.contains("![西湖 → 灵隐寺](maps/002-西湖_灵隐寺.jpg)"))
        // 图片只引用 zip 内相对路径，Markdown 里不出现 Web Key
        assertFalse(withImages.markdown.contains("key="))
    }

    @Test
    fun keepsPlainTextCitationsWhenNoMapImageEntry() {
        val messages = listOf(
            MessageEntity(
                id = "assistant",
                conversationId = conversation.id,
                role = MessageRole.ASSISTANT,
                content = "推荐西湖。",
                createdAt = 2_000,
            ),
        )
        val citations = listOf(
            CitationEntity(
                id = "place",
                messageId = "assistant",
                idx = 1,
                title = "西湖",
                url = "https://uri.amap.com/marker?position=120.14,30.25",
                domain = null,
                snippet = null,
                provider = "amap",
                kind = CitationKind.PLACE,
                latitude = 30.25,
                longitude = 120.14,
            ),
            CitationEntity(
                id = "route",
                messageId = "assistant",
                idx = 2,
                title = "西湖 → 灵隐寺",
                url = "https://uri.amap.com/navigation?from=120.14,30.25&to=120.1,30.24",
                domain = null,
                snippet = "12.3 km · 26 分钟",
                provider = "amap",
                kind = CitationKind.ROUTE,
                routeJson = "{}",
            ),
        )

        val export = ConversationMarkdown.build(
            conversation = conversation,
            messages = messages,
            citations = citations,
            exportedAt = 0,
        )

        assertTrue(export.markdown.contains("[西湖](https://uri.amap.com/marker?position=120.14,30.25)"))
        assertTrue(export.markdown.contains("2. 西湖 → 灵隐寺（高德地图 · 12.3 km · 26 分钟）"))
        assertFalse(export.markdown.contains("!["))
        assertFalse(export.markdown.contains("maps/"))
    }

    @Test
    fun sanitizesFileName() {
        assertEquals("a_b_c_d.md", ConversationMarkdown.fileName("a/b:c*d"))
        assertEquals("PaperChat.md", ConversationMarkdown.fileName("   "))
        assertEquals(63, ConversationMarkdown.fileName("长".repeat(100)).length)
    }
}
