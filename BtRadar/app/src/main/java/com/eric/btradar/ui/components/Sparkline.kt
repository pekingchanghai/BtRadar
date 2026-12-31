package com.eric.btradar.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eric.btradar.R
import com.eric.btradar.bt.Sample
import com.eric.btradar.ui.theme.Stroke as StrokeColor
import com.eric.btradar.ui.theme.TextTertiary

/** 最近一段时间的 RSSI 曲线（横轴为时间窗口，右端为“现在”） */
@Composable
fun SignalChart(
    history: List<Sample>,
    now: Long,
    accent: Color,
    modifier: Modifier = Modifier,
    windowMs: Long = 60_000L,
) {
    val start = now - windowMs
    val visibleCount = history.count { it.t >= start }

    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas

            // 横向网格
            for (i in 1..3) {
                val y = h * i / 4f
                drawLine(
                    color = StrokeColor.copy(alpha = 0.55f),
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1.dp.toPx(),
                )
            }

            val pts = history.filter { it.t >= start }
            if (pts.size < 2) return@Canvas

            // 动态纵轴：按当前窗口内极差取上下界，至少保留 14 dB 的跨度
            var lo = pts.minOf { it.rssi }
            var hi = pts.maxOf { it.rssi }
            val span = maxOf(hi - lo, 14f)
            val mid = (hi + lo) / 2f
            lo = (mid - span * 0.78f).coerceAtLeast(-108f)
            hi = (mid + span * 0.78f).coerceAtMost(-24f)
            val range = (hi - lo).coerceAtLeast(1f)

            fun xOf(t: Long): Float = ((t - start).toFloat() / windowMs * w).coerceIn(0f, w)
            fun yOf(v: Float): Float = ((hi - v) / range * h).coerceIn(0f, h)

            val linePath = Path()
            pts.forEachIndexed { index, s ->
                val x = xOf(s.t)
                val y = yOf(s.rssi)
                if (index == 0) linePath.moveTo(x, y) else linePath.lineTo(x, y)
            }

            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(xOf(pts.last().t), h)
                lineTo(xOf(pts.first().t), h)
                close()
            }
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(accent.copy(alpha = 0.30f), accent.copy(alpha = 0.0f)),
                    startY = 0f,
                    endY = h,
                ),
            )
            drawPath(
                path = linePath,
                color = accent,
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )

            // 最新点：外圈光晕 + 实心点
            val lastX = xOf(pts.last().t)
            val lastY = yOf(pts.last().rssi)
            drawCircle(color = accent.copy(alpha = 0.25f), radius = 7.dp.toPx(), center = Offset(lastX, lastY))
            drawCircle(color = accent, radius = 3.2.dp.toPx(), center = Offset(lastX, lastY))
        }

        if (visibleCount < 2) {
            Text(
                text = stringResource(R.string.chart_collecting),
                color = TextTertiary,
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}
