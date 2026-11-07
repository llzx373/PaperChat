package com.paperchat.baselineprofile

import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScrollBenchmark {

    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @Test
    fun scrollConversation() = benchmarkRule.measureRepeated(
        packageName = "com.paperchat",
        metrics = listOf(FrameTimingMetric()),
        iterations = 5,
        startupMode = StartupMode.WARM,
        setupBlock = {
            pressHome()
            startActivityAndWait()
            if (device.hasObject(By.text("开始使用"))) {
                device.findObject(By.text("开始使用"))?.click()
            }
            device.wait(Until.hasObject(By.desc("设置")), 8_000)
            device.findObject(By.desc("设置"))?.click()
            device.wait(Until.hasObject(By.text("AI 服务")), 8_000)
            device.waitForIdle()
        },
    ) {
        val list = device.findObject(By.scrollable(true))
        repeat(3) {
            list?.fling(Direction.DOWN)
            list?.fling(Direction.UP)
        }
    }
}
