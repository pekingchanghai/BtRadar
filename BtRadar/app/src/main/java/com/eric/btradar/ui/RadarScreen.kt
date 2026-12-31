package com.eric.btradar.ui

import android.os.SystemClock
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eric.btradar.MainViewModel
import com.eric.btradar.R
import com.eric.btradar.bt.LocatorState
import com.eric.btradar.bt.SignalSource
import com.eric.btradar.bt.SourceStatus
import com.eric.btradar.bt.TargetDevice
import com.eric.btradar.bt.isFresh
import com.eric.btradar.ui.components.AppIcons
import com.eric.btradar.ui.components.RadarDial
import com.eric.btradar.ui.components.SignalChart
import com.eric.btradar.ui.theme.Accent
import com.eric.btradar.ui.theme.Bg
import com.eric.btradar.ui.theme.Card
import com.eric.btradar.ui.theme.Connected
import com.eric.btradar.ui.theme.MonoNumber
import com.eric.btradar.ui.theme.Stroke
import com.eric.btradar.ui.theme.TextPrimary
import com.eric.btradar.ui.theme.TextSecondary
import com.eric.btradar.ui.theme.TextTertiary
import com.eric.btradar.ui.theme.Warn
import com.eric.btradar.util.SignalMath
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** 有状态容器：从 ViewModel 取状态，处理屏幕常亮与 200ms 时钟 */
@Composable
fun RadarScreen(vm: MainViewModel, device: TargetDevice) {
    val state by vm.locatorState.collectAsStateWithLifecycle()
    val soundOn by vm.soundEnabled.collectAsStateWithLifecycle()
    val vibrateOn by vm.vibrateEnabled.collectAsStateWithLifecycle()

    // 200ms 刷新一次的“当前时间”：用于图表滚动、判断读数是否新鲜
    val now by produceState(SystemClock.elapsedRealtime()) {
        while (true) {
            delay(200)
            value = SystemClock.elapsedRealtime()
        }
    }

    // 定位过程中保持屏幕常亮
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    RadarContent(
        state = if (state.device != null) state else state.copy(device = device),
        soundOn = soundOn,
        vibrateOn = vibrateOn,
        now = now,
        onBack = { vm.closeRadar() },
        onRestart = { vm.restartLocating() },
        onToggleSound = { vm.setSoundEnabled(!soundOn) },
        onToggleVibrate = { vm.setVibrateEnabled(!vibrateOn) },
    )
}

