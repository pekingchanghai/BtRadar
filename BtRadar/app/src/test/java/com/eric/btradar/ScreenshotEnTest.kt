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

/** 英文环境下的界面渲染，验证英文文案与布局（最长文案是否溢出等） */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "en-rUS-w411dp-h914dp-420dpi")
class ScreenshotEnTest {

    @get:Rule
    val compose = createComposeRule()

    private val earbuds = TargetDevice(
        name = "FreeBuds Pro 4",
        address = "AC:12:2F:8B:41:6D",
        kind = DeviceKind.DUAL,
        bonded = true,
        connectedProfiles = listOf(ProfileTag.AUDIO, ProfileTag.LOW_ENERGY),
    )

    private fun shoot(name: String) {
        compose.mainClock.advanceTimeBy(650)
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    @Test
    fun deviceList_en() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BtRadarTheme {
                DeviceListContent(
                    devices = listOf(
                        TargetDevice("FreeBuds Pro 4", "AC:12:2F:8B:41:6D", DeviceKind.DUAL, true, listOf(ProfileTag.AUDIO, ProfileTag.LOW_ENERGY)),
                        TargetDevice("HUAWEI Band 9", "D4:8A:39:7E:02:B1", DeviceKind.LE, true, listOf(ProfileTag.LOW_ENERGY)),
                        TargetDevice("SoundCore 2", "18:7F:88:0C:5A:93", DeviceKind.CLASSIC, true, emptyList()),
                        TargetDevice("MX Keys", "F0:29:4C:1D:66:20", DeviceKind.DUAL, true, emptyList()),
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
        shoot("en_01_device_list")
    }

    @Test
    fun radar_en() {
        compose.mainClock.autoAdvance = false
        val now = 1_700_000_000_000L
        val history = (0 until 118).map { i ->
            Sample(now - (117 - i) * 500L, -69f + 5.5f * sin(i * 0.17f) + 2.2f * sin(i * 0.51f + 1.3f))
        }
        val last = history.last().rssi
        compose.setContent {
            BtRadarTheme {
                RadarContent(
                    state = LocatorState(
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
                    ),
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
        shoot("en_03_radar_signal")
    }

    @Test
    fun about_en() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BtRadarTheme {
                AboutContent(
                    versionName = "1.1.6",
                    languageLabel = "English",
                    onBack = {},
                    onDonate = {},
                    onShare = {},
                    onPrivacy = {},
                    onLogs = {},
                    onLanguage = {},
                )
            }
        }
        shoot("en_05_about")
    }

    @Test
    fun donate_en() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BtRadarTheme {
                DonateContent(onBack = {}, initialTab = 0)
            }
        }
        shoot("en_06_donate_wechat")
    }
}
