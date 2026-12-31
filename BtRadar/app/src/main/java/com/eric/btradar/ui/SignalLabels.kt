package com.eric.btradar.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.eric.btradar.R
import com.eric.btradar.util.SignalMath
import kotlin.math.roundToInt

/** 接近度档位 → 当前语言的文案 */
@Composable
fun proximityLabel(level: Int): String = stringResource(
    when (level) {
        4 -> R.string.proximity_4
        3 -> R.string.proximity_3
        2 -> R.string.proximity_2
        1 -> R.string.proximity_1
        else -> R.string.proximity_0
    }
)

/** 估算距离 → 当前语言的文案 */
@Composable
fun distanceText(rssi: Float): String {
    val d = SignalMath.distanceMeters(rssi)
    return when {
        d >= 100f -> stringResource(R.string.distance_over_100)
        d >= 10f -> stringResource(R.string.distance_m, d.roundToInt())
        else -> stringResource(R.string.distance_m1, d.coerceAtLeast(0.1f))
    }
}
