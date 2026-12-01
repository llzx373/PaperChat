package com.paperchat.feature.chat

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.paperchat.data.StorageUsage
import com.paperchat.data.settings.MotionScale
import com.paperchat.data.settings.PageTransitionStyle
import com.paperchat.data.settings.PaperTone
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsPageTest {

    @get:Rule
    val compose = createComposeRule()

    /** 设置页已瘦身为高频项 + 三个二级页入口，测试统一走这个构造器。 */
    private fun SetSettingsPage(
        initial: ChatSettings = ChatSettings(),
        onSave: (ChatSettings) -> Unit = {},
        onOpenGeneration: () -> Unit = {},
        onOpenContext: () -> Unit = {},
        onOpenProviders: () -> Unit = {},
        onOpenExperts: () -> Unit = {},
        onOpenSearchProviders: () -> Unit = {},
        onDismiss: () -> Unit = {},
    ) {
        compose.setContent {
            PaperChatTheme {
                SettingsPage(
                    initial = initial,
                    activeProvider = null,
                    activeModel = null,
                    storageUsage = StorageUsage(),
                    defaultExpertName = null,
                    onOpenProviders = onOpenProviders,
                    onOpenExperts = onOpenExperts,
                    onOpenGeneration = onOpenGeneration,
                    onOpenContext = onOpenContext,
                    onOpenSearchProviders = onOpenSearchProviders,
                    onDismiss = onDismiss,
                    onSave = onSave,
                )
            }
        }
    }

    @Test
    fun animationChoicesAreHiddenAndPaperBackgroundCanBeChanged() {
        var saved: ChatSettings? = null
        SetSettingsPage(
            initial = ChatSettings(
                motionScale = MotionScale.FULL,
                pageTransitionStyle = PageTransitionStyle.INK_BLUR,
            ),
            onSave = { saved = it },
        )

        compose.onNodeWithText("动效强度").assertDoesNotExist()
        compose.onNodeWithText("页面转场").assertDoesNotExist()
        compose.onNodeWithText("精简").assertDoesNotExist()
        compose.onNodeWithText("翻页").assertDoesNotExist()

        listOf("晨纸", "米纸", "冷纸", "横线纸", "方格纸", "点阵纸", "牛皮纸", "羊皮纸", "柠檬便签", "薄荷便签")
            .forEach { label -> compose.onNodeWithText(label).assertExists() }
        compose.onNodeWithText("点阵纸").performScrollTo().performClick().assertIsSelected()
        compose.waitUntil(timeoutMillis = 2_000) { saved?.paperTone == PaperTone.DOT_GRID }

        assertEquals(PaperTone.DOT_GRID, saved?.paperTone)
        assertEquals(MotionScale.REDUCED, saved?.motionScale)
        assertEquals(PageTransitionStyle.PAGE_COVER, saved?.pageTransitionStyle)
    }

    @Test
    fun chatButtonOpacityAndBackgroundBlurCanBeAdjusted() {
        var saved: ChatSettings? = null
        SetSettingsPage(
            initial = ChatSettings(chatBackgroundUri = "file:///tmp/background.jpg"),
            onSave = { saved = it },
        )

        compose.onNodeWithContentDescription("对话按钮不透明度")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(0.35f) }
        compose.onNodeWithContentDescription("对话背景模糊度")
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(18f) }
        compose.waitUntil(timeoutMillis = 2_000) {
            saved?.chatButtonOpacity == 0.35f && saved?.chatBackgroundBlur == 18f
        }

        compose.onNodeWithText("移除背景").performScrollTo().performClick()
        compose.waitUntil(timeoutMillis = 2_000) { saved?.chatBackgroundUri?.isEmpty() == true }
        assertEquals(0f, saved?.chatBackgroundBlur)
    }

    /** 压缩与澄清已迁到独立页，设置页只留入口行并把它转交给二级页。 */
    @Test
    fun contextEntryOpensSeparatePage() {
        var opened = 0
        SetSettingsPage(onOpenContext = { opened++ })

        compose.onNodeWithText("上下文与澄清").performScrollTo().performClick()
        assertEquals(1, opened)
    }

    @Test
    fun collapsedSectionsStayHiddenUntilToggled() {
        var openedAbout = 0
        SetSettingsPage()

        // 「关于」默认折叠：内容不参与组合。
        compose.onNodeWithText("隐私说明").assertDoesNotExist()
        compose.onNodeWithText("关于").performScrollTo().performClick()
        compose.onNodeWithText("隐私说明").performScrollTo().assertExists()
        assertEquals(0, openedAbout)
    }

    @Test
    fun aboutSectionExposesFeedbackDialog() {
        SetSettingsPage()

        compose.onNodeWithText("关于").performScrollTo().performClick()
        compose.onNodeWithText("反馈").performScrollTo().performClick()
        compose.onNodeWithText("打开 Issue").assertExists()
    }

    @Test
    fun generationEntryAndSearchEntryAreRouted() {
        var generation = 0
        var search = 0
        SetSettingsPage(
            onOpenGeneration = { generation++ },
            onOpenSearchProviders = { search++ },
        )

        compose.onNodeWithText("生成参数").performScrollTo().performClick()
        assertEquals(1, generation)

        // 「搜索服务」分区默认折叠，先展开分区，再点其中的导航行。
        compose.onNodeWithContentDescription("搜索服务").performScrollTo().performClick()
        compose.onAllNodesWithText("搜索服务").onLast().performScrollTo().performClick()
        assertEquals(1, search)
    }
}
