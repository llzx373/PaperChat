package com.paperchat.ui.motion

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.paperchat.data.settings.MotionScale
import com.paperchat.ui.theme.PaperChatTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InkBlurShaderTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun dissolveIsSpatialAndCompletesToClearContent() {
        val progress = mutableStateOf(0.5f)
        compose.setContent {
            PaperChatTheme(motionScale = MotionScale.FULL) {
                Box(Modifier.fillMaxSize().background(Color.Red)) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .inkBlurDissolve(
                                progress = { progress.value },
                                seed = InkTransitionDefaults.InSeed,
                                blurRadius = 0.dp,
                            )
                            .background(Color.Blue),
                    )
                }
            }
        }

        val middle = compose.onRoot().captureToImage()
        val pixels = middle.toPixelMap()
        val colors = buildSet {
            for (y in 1..9) {
                for (x in 1..9) {
                    add(pixels[middle.width * x / 10, middle.height * y / 10].toArgb())
                }
            }
        }
        assertTrue("墨点溶解应产生空间差异", colors.size > 2)
        assertTrue("中间帧不能直接显示完整目标页", Color.Blue.toArgb() !in colors)

        compose.runOnIdle { progress.value = 1f }
        val completed = compose.onRoot().captureToImage().toPixelMap()
        assertEquals(
            Color.Blue.toArgb(),
            completed[completed.width / 2, completed.height / 2].toArgb(),
        )
    }

    @Test
    fun dissolveStartsFullyTransparent() {
        compose.setContent {
            PaperChatTheme(motionScale = MotionScale.FULL) {
                Box(Modifier.fillMaxSize().background(Color.Red)) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .inkBlurDissolve(
                                progress = { 0f },
                                seed = InkTransitionDefaults.InSeed,
                                blurRadius = 0.dp,
                            )
                            .background(Color.Blue),
                    )
                }
            }
        }

        val image = compose.onRoot().captureToImage().toPixelMap()
        assertEquals(
            Color.Red.toArgb(),
            image[image.width / 2, image.height / 2].toArgb(),
        )
    }
}
