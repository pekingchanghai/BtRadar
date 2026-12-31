package com.eric.btradar

import com.eric.btradar.util.SignalMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalMathTest {

    @Test
    fun closeness_isClampedToZeroOne() {
        assertEquals(0f, SignalMath.closeness(-120f), 1e-6f)
        assertEquals(1f, SignalMath.closeness(-20f), 1e-6f)
        assertEquals(0.5f, SignalMath.closeness(-70f), 1e-6f)
    }

    @Test
    fun distance_atReferencePower_isAboutOneMeter() {
        // 参考功率 -60 dBm @ 1m
        assertEquals(1.0f, SignalMath.distanceMeters(-60f), 0.05f)
        // n = 2.2 时，信号衰减 10*n*log10(2) ≈ 6.62 dB，距离约翻倍
        assertEquals(2.0f, SignalMath.distanceMeters(-66.62f), 0.05f)
        // 4 倍距离约衰减 13.25 dB
        assertEquals(4.0f, SignalMath.distanceMeters(-73.25f), 0.1f)
    }

    @Test
    fun distance_isMonotonic() {
        var prev = SignalMath.distanceMeters(-95f)
        for (rssi in -94..-45) {
            val d = SignalMath.distanceMeters(rssi.toFloat())
            assertTrue("distance should shrink as rssi rises at $rssi", d < prev)
            prev = d
        }
    }

    @Test
    fun proximityLevelsFollowThresholds() {
        assertEquals(4, SignalMath.proximityLevel(-50f))
        assertEquals(4, SignalMath.proximityLevel(-56f))
        assertEquals(3, SignalMath.proximityLevel(-56.2f))
        assertEquals(3, SignalMath.proximityLevel(-64f))
        assertEquals(2, SignalMath.proximityLevel(-64.2f))
        assertEquals(2, SignalMath.proximityLevel(-73f))
        assertEquals(1, SignalMath.proximityLevel(-73.2f))
        assertEquals(1, SignalMath.proximityLevel(-82f))
        assertEquals(0, SignalMath.proximityLevel(-82.2f))
    }

    @Test
    fun colorIsClampedAtBothEnds() {
        val far = SignalMath.colorFor(-100f)
        val veryFar = SignalMath.colorFor(-130f)
        assertEquals(far, veryFar)
        val near = SignalMath.colorFor(-40f)
        val veryNear = SignalMath.colorFor(-10f)
        assertEquals(near, veryNear)
        // 近处比远处更偏绿（绿色通道更高）
        assertTrue(near.green > far.green)
    }
}
