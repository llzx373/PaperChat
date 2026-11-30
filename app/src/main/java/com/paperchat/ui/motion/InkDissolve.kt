package com.paperchat.ui.motion

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.paperchat.data.settings.MotionScale

private const val INK_DISSOLVE_AGSL = """
uniform shader content;
uniform float2 size;
uniform float progress;
uniform float seed;
uniform float blurPx;
uniform float stagger;

float hash21(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

float valueNoise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    float2 u = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + float2(1.0, 0.0));
    float c = hash21(i + float2(0.0, 1.0));
    float d = hash21(i + float2(1.0, 1.0));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
}

half4 main(float2 coord) {
    float2 safeSize = float2(max(size.x, 1.0), max(size.y, 1.0));
    float2 uv = coord / safeSize;
    float delay = valueNoise(floor(uv * float2(26.0, 42.0)) + seed * 17.0);
    float local = clamp(
        (progress - delay * stagger) / max(1.0 - stagger, 0.001),
        0.0,
        1.0
    );
    float alpha = local * local * (3.0 - 2.0 * local);
    float radius = (1.0 - progress) * blurPx;
    half4 c = content.eval(coord) * half4(0.4)
            + content.eval(coord + float2(radius, 0.0)) * half4(0.15)
            + content.eval(coord - float2(radius, 0.0)) * half4(0.15)
            + content.eval(coord + float2(0.0, radius)) * half4(0.15)
            + content.eval(coord - float2(0.0, radius)) * half4(0.15);
    return c * half(alpha);
}
"""

/**
 * 进度是常量时用这个重载：[progress] 在组合期取值，调用方若在组合里读动画状态，
 * 每一帧都会重组。每帧都可能变化的场景（宽屏双栏切换会话）请用 `progress: () -> Float` 重载。
 */
@Composable
fun Modifier.inkDissolve(
    progress: Float,
    seed: Float = 0f,
    blurRadius: Dp = InkTransitionDefaults.MaxBlur,
    stagger: Float = InkTransitionDefaults.StaggerFraction,
): Modifier = inkDissolve({ progress }, seed, blurRadius, stagger)

/**
 * 进度以 lambda 传入：读取发生在 `graphicsLayer` 的延迟块里，动画每帧只让图层失效，
 * 不会因为读取进度而重组内容。`MotionScale.REDUCED` 的 alpha 同样在 graphicsLayer 内读取。
 */
@Composable
fun Modifier.inkDissolve(
    progress: () -> Float,
    seed: Float = 0f,
    blurRadius: Dp = InkTransitionDefaults.MaxBlur,
    stagger: Float = InkTransitionDefaults.StaggerFraction,
): Modifier {
    val motionScale = LocalMotionScale.current
    if (motionScale <= MotionScale.REDUCED) {
        // alpha 也在 graphicsLayer 里读，避免组合期读取进度导致整页重组。
        return this.graphicsLayer { alpha = progress().coerceIn(0f, 1f) }
    }

    val shader = remember { RuntimeShader(INK_DISSOLVE_AGSL) }
    val blurPx = with(LocalDensity.current) { blurRadius.toPx() }
    return this.graphicsLayer {
        val clamped = progress().coerceIn(0f, 1f)
        if (clamped >= 0.999f) {
            renderEffect = null
        } else {
            shader.setFloatUniform("size", size.width, size.height)
            shader.setFloatUniform("progress", clamped)
            shader.setFloatUniform("seed", seed)
            shader.setFloatUniform("blurPx", blurPx)
            shader.setFloatUniform("stagger", stagger.coerceIn(0f, 0.8f))
            renderEffect = RenderEffect
                .createRuntimeShaderEffect(shader, "content")
                .asComposeRenderEffect()
        }
    }
}
