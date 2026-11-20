package com.paperchat.feature.chat

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.data.library.LibrarySaveResult
import com.paperchat.data.reader.ReaderArticle
import com.paperchat.data.reader.ReaderArticleAttachResult
import com.paperchat.data.reader.ReaderMethod
import com.paperchat.data.reader.ReaderPage
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R-07：来源阅读页的加载 / 成功 / 失败 / 缓存标记 / 在浏览器打开 / 复制链接。
 *
 * 只验证纯状态视图 [ReaderScreen]，不触网；抓取路径由 JVM 的 MockWebServer 测试覆盖。
 */
@RunWith(AndroidJUnit4::class)
class ReaderPageTest {

    @get:Rule
    val compose = createComposeRule()

    private val page = ReaderPage(
        url = "https://example.com/post",
        title = "来源标题",
        domain = "example.com",
        text = "第一段正文。\n第二段正文。",
        fetchedAt = 1_700_000_000_000L,
        method = ReaderMethod.DEEPSEEK,
        truncated = false,
    )

    private class FakeUriHandler : UriHandler {
        var opened: String? = null

        override fun openUri(uri: String) {
            opened = uri
        }
    }

    private fun content(
        state: ReaderUiState,
        uriHandler: UriHandler = FakeUriHandler(),
        hasConversation: Boolean = true,
        attachmentsAllowed: Boolean = true,
        onAskArticle: (ReaderArticle, (ReaderArticleAttachResult) -> Unit) -> Unit = { _, _ -> },
        onSaveArticle: (ReaderArticle, (LibrarySaveResult) -> Unit) -> Unit = { _, _ -> },
        onRetry: () -> Unit = {},
        onRefresh: () -> Unit = {},
        onNotice: (String) -> Unit = {},
    ) {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                    ReaderScreen(
                        state = state,
                        hasConversation = hasConversation,
                        attachmentsAllowed = attachmentsAllowed,
                        onAskArticle = onAskArticle,
                        onSaveArticle = onSaveArticle,
                        onBack = {},
                        onRetry = onRetry,
                        onRefresh = onRefresh,
                        onNotice = onNotice,
                    )
                }
            }
        }
    }

    @Test
    fun showsLoadingPlaceholder() {
        content(ReaderUiState(url = page.url, title = "来源标题", status = ReaderStatus.Loading))

        compose.onNodeWithText("正在读取…").assertIsDisplayed()
        compose.onNodeWithTag("reader-loading").assertExists()
        compose.onNodeWithTag("reader-content").assertDoesNotExist()
    }

    @Test
    fun showsTitleDomainAndBodyOnSuccess() {
        content(
            ReaderUiState(
                url = page.url,
                title = "来源标题",
                domain = "example.com",
                status = ReaderStatus.Content(page = page, fromCache = false, stale = false),
            ),
        )

        compose.onNodeWithTag("reader-title").assertExists()
        compose.onNodeWithText("example.com").assertIsDisplayed()
        compose.onNodeWithText("刚刚读取", substring = true).assertIsDisplayed()
        compose.onNodeWithText("第一段正文。").assertIsDisplayed()
        compose.onNodeWithText("第二段正文。").assertIsDisplayed()
        compose.onNodeWithTag("reader-cache-badge").assertDoesNotExist()
    }

    @Test
    fun showsCacheBadgeAndStampForCachedContent() {
        content(
            ReaderUiState(
                url = page.url,
                title = "来源标题",
                domain = "example.com",
                status = ReaderStatus.Content(page = page, fromCache = true, stale = false),
            ),
        )

        compose.onNodeWithTag("reader-cache-badge").assertExists()
        compose.onNodeWithText("缓存").assertIsDisplayed()
        compose.onNodeWithText("缓存于", substring = true).assertIsDisplayed()
    }

    @Test
    fun marksExpiredCache() {
        content(
            ReaderUiState(
                url = page.url,
                title = "来源标题",
                domain = "example.com",
                status = ReaderStatus.Content(page = page, fromCache = true, stale = true),
            ),
        )

        compose.onNodeWithText("缓存已过期").assertIsDisplayed()
    }

    @Test
    fun showsFailureReasonAndRetries() {
        var retried = 0
        content(
            state = ReaderUiState(
                url = page.url,
                title = "来源标题",
                domain = "example.com",
                status = ReaderStatus.Error("HTTP 404"),
            ),
            onRetry = { retried++ },
        )

        compose.onNodeWithText("无法读取这个页面").assertIsDisplayed()
        compose.onNodeWithText("HTTP 404").assertIsDisplayed()
        compose.onNodeWithText("重试").performClick()

        assertThat(retried).isEqualTo(1)
    }

    @Test
    fun opensLinkInBrowser() {
        val handler = FakeUriHandler()
        content(
            state = ReaderUiState(
                url = page.url,
                title = "来源标题",
                domain = "example.com",
                status = ReaderStatus.Content(page = page, fromCache = false, stale = false),
            ),
            uriHandler = handler,
        )

        compose.onNodeWithContentDescription("在浏览器打开").performClick()

        assertThat(handler.opened).isEqualTo(page.url)
    }

    @Test
    fun copiesLinkFromMoreMenu() {
        var notice: String? = null
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                CompositionLocalProvider(LocalUriHandler provides FakeUriHandler()) {
                    ReaderScreen(
                        state = ReaderUiState(
                            url = page.url,
                            title = "来源标题",
                            domain = "example.com",
                            status = ReaderStatus.Content(page, fromCache = false, stale = false),
                        ),
                        onBack = {},
                        onRetry = {},
                        onRefresh = {},
                        onNotice = { notice = it },
                    )
                }
            }
        }

        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("复制链接").performClick()

        assertThat(notice).isEqualTo("已复制链接")
    }

    @Test
    fun refreshIsOfferedFromMoreMenu() {
        var refreshed = 0
        content(
            state = ReaderUiState(
                url = page.url,
                title = "来源标题",
                domain = "example.com",
                status = ReaderStatus.Content(page, fromCache = true, stale = false),
            ),
            onRefresh = { refreshed++ },
        )

        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("刷新").performClick()

        assertThat(refreshed).isEqualTo(1)
    }

    @Test
    fun showsTruncationNotice() {
        content(
            ReaderUiState(
                url = page.url,
                title = "来源标题",
                domain = "example.com",
                status = ReaderStatus.Content(
                    page = page.copy(truncated = true),
                    fromCache = false,
                    stale = false,
                ),
            ),
        )

        compose.onNodeWithTag("reader-truncated").assertExists()
        compose.onNodeWithText("内容过长，已截断").assertIsDisplayed()
    }

    @Test
    fun showsInlineNotice() {
        content(
            ReaderUiState(
                url = page.url,
                title = "来源标题",
                domain = "example.com",
                status = ReaderStatus.Content(page, fromCache = false, stale = false),
                notice = "将联网读取该页面",
            ),
        )

        compose.onNodeWithText("将联网读取该页面").assertIsDisplayed()
    }

    @Test
    fun askWholeArticleSendsCurrentPage() {
        var captured: ReaderArticle? = null
        content(
            ReaderUiState(
                url = page.url,
                title = "来源标题",
                domain = "example.com",
                status = ReaderStatus.Content(page, fromCache = false, stale = false),
            ),
            onAskArticle = { article, onResult ->
                captured = article
                onResult(ReaderArticleAttachResult.Added)
            },
        )

        compose.onNodeWithText("问整篇").performClick()

        assertThat(captured).isNotNull()
        assertThat(captured?.url).isEqualTo(page.url)
        assertThat(captured?.title).isEqualTo("来源标题")
        assertThat(captured?.text).isEqualTo(page.text)
        assertThat(captured?.truncated).isFalse()
    }

    @Test
    fun hidesAskWholeArticleWhenAttachmentsDisabled() {
        content(
            ReaderUiState(
                url = page.url,
                title = "来源标题",
                domain = "example.com",
                status = ReaderStatus.Content(page, fromCache = false, stale = false),
            ),
            attachmentsAllowed = false,
        )

        compose.onNodeWithTag("reader-actions").assertExists()
        compose.onNodeWithText("问整篇").assertDoesNotExist()
        compose.onNodeWithText("存入资料架").assertIsDisplayed()
    }

    @Test
    fun saveArticleSendsCurrentPageAndShowsFailure() {
        var captured: ReaderArticle? = null
        var notice: String? = null
        content(
            ReaderUiState(
                url = page.url,
                title = "来源标题",
                domain = "example.com",
                status = ReaderStatus.Content(page, fromCache = false, stale = false),
            ),
            onSaveArticle = { article, onResult ->
                captured = article
                onResult(LibrarySaveResult.Failed("保存资料失败"))
            },
            onNotice = { notice = it },
        )

        compose.onNodeWithText("存入资料架").performClick()

        assertThat(captured?.url).isEqualTo(page.url)
        assertThat(captured?.text).isEqualTo(page.text)
        assertThat(notice).isEqualTo("保存资料失败")
    }

    @Test
    fun showsConversationHintWhenAskingWithoutConversation() {
        content(
            ReaderUiState(
                url = page.url,
                title = "来源标题",
                domain = "example.com",
                status = ReaderStatus.Content(page, fromCache = false, stale = false),
            ),
            hasConversation = false,
        )

        compose.onNodeWithText("问整篇").assertIsDisplayed()
        compose.onNodeWithText("请先打开一个会话").assertIsDisplayed()
    }

    @Test
    fun showsAskWholeArticleFailure() {
        var notice: String? = null
        content(
            ReaderUiState(
                url = page.url,
                title = "来源标题",
                domain = "example.com",
                status = ReaderStatus.Content(page, fromCache = false, stale = false),
            ),
            onAskArticle = { _, onResult ->
                onResult(ReaderArticleAttachResult.Failed("整篇文章加入失败"))
            },
            onNotice = { notice = it },
        )

        compose.onNodeWithText("问整篇").performClick()

        assertThat(notice).isEqualTo("整篇文章加入失败")
    }
}
