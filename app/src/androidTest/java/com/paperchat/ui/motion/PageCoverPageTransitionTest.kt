package com.paperchat.ui.motion

import androidx.compose.animation.core.LinearEasing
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
class PageCoverPageTransitionTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun coverFromRightRevealsTargetOnRight() = assertTransitionMiddleFrame(
        transition = PageTransitionMotion.COVER_FROM_RIGHT,
        expectedLeft = Color.Red,
        expectedRight = Color.Blue,
    )

    @Test
    fun coverFromLeftRevealsTargetOnLeft() = assertTransitionMiddleFrame(
        transition = PageTransitionMotion.COVER_FROM_LEFT,
        expectedLeft = Color.Blue,
        expectedRight = Color.Red,
    )

    @Test
    fun exitToRightRevealsTargetOnLeft() = assertTransitionMiddleFrame(
        transition = PageTransitionMotion.EXIT_TO_RIGHT,
        expectedLeft = Color.Blue,
        expectedRight = Color.Red,
    )

    @Test
    fun exitToLeftRevealsTargetOnRight() = assertTransitionMiddleFrame(
        transition = PageTransitionMotion.EXIT_TO_LEFT,
        expectedLeft = Color.Red,
        expectedRight = Color.Blue,
    )

    @Test
    fun firstCoverAfterInitialFadeKeepsOutgoingPage() {
        val page = mutableStateOf("旧页")
        val motion = mutableStateOf(PageTransitionMotion.FADE)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PaperChatTheme(motionScale = MotionScale.FULL) {
                InkPageTransition(
                    target = page.value,
                    style = PageTransitionStyle.PAGE_COVER,
                    transition = motion.value,
                    durationMillis = 1_000,
                    easing = LinearEasing,
                ) { current ->
                    val color = if (current == "旧页") Color.Red else Color.Blue
                    Box(Modifier.fillMaxSize().background(color))
                }
            }
        }

        compose.runOnIdle {
            page.value = "新页"
            motion.value = PageTransitionMotion.COVER_FROM_RIGHT
        }
        compose.mainClock.advanceTimeBy(32)
        compose.mainClock.advanceTimeBy(500)
        val image = compose.onRoot().captureToImage()
        val pixels = image.toPixelMap()

        assertEquals(Color.Red.toArgb(), pixels[image.width / 4, image.height / 2].toArgb())
        assertEquals(Color.Blue.toArgb(), pixels[image.width * 3 / 4, image.height / 2].toArgb())
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    @Test
    fun reducedMotionKeepsCoverVisibleAfterTwoHundredMillis() {
        val page = mutableStateOf("旧页")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PaperChatTheme(motionScale = MotionScale.REDUCED) {
                InkPageTransition(
                    target = page.value,
                    style = PageTransitionStyle.PAGE_COVER,
                    transition = PageTransitionMotion.COVER_FROM_RIGHT,
                    easing = LinearEasing,
                ) { current ->
                    Box(Modifier.fillMaxSize()) { Text(current) }
                }
            }
        }

        compose.runOnIdle { page.value = "新页" }
        compose.mainClock.advanceTimeBy(32)
        compose.mainClock.advanceTimeBy(200)

        compose.onNodeWithText("旧页").assertExists()
        compose.onNodeWithText("新页").assertExists()
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }

    @Test
    fun disabledMotionSwitchesDirectlyToTarget() {
        val page = mutableStateOf("旧页")
        compose.setContent {
            PaperChatTheme(motionScale = MotionScale.OFF) {
                InkPageTransition(
                    target = page.value,
                    style = PageTransitionStyle.PAGE_COVER,
                ) { current ->
                    Box(Modifier.fillMaxSize()) { Text(current) }
                }
            }
        }

        compose.runOnIdle { page.value = "新页" }

        compose.onNodeWithText("新页").assertExists()
        compose.onNodeWithText("旧页").assertDoesNotExist()
    }

    private fun assertTransitionMiddleFrame(
        transition: PageTransitionMotion,
        expectedLeft: Color,
        expectedRight: Color,
    ) {
        val page = mutableStateOf("旧页")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            PaperChatTheme(motionScale = MotionScale.FULL) {
                InkPageTransition(
                    target = page.value,
                    style = PageTransitionStyle.PAGE_COVER,
                    transition = transition,
                    durationMillis = 1_000,
                    easing = LinearEasing,
                ) { current ->
                    val color = if (current == "旧页") Color.Red else Color.Blue
                    Box(Modifier.fillMaxSize().background(color))
                }
            }
        }

        compose.runOnIdle { page.value = "新页" }
        compose.mainClock.advanceTimeBy(32)
        compose.mainClock.advanceTimeBy(500)
        val image = compose.onRoot().captureToImage()
        val pixels = image.toPixelMap()

        assertEquals(expectedLeft.toArgb(), pixels[image.width / 4, image.height / 2].toArgb())
        assertEquals(expectedRight.toArgb(), pixels[image.width * 3 / 4, image.height / 2].toArgb())
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
    }
}
