package com.paperchat.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.paperchat.feature.chat.PaperTopBar
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PaperAdaptivePageTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun widePageTopBarStaysFlushWithScreenEdges() {
        compose.setContent {
            Box(Modifier.requiredWidth(900.dp).height(200.dp)) {
                PaperAdaptivePage {
                    PaperTopBar(
                        modifier = Modifier.testTag("top-bar"),
                        start = {},
                        end = {},
                    )
                }
            }
        }

        val topBar = compose.onNodeWithTag("top-bar").getUnclippedBoundsInRoot()
        assertThat(topBar.left.value).isEqualTo(0f)
        assertThat(topBar.right.value).isEqualTo(900f)
    }

    @Test
    fun widePageCentersContentAtReadableWidth() {
        compose.setContent {
            Box(Modifier.requiredWidth(900.dp).height(200.dp)) {
                PaperAdaptivePage {
                    Box(Modifier.fillMaxSize().testTag("adaptive-content"))
                }
            }
        }

        val parent = compose.onNodeWithTag("adaptive-content").getUnclippedBoundsInRoot()
        assertThat((parent.right - parent.left).value).isEqualTo(760f)
    }
}
