package com.paperchat.ui.markdown

import android.content.ComponentCallbacks2
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BitmapCacheTrimTest {

    private val sixteenMb = 16 * 1024 * 1024

    @Test
    fun keepsCacheWhenNoMemoryPressure() {
        assertThat(retainedBitmapCacheBytes(0, sixteenMb)).isEqualTo(sixteenMb)
        assertThat(retainedBitmapCacheBytes(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE - 1, sixteenMb))
            .isEqualTo(sixteenMb)
    }

    @Test
    fun runningModerateDropsAQuarter() {
        assertThat(retainedBitmapCacheBytes(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE, sixteenMb))
            .isEqualTo(sixteenMb / 4 * 3)
    }

    @Test
    fun runningLowDropsAtLeastHalf() {
        val retained = retainedBitmapCacheBytes(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW, sixteenMb)
        assertThat(retained).isAtMost(sixteenMb / 2)
        assertThat(retained).isGreaterThan(0)
    }

    @Test
    fun criticalAndHiddenLevelsEvictEverything() {
        val evictAllLevels = listOf(
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL,
            ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN,
            ComponentCallbacks2.TRIM_MEMORY_BACKGROUND,
            ComponentCallbacks2.TRIM_MEMORY_MODERATE,
            ComponentCallbacks2.TRIM_MEMORY_COMPLETE,
        )
        evictAllLevels.forEach { level ->
            assertThat(retainedBitmapCacheBytes(level, sixteenMb)).isEqualTo(0)
        }
    }

    @Test
    fun emptyCacheStaysEmpty() {
        assertThat(retainedBitmapCacheBytes(ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE, 0)).isEqualTo(0)
        assertThat(retainedBitmapCacheBytes(ComponentCallbacks2.TRIM_MEMORY_COMPLETE, 0)).isEqualTo(0)
    }
}
