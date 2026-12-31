package com.eric.btradar.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eric.btradar.R
import com.eric.btradar.ui.theme.Accent
import com.eric.btradar.ui.theme.MonoNumber
import com.eric.btradar.ui.theme.Stroke as StrokeColor
import com.eric.btradar.ui.theme.TextSecondary
import com.eric.btradar.ui.theme.TextTertiary
import kotlin.math.roundToInt

/**
 * 雷达刻度盘：
 *  - 270° 刻度弧表示信号强弱（越长越近，颜色随信号渐变）
 *  - 旋转扫描扇面 + 由内向外扩散的脉冲波纹（越近越快）
 *  - 中心显示平滑后的 dBm 读数、接近度标签与估算距离
 */
@Composable
fun RadarDial(
    smooth: Float?,
    fresh: Boolean,
    closeness: Float,
    accent: Color,
    proximityLabel: String?,
    distanceText: String?,
    modifier: Modifier = Modifier,
) {
    val infinite = rememberInfiniteTransition(label = "dial")
    val rotation by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Restart),
        label = "sweep",
    )
    val pulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse",
    )

    val hasSignal = smooth != null
    val shown = smooth?.roundToInt()
    // 整数倍频：在 pulse 0→1 循环的接缝处相位依然连续
    val pulseSpeed = when {
        !hasSignal -> 1f
        closeness > 0.62f -> 3f
        closeness > 0.32f -> 2f
        else -> 1f
    }
    // 没有信号时用主题青色做“搜索中”的扫描效果；有信号时跟随信号颜色
    val beamColor = if (hasSignal) accent else Accent
    val glowAlpha = if (hasSignal && fresh) 0.10f + 0.22f * closeness else 0.05f
    val sweepAlpha = if (hasSignal && fresh) 0.14f else 0.30f

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.minDimension / 2f
            val arcRadius = r * 0.85f
            val arcStroke = 13.dp.toPx()

            // 1. 背景光晕：越近越亮
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        beamColor.copy(alpha = glowAlpha),
                        beamColor.copy(alpha = 0.02f),
                        Color.Transparent,
                    ),
                    center = c,
                    radius = r,
                ),
                radius = r,
                center = c,
            )

            // 2. 旋转的雷达扫描扇面：只画在外圈环形区域，不会穿过中心读数
            //    扫频渐变首端最亮形成清晰的“前沿”，顺时针方向逐渐拖尾淡出
            val sweepOuter = arcRadius * 0.80f
            val sweepInner = arcRadius * 0.46f
            val sweepRadius = (sweepOuter + sweepInner) / 2f
            rotate(degrees = rotation, pivot = c) {
                drawArc(
                    brush = Brush.sweepGradient(
                        0.00f to beamColor.copy(alpha = (sweepAlpha * 1.8f).coerceAtMost(0.6f)),
                        0.015f to beamColor.copy(alpha = sweepAlpha),
                        0.15f to Color.Transparent,
                        1.00f to Color.Transparent,
                        center = c,
                    ),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(c.x - sweepRadius, c.y - sweepRadius),
                    size = Size(sweepRadius * 2f, sweepRadius * 2f),
                    style = Stroke(width = sweepOuter - sweepInner),
                )
            }

            // 3. 同心参考圈
            drawCircle(
                color = StrokeColor.copy(alpha = 0.55f),
                radius = arcRadius * 0.60f,
                center = c,
                style = Stroke(width = 1.dp.toPx()),
            )
            drawCircle(
                color = StrokeColor.copy(alpha = 0.35f),
                radius = arcRadius * 0.34f,
                center = c,
                style = Stroke(width = 1.dp.toPx()),
            )

            // 4. 向外扩散的脉冲波纹
            if (hasSignal) {
                for (i in 0 until 3) {
                    val phase = (pulse * pulseSpeed + i / 3f) % 1f
                    val radius = arcRadius * (0.16f + 0.84f * phase)
                    val alpha = (1f - phase) * (0.10f + 0.36f * closeness) * if (fresh) 1f else 0.35f
                    drawCircle(
                        color = accent.copy(alpha = alpha),
                        radius = radius,
                        center = c,
                        style = Stroke(width = 1.6.dp.toPx()),
                    )
                }
            }

            // 5. 刻度弧（270°，正下方留缺口）
            val startAngle = 135f
            val sweepTotal = 270f
            drawArc(
                color = StrokeColor,
                startAngle = startAngle,
                sweepAngle = sweepTotal,
                useCenter = false,
                topLeft = Offset(c.x - arcRadius, c.y - arcRadius),
                size = Size(arcRadius * 2f, arcRadius * 2f),
                style = Stroke(width = arcStroke, cap = StrokeCap.Round),
            )
            if (hasSignal) {
                val valueSweep = (sweepTotal * closeness).coerceAtLeast(7f)
                drawArc(
                    color = accent,
                    startAngle = startAngle,
                    sweepAngle = valueSweep,
                    useCenter = false,
                    topLeft = Offset(c.x - arcRadius, c.y - arcRadius),
                    size = Size(arcRadius * 2f, arcRadius * 2f),
                    style = Stroke(width = arcStroke, cap = StrokeCap.Round),
                    alpha = if (fresh) 1f else 0.4f,
                )
            }
        }

        // 中心读数
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = if (shown != null) "$shown" else "--",
                color = if (hasSignal) accent else TextTertiary,
                fontSize = 64.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = MonoNumber,
                letterSpacing = (-2).sp,
                modifier = Modifier.alpha(if (shown != null && !fresh) 0.45f else 1f),
            )
            Text(
                text = "dBm",
                color = TextSecondary,
                fontSize = 13.sp,
                letterSpacing = 1.5.sp,
                modifier = Modifier.padding(top = 2.dp),
            )
            if (proximityLabel != null && distanceText != null) {
                Box(
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .alpha(if (fresh) 1f else 0.45f)
                        .background(accent.copy(alpha = 0.14f), RoundedCornerShape(50))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "$proximityLabel · $distanceText",
                        color = accent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            } else if (smooth == null) {
                Text(
                    text = stringResource(R.string.radar_searching_label),
                    color = TextTertiary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}
