package com.androtask.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until

const val PACKAGE = "com.androtask.app"

/**
 * The main journey: open the app, create a resume, look at the editor, open Preview, go back.
 * Resource ids come from Compose test tags (testTagsAsResourceId is on in ResumeApp).
 */
fun MacrobenchmarkScope.createAndPreviewResume() {
    device.wait(Until.hasObject(By.res("new_resume")), 10_000)
    device.findObject(By.res("new_resume"))?.click() ?: return
    device.wait(Until.hasObject(By.text("Create")), 5_000)
    device.findObject(By.text("Create"))?.click() ?: return
    device.wait(Until.hasObject(By.textStartsWith("Resume strength")), 10_000)
    device.findObject(By.res("open_preview"))?.click() ?: return
    device.wait(Until.hasObject(By.text("Download PDF")), 10_000)
    device.waitForIdle()
    device.pressBack()
    device.waitForIdle()
    device.pressBack()
    device.waitForIdle()
}