/** 无状态内容：给定状态即可完整渲染（预览 / 截图测试也直接用它） */
@Composable
fun RadarContent(
    state: LocatorState,
    soundOn: Boolean,
    vibrateOn: Boolean,
    now: Long,
    onBack: () -> Unit,
    onRestart: () -> Unit,
    onToggleSound: () -> Unit,
    onToggleVibrate: () -> Unit,
) {
    val device = state.device ?: return
    val smooth = state.smooth
    val fresh = state.isFresh(now)
    val live = smooth != null && fresh
    val closeness = if (smooth != null) SignalMath.closeness(smooth) else 0f
    val accent = if (smooth != null) SignalMath.colorFor(smooth) else TextSecondary
    val proximityText = if (smooth != null) proximityLabel(SignalMath.proximityLevel(smooth)) else null
    val distanceLabel = if (smooth != null) distanceText(smooth) else null
    val displayName = device.name.ifEmpty { stringResource(R.string.unknown_device) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // ---------------- 顶栏 ----------------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 8.dp, top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = AppIcons.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = TextPrimary,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayName,
                    color = TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val kindLabel = stringResource(device.kindLabelRes)
                val connectedSuffix =
                    if (device.connected) stringResource(R.string.radar_connected_suffix) else ""
                val sub = "${device.address} · $kindLabel$connectedSuffix"
                Text(
                    text = sub,
                    color = TextTertiary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onRestart) {
                Icon(
                    imageVector = AppIcons.Refresh,
                    contentDescription = stringResource(R.string.cd_restart),
                    tint = TextSecondary,
                )
            }
        }

        // ---------------- 刻度盘 ----------------
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            RadarDial(
                smooth = smooth,
                fresh = fresh,
                closeness = closeness,
                accent = accent,
                proximityLabel = proximityText,
                distanceText = distanceLabel,
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .widthIn(max = 360.dp)
                    .aspectRatio(1f),
            )
        }

        // ---------------- 状态行 ----------------
        val dotAlpha by rememberInfiniteTransition(label = "status").animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
            label = "dot",
        )
        Row(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background((if (live) accent else TextTertiary).copy(alpha = if (live) dotAlpha else 0.8f)),
            )
            Spacer(Modifier.width(8.dp))
            Text(text = statusText(state, fresh), color = TextSecondary, fontSize = 12.sp)
        }

        // ---------------- 信号源状态 ----------------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SourceChip(
                label = stringResource(R.string.source_ble_conn),
                status = state.gattStatus,
                active = live && state.activeSource == SignalSource.BLE_GATT,
                modifier = Modifier.weight(1f),
            )
            SourceChip(
                label = stringResource(R.string.source_ble_adv),
                status = state.advStatus,
                active = live && state.activeSource == SignalSource.BLE_ADV,
                modifier = Modifier.weight(1f),
            )
            SourceChip(
                label = stringResource(R.string.source_classic),
                status = state.classicStatus,
                active = live && state.activeSource == SignalSource.CLASSIC,
                modifier = Modifier.weight(1f),
            )
        }

        // ---------------- 读数统计 ----------------
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Card,
            border = BorderStroke(1.dp, Stroke.copy(alpha = 0.6f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp),
        ) {
            Row(
                modifier = Modifier.padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatItem(
                    label = stringResource(R.string.stat_instant),
                    value = state.raw?.toString(),
                    dim = !live,
                    modifier = Modifier.weight(1f),
                )
                StatDivider()
                StatItem(
                    label = stringResource(R.string.stat_smooth),
                    value = smooth?.roundToInt()?.toString(),
                    dim = !live,
                    modifier = Modifier.weight(1f),
                )
                StatDivider()
                StatItem(
                    label = stringResource(R.string.stat_peak),
                    value = state.best?.toString(),
                    dim = state.best == null,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // ---------------- 历史曲线 ----------------
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Card,
            border = BorderStroke(1.dp, Stroke.copy(alpha = 0.6f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.chart_last_60s),
                        color = TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(text = "dBm", color = TextTertiary, fontSize = 11.sp)
                }
                SignalChart(
                    history = state.history,
                    now = now,
                    accent = accent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(92.dp)
                        .padding(top = 10.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(text = stringResource(R.string.chart_60s_ago), color = TextTertiary, fontSize = 10.sp)
                    Text(text = stringResource(R.string.chart_now), color = TextTertiary, fontSize = 10.sp)
                }
            }
        }

        // ---------------- 提示音 / 震动 ----------------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ToggleChip(
                icon = if (soundOn) AppIcons.VolumeUp else AppIcons.VolumeOff,
                title = stringResource(R.string.toggle_sound),
                subtitle = if (soundOn) stringResource(R.string.toggle_sound_on) else stringResource(R.string.toggle_off),
                checked = soundOn,
                onClick = onToggleSound,
                modifier = Modifier.weight(1f),
            )
            ToggleChip(
                icon = AppIcons.Vibration,
                title = stringResource(R.string.toggle_vibrate),
                subtitle = if (vibrateOn) stringResource(R.string.toggle_vibrate_on) else stringResource(R.string.toggle_off),
                checked = vibrateOn,
                onClick = onToggleVibrate,
                modifier = Modifier.weight(1f),
            )
        }

        Text(
            text = stringResource(R.string.radar_footer),
            color = TextTertiary,
            fontSize = 11.sp,
            lineHeight = 17.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(horizontal = 28.dp)
                .padding(top = 14.dp, bottom = 28.dp),
        )
    }
}

