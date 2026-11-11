package com.paperchat.baselineprofile

import android.content.Intent
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MarkdownStreamBenchmark {

    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test
    fun streamingMarkdown() = benchmarkRule.measureRepeated(
        packageName = "com.paperchat",
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.WARM,
        setupBlock = {
            pressHome()
        },
    ) {
        startActivityAndWait(
            Intent(Intent.ACTION_MAIN).setClassName(
                packageName,
                "com.paperchat.benchmark.MarkdownStreamBenchmarkActivity",
            ),
        )
        Thread.sleep(4_000)
    }

    @Test
    fun streamingMarkdownWithMathAndScroll() = benchmarkRule.measureRepeated(
        packageName = "com.paperchat",
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.WARM,
        setupBlock = {
            pressHome()
        },
    ) {
        startActivityAndWait(
            Intent(Intent.ACTION_MAIN).setClassName(
                packageName,
                "com.paperchat.benchmark.MarkdownStreamBenchmarkActivity",
            ).putExtra("include_math", true),
        )
        Thread.sleep(1_500)
        device.swipe(500, 1_200, 500, 400, 10)
        Thread.sleep(2_500)
    }
}
