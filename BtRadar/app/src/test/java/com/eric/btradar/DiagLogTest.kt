package com.eric.btradar

import com.eric.btradar.util.DiagLog
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** 确认诊断日志在本机可初始化、记录、快照与清空（不涉及真实蓝牙） */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DiagLogTest {

    @Test
    fun initWriteSnapshotAndClear() {
        val app = RuntimeEnvironment.getApplication()
        DiagLog.init(app)
        DiagLog.i("TestTag", "hello diagnostic log")
        val text = DiagLog.snapshot()
        assertTrue(text.contains("hello diagnostic log"))
        assertTrue(text.contains("device:"))
        assertTrue(text.contains("permissions:"))

        DiagLog.clear()
        assertTrue(DiagLog.snapshot().isEmpty())

        DiagLog.i("TestTag", "after clear")
        assertTrue(DiagLog.snapshot().contains("after clear"))
        assertFalse(DiagLog.snapshot().contains("hello diagnostic log"))
    }
}
