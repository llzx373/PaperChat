package com.paperchat.feature.chat

import com.google.common.truth.Truth.assertThat
import com.paperchat.data.MessageEntity
import com.paperchat.data.MessageRole
import com.paperchat.ui.markdown.MdBlock
import com.paperchat.ui.markdown.MdInline
import com.paperchat.ui.markdown.MdListItem
import org.junit.Test

/**
 * R-03 纯逻辑单测：查询归一化、消息级匹配、结果顺序、标题展平与目录准入。
 */
class ConversationFindTest {

    private fun message(
        id: String,
        content: String,
        role: String = MessageRole.ASSISTANT,
        reasoning: String = "",
        error: String? = null,
    ) = MessageEntity(
        id = id,
        conversationId = "conversation",
        role = role,
        content = content,
        reasoning = reasoning,
        createdAt = 0L,
        error = error,
    )

    private fun heading(level: Int, text: String) =
        MdBlock.Heading(level, listOf(MdInline.Text(text)))

    private fun target(id: String, content: String) = FindTarget(id, content)

    // ---- 查询归一化 ----

    @Test
    fun normalizeTrimsAndCollapsesWhitespace() {
        assertThat(normalizeFindQuery("  Room   Note \n")).isEqualTo("room note")
    }

    @Test
    fun normalizeHandlesFullWidthSpace() {
        assertThat(normalizeFindQuery("为什么\u3000选择   Room")).isEqualTo("为什么 选择 room")
    }

    @Test
    fun normalizeIsCaseInsensitive() {
        assertThat(normalizeFindQuery("ROOM")).isEqualTo("room")
        assertThat(normalizeFindQuery("Room")).isEqualTo(normalizeFindQuery("rOOM"))
    }

    @Test
    fun blankQueryNormalizesToEmpty() {
        assertThat(normalizeFindQuery("")).isEmpty()
        assertThat(normalizeFindQuery("   \n\t")).isEmpty()
    }

    @Test
    fun clampQueryKeepsAtMost128Chars() {
        val long = "a".repeat(200)
        assertThat(clampFindQuery(long)).hasLength(FIND_QUERY_MAX_LENGTH)
        assertThat(clampFindQuery("短查询")).isEqualTo("短查询")
    }

    @Test
    fun clampQueryDoesNotSplitSurrogatePair() {
        val emoji = "\uD83D\uDE00" // 😀，两个 UTF-16 单元
        val raw = "a".repeat(FIND_QUERY_MAX_LENGTH - 1) + emoji
        val clamped = clampFindQuery(raw)
        assertThat(clamped).hasLength(FIND_QUERY_MAX_LENGTH - 1)
        assertThat(clamped.last().isHighSurrogate()).isFalse()
    }

    // ---- 匹配范围与结果 ----

    @Test
    fun targetsExcludeStreamingMessage() {
        val targets = findTargets(
            messages = listOf(
                message("m1", "第一个问题", role = MessageRole.USER),
                message("m2", "正在写的回答"),
            ),
            streamingMessageId = "m2",
        )
        assertThat(targets.map { it.messageId }).containsExactly("m1")
    }

    @Test
    fun targetsExcludeBlankContent() {
        val targets = findTargets(
            messages = listOf(message("m1", "   "), message("m2", "有内容")),
            streamingMessageId = null,
        )
        assertThat(targets.map { it.messageId }).containsExactly("m2")
    }

    @Test
    fun matchesAreCaseInsensitive() {
        val hits = findMessageHits(
            listOf(target("m1", "为什么选择 Room 而不是其它数据库")),
            "room",
        )
        assertThat(hits.map { it.messageId }).containsExactly("m1")
    }

    @Test
    fun queryWhitespaceCollapseAppliesToContentToo() {
        val hits = findMessageHits(
            listOf(target("m1", "Room\n\n   Note 是本地数据库")),
            "room note",
        )
        assertThat(hits.map { it.messageId }).containsExactly("m1")
    }

    @Test
    fun chineseAndCodeBlockTextMatch() {
        val content = "解释如下：\n\n```kotlin\nval room = Room.databaseBuilder()\n```\n\n以上就是原因。"
        assertThat(findMessageHits(listOf(target("m1", content)), "原因")).hasSize(1)
        assertThat(findMessageHits(listOf(target("m1", content)), "databaseBuilder")).hasSize(1)
    }

    @Test
    fun sameMessageCountsOnce() {
        val hits = findMessageHits(
            listOf(target("m1", "Room 与 Room 都是 Room")),
            "room",
        )
        assertThat(hits).hasSize(1)
        assertThat(hits.single().occurrences).isEqualTo(3)
    }

    @Test
    fun hitsFollowMessageOrderNotRelevance() {
        val hits = findMessageHits(
            listOf(
                target("m1", "只提到一次 room"),
                target("m2", "room room room"),
                target("m3", "无关内容"),
                target("m4", "ROOM 再次出现"),
            ),
            "Room",
        )
        assertThat(hits.map { it.messageId }).containsExactly("m1", "m2", "m4").inOrder()
    }

    @Test
    fun blankQueryHasNoHits() {
        assertThat(findMessageHits(listOf(target("m1", "Room")), "  ")).isEmpty()
    }

