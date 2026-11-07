package com.paperchat.ui.motion

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer

private const val INK_DISSOLVE_AGSL = """
uniform shader content;
uniform float2 size;
uniform float progress;
uniform float seed;
uniform float jitter;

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

float fbm(float2 p) {
    float value = 0.0;
    float amp = 0.5;
    for (int i = 0; i < 4; i++) {
        value += amp * valueNoise(p);
        p *= 2.03;
        amp *= 0.5;
    }
    return value;
}

half4 main(float2 coord) {
    float safeW = max(size.x, 1.0);
    float safeH = max(size.y, 1.0);
    float aspect = safeW / safeH;

    float2 uv = coord / float2(safeW, safeH);
    float2 p = float2(uv.x * aspect, uv.y);

    p.x += sin(jitter * 22.0 + p.y * 30.0 + seed * 6.2831) * 0.0014 * jitter;

    float warp = (1.0 - progress) * 0.004;
    p += float2(
        sin(p.y * 31.0 + seed * 3.7) * warp,
        cos(p.x * 27.0 + seed * 5.3) * warp
    );

    float d = 10.0;
    for (int i = 0; i < 20; i++) {
        float fi = float(i);
        float2 drop = float2(
            fract(fi * 0.7548776662 + seed * 0.31) * aspect,
            fract(fi * 0.5698402910 + seed * 0.67)
        );
        d = min(d, length(p - drop));
    }

    float radius = (1.0 - progress) * 0.62 - 0.06;
    float edgeNoise = (fbm(p * 11.0 + float2(seed * 7.0, seed * 9.0)) - 0.5) * 0.07
                    + (valueNoise(p * 44.0 + float2(seed * 3.3, seed * 5.7)) - 0.5) * 0.03;
    float edge = d - radius + edgeNoise;

    float mask = smoothstep(-0.02, 0.008, edge);
    mask *= smoothstep(0.0, 0.22, progress);
    mask *= mix(0.5, 1.0, smoothstep(0.0, 0.45, progress));

    float2 sampleUv = float2(p.x / aspect, p.y);
    float2 sc = sampleUv * size;
    float blurPx = (1.0 - progress) * safeH * 0.0035;
    half4 c = content.eval(sc) * half4(0.4)
            + content.eval(sc + float2(blurPx, 0.0)) * half4(0.15)
            + content.eval(sc - float2(blurPx, 0.0)) * half4(0.15)
            + content.eval(sc + float2(0.0, blurPx)) * half4(0.15)
            + content.eval(sc - float2(0.0, blurPx)) * half4(0.15);
    return c * half(mask);
}
"""

@Composable
fun Modifier.inkDissolve(
    progress: Float,
    seed: Float = 0f,
    jitter: Float = 0f,
): Modifier {
    val shader = remember { RuntimeShader(INK_DISSOLVE_AGSL) }
    val clamped = progress.coerceIn(0f, 1f)
    val clampedJitter = jitter.coerceIn(0f, 1f)

    return this.graphicsLayer {
        if (clamped >= 0.999f) {
            renderEffect = null
        } else {
            shader.setFloatUniform("size", size.width, size.height)
            shader.setFloatUniform("progress", clamped)
            shader.setFloatUniform("seed", seed)
            shader.setFloatUniform("jitter", clampedJitter)
            renderEffect = RenderEffect
                .createRuntimeShaderEffect(shader, "content")
                .asComposeRenderEffect()
        }
    }
}
