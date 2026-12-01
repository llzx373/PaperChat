package com.paperchat.ui.markdown

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 正文 `map` 围栏地点卡的点击落点（FR-MAP-08）。
 *
 * 只验证「点了会去哪」：上游提供地图入口时走全屏地图，没提供时退回高德网页，
 * 没有坐标时整张卡不可点。缩略图依赖网络，这里传空 Key 走「地图不可用」占位分支。
 *
 * 点击动作挂在卡片根节点上（内部 Text 不合并语义），因此用 [INLINE_PLACE_CARD_TAG] 定位。
 */
@RunWith(AndroidJUnit4::class)
class InlinePlaceCardTest {

    @get:Rule
    val compose = createComposeRule()

    private val located = MdPlace(
        name = "西湖",
        address = "杭州西湖区",
        latitude = 30.2509,
        longitude = 120.1446,
    )

    @Test
    fun cardOpensMapWhenOpenerProvided() {
        val opened = mutableListOf<MdPlace>()

        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                CompositionLocalProvider(LocalMarkdownPlaceOpener provides { opened += it }) {
                    InlinePlaceCard(place = located, apiKey = "")
                }
            }
        }

        compose.onNodeWithTag(INLINE_PLACE_CARD_TAG)
            .assertHasClickAction()
            .performClick()

        assertThat(opened).containsExactly(located)
    }

    @Test
    fun cardFallsBackToWebWithoutOpener() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                CompositionLocalProvider(LocalMarkdownPlaceOpener provides null) {
                    InlinePlaceCard(place = located, apiKey = "")
                }
            }
        }

        // 没有地图入口仍然可点，落点是 inlinePlaceUri 拼出的高德网页。
        compose.onNodeWithTag(INLINE_PLACE_CARD_TAG).assertHasClickAction()
        assertThat(inlinePlaceTarget(located, mapAvailable = false))
            .isInstanceOf(InlinePlaceTarget.Web::class.java)
    }

    @Test
    fun cardWithoutCoordinatesIsNotClickable() {
        compose.setContent {
            PaperChatTheme(motionScale = 0f) {
                CompositionLocalProvider(LocalMarkdownPlaceOpener provides { }) {
                    InlinePlaceCard(place = MdPlace(name = "西湖"), apiKey = "")
                }
            }
        }

        compose.onNodeWithTag(INLINE_PLACE_CARD_TAG).assertHasNoClickAction()
        compose.onNodeWithText("西湖").assertExists()
    }
}
