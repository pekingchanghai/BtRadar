package com.eric.btradar.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.pow

/**
 * RSSI（dBm）到“接近程度 / 距离 / 颜色”的换算。
 * 说明：RSSI 受发射功率、遮挡、握持姿势影响很大，距离只是基于对数路径损耗模型的粗略估计。
 */
object SignalMath {

    /** 刻度盘映射区间：-95 dBm（很远）~ -45 dBm（几乎贴在一起） */
    const val RSSI_MIN = -95f
    const val RSSI_MAX = -45f

    /** 默认的 1 米处参考信号强度与路径损耗指数（室内偏保守） */
    private const val TX_POWER_AT_1M = -60f
    private const val PATH_LOSS_N = 2.2f

    /** 0..1 的接近度，用于刻度弧、提示音节奏等 */
    fun closeness(rssi: Float): Float = ((rssi - RSSI_MIN) / (RSSI_MAX - RSSI_MIN)).coerceIn(0f, 1f)

    /** 对数距离路径损耗模型：d = 10 ^ ((TxPower - RSSI) / (10 * n)) */
    fun distanceMeters(rssi: Float): Float =
        10f.pow((TX_POWER_AT_1M - rssi) / (10f * PATH_LOSS_N))

    private val colorStops: List<Pair<Float, Color>> = listOf(
        -95f to Color(0xFF5B7CFF),
        -86f to Color(0xFF3B9CFF),
        -77f to Color(0xFF24C8F0),
        -68f to Color(0xFF25E0C0),
        -59f to Color(0xFF58EE8E),
        -50f to Color(0xFFB4F74E),
    )

    /** 信号颜色：远=靛蓝，近=亮绿 */
    fun colorFor(rssi: Float): Color {
        if (rssi <= colorStops.first().first) return colorStops.first().second
        if (rssi >= colorStops.last().first) return colorStops.last().second
        for (i in 0 until colorStops.size - 1) {
            val (r0, c0) = colorStops[i]
            val (r1, c1) = colorStops[i + 1]
            if (rssi >= r0 && rssi <= r1) {
                return lerp(c0, c1, ((rssi - r0) / (r1 - r0)).coerceIn(0f, 1f))
            }
        }
        return colorStops.last().second
    }

    /** 5 档接近度：4 = 就在手边，0 = 还很远（文案由界面按语言解析） */
    fun proximityLevel(rssi: Float): Int = when {
        rssi >= -56f -> 4
        rssi >= -64f -> 3
        rssi >= -73f -> 2
        rssi >= -82f -> 1
        else -> 0
    }
}
