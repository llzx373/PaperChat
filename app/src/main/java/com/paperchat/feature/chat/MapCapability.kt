package com.paperchat.feature.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.paperchat.BuildConfig
import com.paperchat.ui.theme.PaperTheme

/**
 * 高德 `3dmap:10.0.600` 只提供 `arm64-v8a` / `armeabi-v7a` 原生库，Debug 变体仍会打包 `x86_64`。
 * 在缺少原生库的 ABI 上创建 [com.amap.api.maps.TextureMapView] 会抛 `UnsatisfiedLinkError`，
 * 因此打开地点卡 / 路线卡前先按 ABI 判断，不支持时降级为纸色占位 + 文本提示。
 *
 * 这个判断属于 UI 层：不要把它下沉到 `network/map`，那里是纯 JVM 层，不应引用 Android 类。
 */

/** 纯函数，不依赖 Android 类，可直接在 JVM 单测中运行。 */
internal fun supportsInteractiveMap(abis: List<String>): Boolean = abis.any(::isArmAbi)

/** 地图开关与 ABI 同时满足时才允许创建原生地图；公开 Release 的 [enabled] 为 false。 */
internal fun mapAvailable(enabled: Boolean, abis: List<String>): Boolean =
    enabled && supportsInteractiveMap(abis)

/** 兼容 `arm64-v8a` / `arm64` / `aarch64` / `armeabi-v7a` / `armeabi` / `armv7a` 等写法。 */
private fun isArmAbi(abi: String): Boolean {
    val normalized = abi.trim().lowercase()
    if (normalized.isEmpty()) return false
    return ARM_ABI_MARKERS.any(normalized::contains)
}

private val ARM_ABI_MARKERS = listOf("arm64", "aarch64", "armeabi", "armv7", "armv8")

internal object MapCapability {
    /** 公开 Release 不注入高德 Key，构建时设为 false；Debug / 自编译带 Key 时为 true。 */
    val isEnabled: Boolean
        get() = BuildConfig.AMAP_ENABLED

    val isSupported: Boolean
        get() = mapAvailable(isEnabled, android.os.Build.SUPPORTED_ABIS.toList())
}

/**
 * 设备缺少 3dmap 原生库时（如 x86_64 模拟器）的降级视图：
 * 纸色占位 + 居中提示，全程不创建任何原生地图 View。
 */
@Composable
internal fun UnsupportedMapPlaceholder(modifier: Modifier = Modifier) {
    val colors = PaperTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.washSubtle),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (MapCapability.isEnabled) {
                "此设备不支持交互地图"
            } else {
                "此版本未启用地图服务"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.inkTertiary,
        )
    }
}