@Composable
private fun SourceChip(label: String, status: SourceStatus, active: Boolean, modifier: Modifier = Modifier) {
    val stateColor: Color
    when (status) {
        SourceStatus.ACTIVE -> stateColor = Connected
        SourceStatus.CONNECTING, SourceStatus.SEARCHING -> stateColor = Warn
        SourceStatus.UNAVAILABLE, SourceStatus.IDLE -> stateColor = TextTertiary
    }
    val stateText = stringResource(
        when (status) {
            SourceStatus.ACTIVE -> R.string.source_state_active
            SourceStatus.CONNECTING -> R.string.source_state_connecting
            SourceStatus.SEARCHING -> R.string.source_state_searching
            SourceStatus.UNAVAILABLE -> R.string.source_state_unavailable
            SourceStatus.IDLE -> R.string.source_state_idle
        }
    )
    val dim = status == SourceStatus.UNAVAILABLE || status == SourceStatus.IDLE
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = if (active) stateColor.copy(alpha = 0.10f) else Card,
        border = BorderStroke(1.dp, if (active) stateColor.copy(alpha = 0.45f) else Stroke.copy(alpha = 0.6f)),
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(stateColor),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = label,
                    color = if (dim) TextTertiary else TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
            Text(
                text = stateText,
                color = stateColor,
                fontSize = 10.sp,
                modifier = Modifier.padding(start = 12.dp, top = 2.dp),
            )
        }
    }
}

@Composable
private fun StatItem(label: String, value: String?, dim: Boolean, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, color = TextTertiary, fontSize = 11.sp)
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value ?: "--",
                color = if (dim || value == null) TextSecondary else TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = MonoNumber,
            )
            Text(
                text = " dBm",
                color = TextTertiary,
                fontSize = 10.sp,
                modifier = Modifier
                    .padding(bottom = 3.dp)
                    .alpha(if (value == null) 0.4f else 1f),
            )
        }
    }
}

@Composable
private fun StatDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(30.dp)
            .background(Stroke),
    )
}

@Composable
private fun ToggleChip(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = if (checked) Accent.copy(alpha = 0.12f) else Card,
        border = BorderStroke(1.dp, if (checked) Accent.copy(alpha = 0.55f) else Stroke.copy(alpha = 0.7f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (checked) Accent else TextSecondary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Column {
                Text(
                    text = title,
                    color = if (checked) Accent else TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = subtitle,
                    color = TextTertiary,
                    fontSize = 10.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun statusText(s: LocatorState, fresh: Boolean): String {
    val sourceLabel = when (s.activeSource) {
        SignalSource.BLE_GATT -> stringResource(R.string.source_desc_gatt)
        SignalSource.BLE_ADV -> stringResource(R.string.source_desc_adv)
        SignalSource.CLASSIC -> stringResource(R.string.source_desc_classic)
        null -> ""
    }
    return when {
        s.smooth != null && fresh -> stringResource(R.string.status_locked, sourceLabel)
        s.smooth != null -> stringResource(R.string.status_stale)
        s.gattStatus == SourceStatus.CONNECTING -> stringResource(R.string.status_connecting)
        s.advStatus == SourceStatus.SEARCHING || s.advStatus == SourceStatus.ACTIVE ->
            stringResource(R.string.status_adv)
        s.classicStatus == SourceStatus.SEARCHING -> stringResource(R.string.status_classic)
        s.gattStatus == SourceStatus.UNAVAILABLE && s.advStatus == SourceStatus.UNAVAILABLE &&
            (s.classicStatus == SourceStatus.UNAVAILABLE || s.classicStatus == SourceStatus.IDLE) ->
            stringResource(R.string.status_unavailable)

        else -> stringResource(R.string.status_searching)
    }
}
