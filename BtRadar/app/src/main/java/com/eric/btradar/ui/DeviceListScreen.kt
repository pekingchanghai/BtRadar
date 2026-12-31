package com.eric.btradar.ui

import android.content.pm.ApplicationInfo
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eric.btradar.MainViewModel
import com.eric.btradar.R
import com.eric.btradar.bt.ProfileTag
import com.eric.btradar.bt.TargetDevice
import com.eric.btradar.hasBtPermissions
import com.eric.btradar.ui.components.AppIcons
import com.eric.btradar.ui.theme.Accent
import com.eric.btradar.ui.theme.Bg
import com.eric.btradar.ui.theme.BgElevated
import com.eric.btradar.ui.theme.Card
import com.eric.btradar.ui.theme.CardHigh
import com.eric.btradar.ui.theme.Connected
import com.eric.btradar.ui.theme.OnAccent
import com.eric.btradar.ui.theme.Stroke
import com.eric.btradar.ui.theme.TextPrimary
import com.eric.btradar.ui.theme.TextSecondary
import com.eric.btradar.ui.theme.TextTertiary
import com.eric.btradar.ui.theme.Warn
import kotlinx.coroutines.delay

/** 有状态容器：轮询权限 / 蓝牙开关 / 设备列表 */
@Composable
fun DeviceListScreen(
    vm: MainViewModel,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenDonate: () -> Unit,
) {
    val context = LocalContext.current
    val devices by vm.devices.collectAsStateWithLifecycle()
    val supported = remember { vm.isBluetoothSupported() }
    var hasPerm by remember { mutableStateOf(hasBtPermissions(context)) }
    var btOn by remember { mutableStateOf(false) }
    val debuggable = remember {
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }

    // 轻量轮询：权限、蓝牙开关、设备连接状态变化（从系统设置返回后能立刻反映）
    LaunchedEffect(Unit) {
        while (true) {
            val perm = hasBtPermissions(context)
            hasPerm = perm
            btOn = if (perm) vm.isBluetoothEnabled() else false
            vm.refreshDevices()
            delay(1200)
        }
    }

    DeviceListContent(
        devices = devices,
        supported = supported,
        hasPerm = hasPerm,
        btOn = btOn,
        debuggable = debuggable,
        onRefresh = { vm.refreshDevices() },
        onRequestPermissions = onRequestPermissions,
        onEnableBluetooth = onEnableBluetooth,
        onSelect = { vm.selectDevice(it) },
        onDemo = { vm.startDemo() },
        onOpenAbout = onOpenAbout,
        onOpenDonate = onOpenDonate,
    )
}

/** 无状态内容：给定数据即可完整渲染（预览 / 截图测试也直接用它） */
@Composable
fun DeviceListContent(
    devices: List<TargetDevice>,
    supported: Boolean,
    hasPerm: Boolean,
    btOn: Boolean,
    debuggable: Boolean,
    onRefresh: () -> Unit,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onSelect: (TargetDevice) -> Unit,
    onDemo: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenDonate: () -> Unit = {},
) {
    val ready = supported && hasPerm && btOn

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .systemBarsPadding(),
    ) {
        // 顶部标题
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 22.dp, end = 6.dp, top = 16.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // 英文标题较长时自动缩小字号，保证「打赏」入口始终紧跟标题右侧且不被挤掉
                    BasicText(
                        text = stringResource(R.string.app_title),
                        style = TextStyle(
                            color = TextPrimary,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp,
                        ),
                        maxLines = 1,
                        autoSize = TextAutoSize.StepBased(
                            minFontSize = 20.sp,
                            maxFontSize = 28.sp,
                            stepSize = 1.sp,
                        ),
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(10.dp))
                    DonateChip(onClick = onOpenDonate)
                }
                Text(
                    text = stringResource(R.string.list_subtitle),
                    color = TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            IconButton(onClick = onOpenAbout) {
                Icon(
                    imageVector = AppIcons.Info,
                    contentDescription = stringResource(R.string.cd_about),
                    tint = TextSecondary,
                )
            }
            IconButton(onClick = onRefresh) {
                Icon(
                    imageVector = AppIcons.Refresh,
                    contentDescription = stringResource(R.string.cd_refresh),
                    tint = TextSecondary,
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!supported) {
                item {
                    NoticeCard(
                        icon = AppIcons.Warning,
                        title = stringResource(R.string.notice_unsupported_title),
                        desc = stringResource(R.string.notice_unsupported_desc),
                        actionText = null,
                        onAction = null,
                    )
                }
            } else if (!hasPerm) {
                item {
                    NoticeCard(
                        icon = AppIcons.Warning,
                        title = stringResource(R.string.notice_perm_title),
                        desc = stringResource(R.string.notice_perm_desc),
                        actionText = stringResource(R.string.notice_perm_action),
                        onAction = onRequestPermissions,
                    )
                }
            } else if (!btOn) {
                item {
                    NoticeCard(
                        icon = AppIcons.Bluetooth,
                        title = stringResource(R.string.notice_bt_off_title),
                        desc = stringResource(R.string.notice_bt_off_desc),
                        actionText = stringResource(R.string.notice_bt_off_action),
                        onAction = onEnableBluetooth,
                    )
                }
            }

            if (!ready) {
                item {
                    Text(
                        text = stringResource(R.string.list_hint),
                        color = TextTertiary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
            } else {
                val connected = devices.filter { it.connected }
                val paired = devices.filterNot { it.connected }

                if (connected.isNotEmpty()) {
                    item { SectionHeader(stringResource(R.string.section_connected), connected.size) }
                    items(connected, key = { "c_" + it.address }) { d ->
                        DeviceRow(device = d, onClick = { onSelect(d) })
                    }
                }

                item { SectionHeader(stringResource(R.string.section_paired), paired.size) }

                if (paired.isEmpty() && connected.isEmpty()) {
                    item { EmptyState() }
                } else {
                    items(paired, key = { "p_" + it.address }) { d ->
                        DeviceRow(device = d, onClick = { onSelect(d) })
                    }
                }

                item { TipCard() }
            }

            // 仅调试版可见：不接真实蓝牙设备也能预览雷达页 UI 与提示音
            if (debuggable) {
                item {
                    Text(
                        text = stringResource(R.string.demo_entry),
                        color = TextTertiary,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onDemo)
                            .padding(vertical = 12.dp),
                    )
                }
            }
        }
    }
}

