package com.paperchat.ui.motion

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.paperchat.data.settings.MotionScale

private const val INK_BLUR_AGSL = """
uniform shader content;
uniform shader noise;
uniform float2 size;
uniform float progress;
uniform float seed;
uniform float stagger;

half4 main(float2 coord) {
    float2 safeSize = float2(max(size.x, 1.0), max(size.y, 1.0));
    float2 uv = coord / safeSize;
    float2 noiseCoord = uv * 256.0 + float2(seed * 97.0, seed * 61.0);
    float delay = noise.eval(noiseCoord).r;
    float local = clamp(
        (progress - delay * stagger) / max(1.0 - stagger, 0.001),
        0.0,
        1.0
    );
    float alpha = local * local * (3.0 - 2.0 * local);
    return content.eval(coord) * half(alpha);
}
"""

private object InkNoiseTexture {
    val shader: Shader by lazy {
        val random = kotlin.random.Random(0x51A7)
        val pixels = IntArray(32 * 32) {
            val value = random.nextInt(256)
            Color.argb(255, value, value, value)
        }
        val coarse = Bitmap.createBitmap(pixels, 32, 32, Bitmap.Config.ARGB_8888)
        val full = Bitmap.createScaledBitmap(coarse, 256, 256, true)
        coarse.recycle()
        BitmapShader(full, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }
}

@Composable
internal fun Modifier.inkBlurDissolve(
    progress: () -> Float,
    seed: Float,
    blurRadius: Dp = InkTransitionDefaults.MaxBlur,
    blurScale: Float = 1f,
    stagger: Float = InkTransitionDefaults.StaggerFraction,
): Modifier {
    if (LocalMotionScale.current <= MotionScale.REDUCED) {
        return this.graphicsLayer { alpha = progress().coerceIn(0f, 1f) }
    }

    val shader = remember {
        RuntimeShader(INK_BLUR_AGSL).apply {
            setInputShader("noise", InkNoiseTexture.shader)
        }
    }
    val blurPx = with(LocalDensity.current) {
        blurRadius.toPx() * blurScale.coerceIn(0f, 1f)
    }
    return this.graphicsLayer {
        val clamped = progress().coerceIn(0f, 1f)
        if (clamped >= 0.999f) {
            renderEffect = null
        } else {
            shader.setFloatUniform("size", size.width, size.height)
            shader.setFloatUniform("progress", clamped)
            shader.setFloatUniform("seed", seed)
            shader.setFloatUniform("stagger", stagger.coerceIn(0f, 0.8f))
            val noiseEffect = RenderEffect.createRuntimeShaderEffect(shader, "content")
            val radius = blurPx * (1f - clamped)
            renderEffect = if (radius > 0.2f) {
                RenderEffect.createBlurEffect(
                    radius,
                    radius,
                    noiseEffect,
                    Shader.TileMode.CLAMP,
                ).asComposeRenderEffect()
            } else {
                noiseEffect.asComposeRenderEffect()
            }
        }
    }
}