    @Test
    fun nextIndexWrapsToFirst() {
        assertThat(nextFindIndex(0, 3)).isEqualTo(1)
        assertThat(nextFindIndex(1, 3)).isEqualTo(2)
        assertThat(nextFindIndex(2, 3)).isEqualTo(0)
        assertThat(nextFindIndex(0, 0)).isEqualTo(0)
    }

    @Test
    fun previousIndexWrapsToLast() {
        assertThat(previousFindIndex(0, 3)).isEqualTo(2)
        assertThat(previousFindIndex(1, 3)).isEqualTo(0)
        assertThat(previousFindIndex(2, 3)).isEqualTo(1)
        assertThat(previousFindIndex(0, 0)).isEqualTo(0)
    }

    // ---- 标题展平 ----

    @Test
    fun flattenInlineTextCoversEveryInlineKind() {
        val inlines = listOf(
            MdInline.Text("实现 "),
            MdInline.Code("Room"),
            MdInline.Text(" 与 "),
            MdInline.Link("https://example.com", listOf(MdInline.Text("链接文本"))),
            MdInline.Citation(3),
            MdInline.Text(" 公式 "),
            MdInline.Math("x^2"),
            MdInline.Break(hard = false),
            MdInline.Text("结束"),
            MdInline.Styled(listOf(MdInline.Text("（强调）")), bold = true),
        )
        assertThat(flattenInlineText(inlines))
            .isEqualTo("实现 Room 与 链接文本[3] 公式 x^2 结束（强调）")
    }

    @Test
    fun headingTitleIsCollapsedAndTruncated() {
        val long = "标".repeat(60)
        val entry = outlineEntries(listOf(heading(2, "  $long  "))).single()
        assertThat(entry.title).hasLength(OUTLINE_TITLE_MAX_LENGTH)
        assertThat(entry.title.endsWith("…")).isTrue()
        assertThat(entry.fullTitle).isEqualTo(long)
    }

    @Test
    fun shortHeadingTitleIsKeptAsIs() {
        assertThat(outlineHeadingTitle(listOf(MdInline.Text("实现步骤")))).isEqualTo("实现步骤")
    }

    // ---- 目录提取 ----

    @Test
    fun outlineKeepsOnlyTopLevelHeadingsWithinH1ToH3() {
        val blocks = listOf(
            heading(1, "一级"),
            MdBlock.Paragraph(listOf(MdInline.Text("正文"))),
            heading(2, "二级"),
            heading(4, "四级不进目录"),
            heading(3, "三级"),
        )
        val entries = outlineEntries(blocks)
        assertThat(entries.map { it.level }).containsExactly(1, 2, 3).inOrder()
        assertThat(entries.map { it.blockIndex }).containsExactly(0, 2, 4).inOrder()
    }

    @Test
    fun nestedHeadingsInsideQuoteOrListAreIgnored() {
        val blocks = listOf(
            heading(1, "顶层"),
            MdBlock.Quote(listOf(heading(2, "引用里的标题"))),
            MdBlock.BulletList(
                listOf(MdListItem(checked = null, blocks = listOf(heading(2, "列表里的标题")))),
            ),
            heading(2, "顶层二"),
            heading(3, "顶层三"),
        )
        val entries = outlineEntries(blocks)
        assertThat(entries.map { it.fullTitle })
            .containsExactly("顶层", "顶层二", "顶层三")
            .inOrder()
    }

    @Test
    fun outlineRequiresLongEnoughContent() {
        val blocks = listOf(heading(1, "一"), heading(2, "二"), heading(3, "三"))
        assertThat(messageOutline(OUTLINE_MIN_CONTENT_LENGTH - 1, blocks)).isNull()
        assertThat(messageOutline(OUTLINE_MIN_CONTENT_LENGTH, blocks)).isNotNull()
    }

    @Test
    fun outlineRequiresThreeHeadings() {
        val blocks = listOf(heading(1, "一"), heading(2, "二"))
        assertThat(messageOutline(2_000, blocks)).isNull()
    }

    @Test
    fun outlineCapsAtTwentyAndReportsTheRest() {
        val blocks = (1..25).map { heading(2, "标题 $it") }
        val outline = messageOutline(2_000, blocks)
        assertThat(outline).isNotNull()
        requireNotNull(outline)
        assertThat(outline.entries).hasSize(OUTLINE_MAX_ITEMS)
        assertThat(outline.totalCount).isEqualTo(25)
        assertThat(outline.hiddenCount).isEqualTo(5)
    }

    @Test
    fun outlineUnderTheCapHasNoHiddenCount() {
        val blocks = (1..3).map { heading(2, "标题 $it") }
        val outline = messageOutline(2_000, blocks)
        requireNotNull(outline)
        assertThat(outline.hiddenCount).isEqualTo(0)
    }

    @Test
    fun outlineIndentFollowsHeadingLevel() {
        assertThat(outlineIndentDp(1)).isEqualTo(0)
        assertThat(outlineIndentDp(2)).isEqualTo(12)
        assertThat(outlineIndentDp(3)).isEqualTo(24)
    }

    @Test
    fun emptyHeadingIsSkipped() {
        val blocks = listOf(
            MdBlock.Heading(1, listOf(MdInline.Break(hard = true))),
            heading(2, "有标题"),
            heading(3, "另一个"),
            heading(2, "第三个"),
        )
        val outline = messageOutline(2_000, blocks)
        requireNotNull(outline)
        assertThat(outline.entries.map { it.fullTitle })
            .containsExactly("有标题", "另一个", "第三个")
            .inOrder()
    }
}