/** 首页标题右侧的打赏快捷入口（关于页里的打赏入口保留不变） */
@Composable
private fun DonateChip(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = Warn.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, Warn.copy(alpha = 0.40f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = AppIcons.Heart,
                contentDescription = null,
                tint = Warn,
                modifier = Modifier.size(13.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.donate_entry),
                color = Warn,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun SectionHeader(title: String, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, top = 12.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = TextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp,
        )
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(CardHigh)
                .padding(horizontal = 8.dp, vertical = 2.dp),
        ) {
            Text(text = "$count", color = TextTertiary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun DeviceRow(device: TargetDevice, onClick: () -> Unit) {
    val isAudio = device.connectedProfiles.any {
        it == ProfileTag.AUDIO || it == ProfileTag.CALL || it == ProfileTag.AUDIO_SINK ||
            it == ProfileTag.LE_AUDIO
    }
    val displayName = device.name.ifEmpty { stringResource(R.string.unknown_device) }
    val profileLabels = device.connectedProfiles.map { stringResource(it.labelRes) }
    val kindLabel = stringResource(device.kindLabelRes)
    val sub = device.address + " · " +
        if (profileLabels.isNotEmpty()) profileLabels.joinToString(" / ") else kindLabel

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = Card,
        border = BorderStroke(
            1.dp,
            if (device.connected) Connected.copy(alpha = 0.30f) else Stroke.copy(alpha = 0.70f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (device.connected) Accent.copy(alpha = 0.14f) else CardHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isAudio) AppIcons.Headphones else AppIcons.Bluetooth,
                    contentDescription = null,
                    tint = if (device.connected) Accent else TextSecondary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayName,
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = sub,
                    color = TextTertiary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            if (device.connected) ConnectedPill() else PairedPill()
            Spacer(Modifier.width(2.dp))
            Icon(
                imageVector = AppIcons.ChevronRight,
                contentDescription = null,
                tint = TextTertiary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun ConnectedPill() {
    Surface(color = Connected.copy(alpha = 0.14f), shape = RoundedCornerShape(50)) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(Connected),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = stringResource(R.string.pill_connected),
                color = Connected,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun PairedPill() {
    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, Stroke),
    ) {
        Text(
            text = stringResource(R.string.pill_paired),
            color = TextTertiary,
            fontSize = 11.sp,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun NoticeCard(
    icon: ImageVector,
    title: String,
    desc: String,
    actionText: String?,
    onAction: (() -> Unit)?,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = Card,
        border = BorderStroke(1.dp, Warn.copy(alpha = 0.32f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Warn.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(imageVector = icon, contentDescription = null, tint = Warn, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = title, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = desc,
                        color = TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            if (actionText != null && onAction != null) {
                Button(
                    onClick = onAction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                        .height(46.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = OnAccent),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Text(text = actionText, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun EmptyState() {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Card,
        border = BorderStroke(1.dp, Stroke.copy(alpha = 0.7f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.empty_title),
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.empty_desc),
                color = TextSecondary,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun TipCard() {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = BgElevated,
        border = BorderStroke(1.dp, Stroke.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(R.string.tip_title),
                color = Accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.tip_body),
                color = TextSecondary,
                fontSize = 12.sp,
                lineHeight = 20.sp,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}
