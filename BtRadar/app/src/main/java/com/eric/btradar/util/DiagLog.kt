package com.eric.btradar.util

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 应用内诊断日志：
 *  - 环形缓存在内存中（最多 [MAX_LINES] 行），同时追加写入 filesDir/dx-diag.log（超过 [MAX_FILE_BYTES] 时截断）；
 *  - 每次写入也会打到 logcat（tag = BtRadar），方便 adb 抓取；
 *  - 供「关于 → 诊断日志」页面查看 / 复制 / 分享，用于排查“蓝牙已连接但无信号”等问题。
 *
 * 注意：日志只保存在本机，不联网；分享时可能包含附近蓝牙设备的名称与地址。
 */
object DiagLog {

    private const val LOG_TAG = "BtRadar"
    private const val FILE_NAME = "diag.log"
    private const val MAX_LINES = 4000
    private const val MAX_FILE_BYTES = 512 * 1024L

    private val lock = Any()
    private val lines = ArrayDeque<String>()
    private val timeFormat = ThreadLocal.withInitial { SimpleDateFormat("HH:mm:ss.SSS", Locale.US) }

    private var logFile: File? = null
    private var initialized = false

    /** 在 Application/ViewModel 启动时调用一次；重复调用无副作用 */
    fun init(context: Context) {
        synchronized(lock) {
            if (initialized) return
            val app = context.applicationContext
            val f = File(app.filesDir, FILE_NAME)
            logFile = f
            try {
                if (f.exists() && f.length() > 0) {
                    f.readLines().takeLast(MAX_LINES).forEach { lines.addLast(it) }
                }
            } catch (_: Exception) {
            }
            initialized = true
            append("I", "Diag", "===== BtRadar 诊断日志开始 · pid=${Process.myPid()} =====")
            logSystemSnapshot(app)
        }
    }

    fun i(tag: String, msg: String) = append("I", tag, msg)

    fun w(tag: String, msg: String) = append("W", tag, msg)

    /** 当前全部日志文本；未初始化或已清空时返回空字符串 */
    fun snapshot(): String = synchronized(lock) { lines.joinToString("\n") }

