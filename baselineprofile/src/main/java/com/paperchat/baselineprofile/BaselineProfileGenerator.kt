package com.paperchat.baselineprofile

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Test
    fun generate() {
        baselineProfileRule.collect(
            packageName = PACKAGE_NAME,
            includeInStartupProfile = true,
        ) {
            pressHome()
            startActivityAndWait()

            if (device.hasObject(By.text("开始使用"))) {
                device.findObject(By.text("开始使用"))?.click()
            }

            device.wait(Until.hasObject(By.desc("添加附件")), 8_000)
            device.waitForIdle()

            device.findObject(By.desc("纸页"))?.click()
            device.wait(Until.hasObject(By.desc("返回")), 5_000)
            device.waitForIdle()
            device.pressBack()

            device.wait(Until.hasObject(By.desc("设置")), 5_000)
            device.findObject(By.desc("设置"))?.click()
            device.wait(Until.hasObject(By.text("AI 服务")), 5_000)
            device.waitForIdle()
            device.pressBack()
        }
    }

    private companion object {
        const val PACKAGE_NAME = "com.paperchat"
    }
}
