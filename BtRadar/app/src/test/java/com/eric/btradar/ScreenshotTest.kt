package com.eric.btradar

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.eric.btradar.bt.DeviceKind
import com.eric.btradar.bt.LocatorState
import com.eric.btradar.bt.ProfileTag
import com.eric.btradar.bt.Sample
import com.eric.btradar.bt.SignalSource
import com.eric.btradar.bt.SourceStatus
import com.eric.btradar.bt.TargetDevice
import com.eric.btradar.ui.AboutContent
import com.eric.btradar.ui.DeviceListContent
import com.eric.btradar.ui.DonateContent
import com.eric.btradar.ui.LogContent
import com.eric.btradar.ui.PrivacyContent
import com.eric.btradar.ui.RadarContent
import com.eric.btradar.ui.theme.BtRadarTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 在 JVM 上用 Robolectric 原生图形真实渲染 Compose 界面并保存 PNG（build/screenshots/）。
 * 既验证界面可以正常组合、绘制，也作为交付时的界面预览图。
 * qualifiers 指定简体中文环境，确保截图与默认中文用户看到的一致。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "zh-rCN-w411dp-h914dp-420dpi")
class ScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    private val earbuds = TargetDevice(
        name = "FreeBuds Pro 4",
        address = "AC:12:2F:8B:41:6D",
        kind = DeviceKind.DUAL,
        bonded = true,
        connectedProfiles = listOf(ProfileTag.AUDIO, ProfileTag.LOW_ENERGY),
    )

    /** 生成一段带噪声、像真实走动一样的 60 秒历史（500ms 一个采样） */
    private fun fakeHistory(now: Long, center: Float, count: Int = 118): List<Sample> =
        (0 until count).map { i ->
            val t = now - (count - 1 - i) * 500L
            val v = center + 5.5f * sin(i * 0.17f) + 2.2f * sin(i * 0.51f + 1.3f) + 1.1f * sin(i * 1.7f)
            Sample(t, v)
        }

    private fun signalState(now: Long, center: Float): LocatorState {
        val history = fakeHistory(now, center)
        val last = history.last().rssi
        return LocatorState(
            device = earbuds,
            raw = (last + 2.4f).roundToInt(),
            smooth = last,
            best = history.maxOf { it.rssi }.roundToInt(),
            history = history,
            lastUpdateAt = now,
            activeSource = SignalSource.BLE_GATT,
            gattStatus = SourceStatus.ACTIVE,
            advStatus = SourceStatus.SEARCHING,
            classicStatus = SourceStatus.IDLE,
            running = true,
        )
    }

    private fun shoot(name: String) {
        compose.mainClock.advanceTimeBy(650)
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    @Test
    fun deviceList_connectedAndPaired() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BtRadarTheme {
                DeviceListContent(
                    devices = listOf(
                        TargetDevice("FreeBuds Pro 4", "AC:12:2F:8B:41:6D", DeviceKind.DUAL, true, listOf(ProfileTag.AUDIO, ProfileTag.LOW_ENERGY)),
                        TargetDevice("HUAWEI Band 9", "D4:8A:39:7E:02:B1", DeviceKind.LE, true, listOf(ProfileTag.LOW_ENERGY)),
                        TargetDevice("SoundCore 2", "18:7F:88:0C:5A:93", DeviceKind.CLASSIC, true, emptyList()),
                        TargetDevice("MX Keys", "F0:29:4C:1D:66:20", DeviceKind.DUAL, true, emptyList()),
                        TargetDevice("车机蓝牙", "00:1A:7D:DA:71:13", DeviceKind.CLASSIC, true, emptyList()),
                    ),
                    supported = true,
                    hasPerm = true,
                    btOn = true,
                    debuggable = false,
                    onRefresh = {},
                    onRequestPermissions = {},
                    onEnableBluetooth = {},
                    onSelect = {},
                    onDemo = {},
                    onOpenAbout = {},
                    onOpenDonate = {},
                )
            }
        }
        shoot("01_device_list")
    }

    @Test
    fun deviceList_permissionNotice() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BtRadarTheme {
                DeviceListContent(
                    devices = emptyList(),
                    supported = true,
                    hasPerm = false,
                    btOn = false,
                    debuggable = false,
                    onRefresh = {},
                    onRequestPermissions = {},
                    onEnableBluetooth = {},
                    onSelect = {},
                    onDemo = {},
                    onOpenAbout = {},
                    onOpenDonate = {},
                )
            }
        }
        shoot("02_permission_notice")
    }

    @Test
    fun radar_withSignal() {
        compose.mainClock.autoAdvance = false
        val now = 1_700_000_000_000L
        compose.setContent {
            BtRadarTheme {
                RadarContent(
                    state = signalState(now, center = -69f),
                    soundOn = true,
                    vibrateOn = true,
                    now = now,
                    onBack = {},
                    onRestart = {},
                    onToggleSound = {},
                    onToggleVibrate = {},
                )
            }
        }
        shoot("03_radar_signal")
    }

    @Test
    fun radar_searching() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BtRadarTheme {
                RadarContent(
                    state = LocatorState(
                        device = earbuds,
                        gattStatus = SourceStatus.CONNECTING,
                        advStatus = SourceStatus.SEARCHING,
                        classicStatus = SourceStatus.IDLE,
                        running = true,
                    ),
                    soundOn = true,
                    vibrateOn = false,
                    now = 1_700_000_000_000L,
                    onBack = {},
                    onRestart = {},
                    onToggleSound = {},
                    onToggleVibrate = {},
                )
            }
        }
        shoot("04_radar_searching")
    }

    @Test
    fun aboutPage() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BtRadarTheme {
                AboutContent(
                    versionName = "1.1.5",
                    languageLabel = "简体中文",
                    onBack = {},
                    onDonate = {},
                    onShare = {},
                    onPrivacy = {},
                    onLogs = {},
                    onLanguage = {},
                )
            }
        }
        shoot("05_about")
    }

    @Test
    fun donate_wechat() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BtRadarTheme {
                DonateContent(onBack = {}, initialTab = 0)
            }
        }
        shoot("06_donate_wechat")
    }

    @Test
    fun donate_alipay() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BtRadarTheme {
                DonateContent(onBack = {}, initialTab = 1)
            }
        }
        shoot("07_donate_alipay")
    }

    @Test
    fun privacyPage() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BtRadarTheme {
                PrivacyContent(onBack = {})
            }
        }
        shoot("08_privacy")
    }

    @Test
    fun diagnosticLogPage() {
        compose.mainClock.autoAdvance = false
        val sample = listOf(
            "17:30:58.120 I/Diag: app: version=1.1.5 (7) debuggable=false locale=zh-CN",
            "17:30:58.121 I/Diag: device: Xiaomi Redmi K20 Pro (device=raphael) Android 11 (SDK 30)",
            "17:30:58.122 I/Diag: permissions: ACCESS_FINE_LOCATION=granted",
            "17:30:58.123 I/Diag: location: enabled=false gpsProvider=false networkProvider=false locationMode=0",
            "17:30:58.124 W/Diag: ⚠ Android 11 及以下：定位权限=granted、系统定位开关=false；任一不满足时 BLE 扫描与经典蓝牙搜索都不会返回任何结果（常见无信号原因）",
            "17:30:59.010 I/RssiLocator: ===== start locating =====",
            "17:30:59.011 I/RssiLocator: target: name=\"iQOO TWS Air\" addr=28:A5:3F:14:44:4A kind=CLASSIC bonded=true",
            "17:30:59.012 I/BtDeviceRepository: device state changed: btEnabled=true proxies=A2DP:ok,HEADSET:ok,LE_AUDIO:failed connected=28:A5:3F:14:44:4A[AUDIO,CALL]",
            "17:30:59.020 I/RssiLocator: BLE startScan: mode=LOW_LATENCY reportDelay=0 filter=none",
            "17:30:59.025 I/RssiLocator: GATT connect #1 -> addr=28:A5:3F:14:44:4A source=[direct classic address (LE probe)] transport=LE timeout=6000ms",
            "17:31:04.030 I/DiagTick: t=5s gatt=CONNECTING[attempts=1 req=0 ok=0 fail=0 timeout=0] adv=SEARCHING[results=0 unique=0 addrMatch=0 nameMatch=0] classic=IDLE[rounds=0 foundAny=0]",
            "17:31:10.040 W/DiagHint: 10 秒内没有任何 RSSI 读数：BLE 扫描与经典搜索都没有发现任何设备：优先检查系统定位开关/定位权限…",
        ).joinToString("\n")
        compose.setContent {
            BtRadarTheme {
                LogContent(logText = sample, onBack = {}, onShare = {}, onCopy = {}, onClear = {})
            }
        }
        shoot("09_diagnostic_log")
    }
}