    fun clear() {
        synchronized(lock) {
            lines.clear()
            val f = logFile
            if (f != null) {
                try {
                    if (f.exists()) f.writeText("")
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun append(level: String, tag: String, msg: String) {
        val line = "${timeFormat.get()?.format(Date()) ?: ""} $level/$tag: $msg"
        try {
            Log.println(if (level == "W") Log.WARN else Log.INFO, LOG_TAG, "$tag: $msg")
        } catch (_: Exception) {
        }
        synchronized(lock) {
            lines.addLast(line)
            while (lines.size > MAX_LINES) lines.removeFirst()
            val f = logFile
            if (f != null) {
                try {
                    f.appendText(line + "\n")
                    if (f.length() > MAX_FILE_BYTES) {
                        // 文件过大时只用内存里保留的最近日志重写，避免无限增长
                        val keep = lines.takeLast(MAX_LINES / 2).joinToString("\n", postfix = "\n")
                        f.writeText(keep)
                    }
                } catch (_: Exception) {
                }
            }
        }
    }

    // ---------------- 系统状态快照 ----------------

    @Suppress("DEPRECATION")
    private fun logSystemSnapshot(ctx: Context) {
        val pkg = try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        } catch (_: Exception) {
            null
        }
        val versionName = pkg?.versionName ?: "?"
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkg?.longVersionCode ?: -1L
        } else {
            @Suppress("DEPRECATION")
            (pkg?.versionCode ?: -1).toLong()
        }
        val debuggable = (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        i("Diag", "app: version=$versionName ($versionCode) debuggable=$debuggable locale=${Locale.getDefault().toLanguageTag()}")
        i(
            "Diag",
            "device: ${Build.MANUFACTURER} ${Build.MODEL} (device=${Build.DEVICE}) " +
                "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) incremental=${Build.VERSION.INCREMENTAL}",
        )
        val rom = romVersion()
        if (rom.isNotEmpty()) i("Diag", "rom: $rom")

        // 权限
        val perms = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_SCAN)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
            }
        }
        i("Diag", "permissions: " + perms.joinToString(", ") { "${it.substringAfterLast('.')}=${grantState(ctx, it)}" })

        // 定位服务状态：Android 11 及以下 BLE 扫描 / 经典搜索强依赖系统定位开关
        val locEnabled = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                ctx.getSystemService(LocationManager::class.java)?.isLocationEnabled == true
            } else {
                Settings.Secure.getInt(ctx.contentResolver, Settings.Secure.LOCATION_MODE, 0) != 0
            }
        } catch (_: Exception) {
            null
        }
        val gps = providerEnabled(ctx, LocationManager.GPS_PROVIDER)
        val network = providerEnabled(ctx, LocationManager.NETWORK_PROVIDER)
        val mode = try {
            Settings.Secure.getInt(ctx.contentResolver, Settings.Secure.LOCATION_MODE, -1)
        } catch (_: Exception) {
            -1
        }
        i("Diag", "location: enabled=$locEnabled gpsProvider=$gps networkProvider=$network locationMode=$mode")

        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.R) {
            val fine = grantState(ctx, Manifest.permission.ACCESS_FINE_LOCATION)
            if (fine != "granted" || locEnabled == false) {
                w(
                    "Diag",
                    "⚠ Android 11 及以下：定位权限=$fine、系统定位开关=$locEnabled；" +
                        "任一不满足时 BLE 扫描与经典蓝牙搜索都不会返回任何结果（常见无信号原因）",
                )
            }
        }

        // 蓝牙适配器能力
        val adapter = try {
            ctx.getSystemService(BluetoothManager::class.java)?.adapter
        } catch (_: Exception) {
            null
        }
        if (adapter == null) {
            w("Diag", "bluetooth: adapter=null（设备可能不支持蓝牙）")
            return
        }
        val pm = ctx.packageManager
        val leFeature = pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
        i(
            "Diag",
            "bluetooth: adapterState=${adapter.stateName()} isEnabled=${safe { adapter.isEnabled }} " +
                "isDiscovering=${safe { adapter.isDiscovering }} leFeature=$leFeature " +
                "multiAdvertisement=${safe { adapter.isMultipleAdvertisementSupported }} " +
                "leExtendedAdvertising=${safe { adapter.isLeExtendedAdvertisingSupported }} " +
                "le2mPhy=${safe { adapter.isLe2MPhySupported }} " +
                "offloadedScanBatching=${safe { adapter.isOffloadedScanBatchingSupported }} " +
                "offloadedFiltering=${safe { adapter.isOffloadedFilteringSupported }}",
        )
    }

    private fun grantState(ctx: Context, permission: String): String = try {
        if (ContextCompat.checkSelfPermission(ctx, permission) == PackageManager.PERMISSION_GRANTED) "granted" else "denied"
    } catch (e: Exception) {
        "err(${e.javaClass.simpleName})"
    }

    private fun providerEnabled(ctx: Context, name: String): Any? = try {
        ctx.getSystemService(LocationManager::class.java)?.isProviderEnabled(name)
    } catch (_: Exception) {
        null
    }

    private fun romVersion(): String {
        // MIUI / HyperOS / EMUI 版本号（隐藏系统属性，读不到就忽略）
        val props = listOf(
            "ro.miui.ui.version.name",
            "ro.mi.os.version.name",
            "ro.build.version.emui",
            "ro.build.version.opporom",
            "ro.vivo.os.version",
        )
        return try {
            val clazz = Class.forName("android.os.SystemProperties")
            val get = clazz.getMethod("get", String::class.java)
            props.mapNotNull { key ->
                val v = get.invoke(null, key) as? String
                if (!v.isNullOrBlank()) "$key=$v" else null
            }.joinToString(" ")
        } catch (_: Exception) {
            ""
        }
    }

    private inline fun safe(block: () -> Any?): Any? = try {
        block()
    } catch (_: Exception) {
        "err"
    }

    private fun BluetoothAdapter.stateName(): String = try {
        when (state) {
            10 -> "OFF"
            11 -> "TURNING_ON"
            12 -> "ON"
            13 -> "TURNING_OFF"
            else -> "STATE_$state"
        }
    } catch (_: Exception) {
        "err"
    }
}
