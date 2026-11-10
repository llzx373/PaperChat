package com.paperchat.ui.motion

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.paperchat.data.settings.MotionScale
import com.paperchat.data.settings.PageTransitionStyle
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InkPageTransitionTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun disabledMotionSwitchesDirectlyToTarget() {
        val page = mutableStateOf("旧页")
        compose.setContent {
            PaperChatTheme(motionScale = MotionScale.OFF) {
                InkPageTransition(target = page.value) { current ->
                    Box(Modifier.fillMaxSize()) { Text(current) }
                }
            }
        }

        compose.runOnIdle { page.value = "新页" }

        compose.onNodeWithText("新页").assertExists()
        compose.onNodeWithText("旧页").assertDoesNotExist()
    }

    @Test
    fun completedTransitionRemovesOutgoingPage() {
        val page = mutableStateOf("旧页")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PaperChatTheme(motionScale = MotionScale.FULL) {
                InkPageTransition(target = page.value) { current ->
                    Box(Modifier.fillMaxSize()) { Text(current) }
                }
            }
        }

        compose.runOnIdle { page.value = "新页" }
        compose.mainClock.advanceTimeBy(16)
        compose.onNodeWithText("旧页").assertExists()
        compose.mainClock.autoAdvance = true
        compose.waitUntil(timeoutMillis = 15_000) {
            compose.onAllNodesWithText("旧页").fetchSemanticsNodes().isEmpty()
        }

        compose.onNodeWithText("新页").assertExists()
        compose.onNodeWithText("旧页").assertDoesNotExist()
    }

    @Test
    fun motionChangeCompletesActiveTransition() {
        val page = mutableStateOf("旧页")
        val motion = mutableStateOf(MotionScale.FULL)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PaperChatTheme(motionScale = motion.value) {
                InkPageTransition(target = page.value) { current ->
                    Box(Modifier.fillMaxSize()) { Text(current) }
                }
            }
        }

        compose.runOnIdle { page.value = "新页" }
        compose.mainClock.advanceTimeBy(100)
        compose.runOnIdle { motion.value = MotionScale.OFF }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()

        compose.onNodeWithText("新页").assertExists()
        compose.onNodeWithText("旧页").assertDoesNotExist()
    }

    @Test
    fun rapidTargetChangesSettleOnLatestPage() {
        val page = mutableStateOf("A")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PaperChatTheme(motionScale = MotionScale.FULL) {
                InkPageTransition(target = page.value) { current ->
                    Box(Modifier.fillMaxSize()) { Text(current) }
                }
            }
        }

        compose.runOnIdle { page.value = "B" }
        compose.mainClock.advanceTimeBy(100)
        compose.runOnIdle { page.value = "C" }
        compose.mainClock.autoAdvance = true
        compose.waitUntil(timeoutMillis = 15_000) {
            compose.onAllNodesWithText("A").fetchSemanticsNodes().isEmpty() &&
                compose.onAllNodesWithText("B").fetchSemanticsNodes().isEmpty()
        }

        compose.onNodeWithText("C").assertExists()
        compose.onNodeWithText("A").assertDoesNotExist()
        compose.onNodeWithText("B").assertDoesNotExist()
    }

    @Test
    fun incomingPageIsNotFlashedAtTransitionStart() {
        val page = mutableStateOf("旧页")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PaperChatTheme(motionScale = MotionScale.FULL) {
                InkPageTransition(
                    target = page.value,
                    style = PageTransitionStyle.FADE,
                ) { current ->
                    val color = if (current == "旧页") Color.Red else Color.Blue
                    Box(Modifier.fillMaxSize().background(color))
                }
            }
        }

        compose.runOnIdle { page.value = "新页" }
        compose.mainClock.advanceTimeBy(32)
        val image = compose.onRoot().captureToImage()
        val pixel = image.toPixelMap()[image.width / 2, image.height / 2]

        assertEquals("转场开始时不能闪现目标页", Color.Red.toArgb(), pixel.toArgb())
    }

    @Test
    fun middleOfTransitionKeepsBothPagesMounted() {
        val page = mutableStateOf("旧页")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PaperChatTheme(motionScale = MotionScale.FULL) {
                InkPageTransition(target = page.value) { current ->
                    Box(Modifier.fillMaxSize()) { Text(current) }
                }
            }
        }

        compose.runOnIdle { page.value = "新页" }
        compose.mainClock.advanceTimeBy(250)

        compose.onNodeWithText("旧页").assertExists()
        compose.onNodeWithText("新页").assertExists()
        compose.mainClock.autoAdvance = true
        compose.waitUntil(timeoutMillis = 15_000) {
            compose.onAllNodesWithText("旧页").fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText("新页").assertExists()
    }
}
