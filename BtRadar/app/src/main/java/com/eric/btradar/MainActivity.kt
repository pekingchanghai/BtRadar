package com.eric.btradar

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eric.btradar.bt.TargetDevice
import com.eric.btradar.ui.AboutScreen
import com.eric.btradar.ui.DeviceListScreen
import com.eric.btradar.ui.DonateScreen
import com.eric.btradar.ui.LogScreen
import com.eric.btradar.ui.PrivacyScreen
import com.eric.btradar.ui.RadarScreen
import com.eric.btradar.ui.theme.Bg
import com.eric.btradar.ui.theme.BtRadarTheme
import com.eric.btradar.util.AppConfig
import com.eric.btradar.util.AppLocale
import com.eric.btradar.util.DiagLog

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        // 应用内选择的语言在这里生效；"跟随系统" 时原样返回
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            BtRadarTheme {
                App(viewModel, onRecreate = { recreate() })
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // 从后台回到前台：若仍在定位页则恢复测量与提示音
        viewModel.onAppForeground()
    }

    override fun onStop() {
        super.onStop()
        // 退到后台：停止 GATT / 扫描 / 提示音，省电
        viewModel.onAppBackground()
    }
}

/** 当前系统版本下需要的运行时权限 */
fun requiredBtPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

fun hasBtPermissions(context: Context): Boolean =
    requiredBtPermissions().all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

private fun readVersionName(context: Context): String = try {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName
        ?: AppConfig.FALLBACK_VERSION
} catch (_: Exception) {
    AppConfig.FALLBACK_VERSION
}

/** 设备列表页之上打开的二级页面 */
private enum class Overlay { ABOUT, DONATE, PRIVACY, LOGS }

/** 应用内的页面状态；depth 用于决定前进 / 后退的滑动方向 */
private sealed interface Screen {
    val depth: Int

    data object List : Screen {
        override val depth = 0
    }

    data class Radar(val device: TargetDevice) : Screen {
        override val depth = 1
    }

    data object About : Screen {
        override val depth = 1
    }

    data object Donate : Screen {
        override val depth = 2
    }

    data object Privacy : Screen {
        override val depth = 2
    }

    data object Logs : Screen {
        override val depth = 2
    }
}

@Composable
fun App(vm: MainViewModel, onRecreate: () -> Unit = {}) {
    val selected by vm.selected.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var overlay by rememberSaveable { mutableStateOf<Overlay?>(null) }
    // 打赏页可能是从「关于」进的，也可能是从首页标题旁的入口进的，返回时回到来的地方
    var donateFromAbout by rememberSaveable { mutableStateOf(false) }
    val versionName = remember { readVersionName(context) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        // 页面由设备列表页的轮询自动感知；这里只把结果写入诊断日志
        DiagLog.i(
            "App",
            "permission result: " + result.entries.joinToString(", ") { "${it.key.substringAfterLast('.')}=${it.value}" } +
                " (hasBtPermissions=${hasBtPermissions(context)})",
        )
    }

    val enableBluetoothLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        DiagLog.i("App", "enable Bluetooth request finished: resultCode=${result.resultCode}, enabled=${vm.isBluetoothEnabled()}")
    }

    BackHandler(enabled = overlay != null || selected != null) {
        when (overlay) {
            Overlay.ABOUT -> overlay = null
            Overlay.DONATE -> overlay = if (donateFromAbout) Overlay.ABOUT else null
            Overlay.PRIVACY, Overlay.LOGS -> overlay = Overlay.ABOUT
            null -> vm.closeRadar()
        }
    }

    val screen: Screen = when {
        overlay == Overlay.ABOUT -> Screen.About
        overlay == Overlay.DONATE -> Screen.Donate
        overlay == Overlay.PRIVACY -> Screen.Privacy
        overlay == Overlay.LOGS -> Screen.Logs
        selected != null -> Screen.Radar(selected!!)
        else -> Screen.List
    }

    AnimatedContent(
        targetState = screen,
        transitionSpec = {
            val forward = targetState.depth >= initialState.depth
            if (forward) {
                (slideInHorizontally(tween(300)) { it } + fadeIn(tween(300))) togetherWith
                    (slideOutHorizontally(tween(300)) { -it / 5 } + fadeOut(tween(200)))
            } else {
                (slideInHorizontally(tween(300)) { -it / 5 } + fadeIn(tween(250))) togetherWith
                    (slideOutHorizontally(tween(300)) { it } + fadeOut(tween(200)))
            }
        },
        label = "screen",
        modifier = Modifier
            .fillMaxSize()
            .background(Bg),
    ) { target ->
        when (target) {
            Screen.List -> DeviceListScreen(
                vm = vm,
                onRequestPermissions = { permissionLauncher.launch(requiredBtPermissions()) },
                onEnableBluetooth = {
                    try {
                        enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                    } catch (_: Exception) {
                    }
                },
                onOpenAbout = { overlay = Overlay.ABOUT },
                onOpenDonate = {
                    donateFromAbout = false
                    overlay = Overlay.DONATE
                },
            )

            is Screen.Radar -> RadarScreen(vm = vm, device = target.device)

            Screen.About -> AboutScreen(
                versionName = versionName,
                onBack = { overlay = null },
                onDonate = {
                    donateFromAbout = true
                    overlay = Overlay.DONATE
                },
                onPrivacy = { overlay = Overlay.PRIVACY },
                onLogs = { overlay = Overlay.LOGS },
                onSelectLanguage = { tag ->
                    AppLocale.setTag(context, tag)
                    onRecreate()
                },
            )

            Screen.Donate -> DonateScreen(
                onBack = { overlay = if (donateFromAbout) Overlay.ABOUT else null },
            )

            Screen.Privacy -> PrivacyScreen(onBack = { overlay = Overlay.ABOUT })

            Screen.Logs -> LogScreen(onBack = { overlay = Overlay.ABOUT })
        }
    }
}
