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

@Composable
fun Modifier.inkDissolve(
    progress: Float,
    seed: Float = 0f,
    blurRadius: Dp = InkTransitionDefaults.MaxBlur,
    stagger: Float = InkTransitionDefaults.StaggerFraction,
): Modifier {
    val clamped = progress.coerceIn(0f, 1f)
    if (LocalMotionScale.current <= MotionScale.REDUCED) {
        return this.graphicsLayer { alpha = clamped }
    }

    val shader = remember { RuntimeShader(INK_DISSOLVE_AGSL) }
    val blurPx = with(LocalDensity.current) { blurRadius.toPx() }
    return this.graphicsLayer {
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
