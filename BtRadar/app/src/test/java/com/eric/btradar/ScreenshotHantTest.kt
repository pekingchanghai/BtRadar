package com.eric.btradar

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.eric.btradar.bt.DeviceKind
import com.eric.btradar.bt.ProfileTag
import com.eric.btradar.bt.TargetDevice
import com.eric.btradar.ui.AboutContent
import com.eric.btradar.ui.DeviceListContent
import com.eric.btradar.ui.theme.BtRadarTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** 繁体中文环境（台湾地区系统语言）下的界面渲染 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "zh-rTW-w411dp-h914dp-420dpi")
class ScreenshotHantTest {

    @get:Rule
    val compose = createComposeRule()

    private fun shoot(name: String) {
        compose.mainClock.advanceTimeBy(650)
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    @Test
    fun deviceList_hant() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BtRadarTheme {
                DeviceListContent(
                    devices = listOf(
                        TargetDevice("FreeBuds Pro 4", "AC:12:2F:8B:41:6D", DeviceKind.DUAL, true, listOf(ProfileTag.AUDIO, ProfileTag.LOW_ENERGY)),
                        TargetDevice("HUAWEI Band 9", "D4:8A:39:7E:02:B1", DeviceKind.LE, true, listOf(ProfileTag.LOW_ENERGY)),
                        TargetDevice("SoundCore 2", "18:7F:88:0C:5A:93", DeviceKind.CLASSIC, true, emptyList()),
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
        shoot("hant_01_device_list")
    }

    @Test
    fun about_hant() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BtRadarTheme {
                AboutContent(
                    versionName = "1.1.6",
                    languageLabel = "繁體中文",
                    onBack = {},
                    onDonate = {},
                    onShare = {},
                    onPrivacy = {},
                    onLogs = {},
                    onLanguage = {},
                )
            }
        }
        shoot("hant_05_about")
    }
}
