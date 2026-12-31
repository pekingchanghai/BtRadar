package com.eric.btradar.bt

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** 三路信号来源；界面上的“信号源”文案由字符串资源按当前语言提供 */
enum class SignalSource {
    BLE_GATT,
    BLE_ADV,
    CLASSIC,
}

enum class SourceStatus { IDLE, CONNECTING, ACTIVE, SEARCHING, UNAVAILABLE }

/** 历史采样点：t 为 elapsedRealtime 毫秒，rssi 为平滑后的值 */
data class Sample(val t: Long, val rssi: Float)

data class LocatorState(
    val device: TargetDevice? = null,
    /** 最近一次原始读数（dBm） */
    val raw: Int? = null,
    /** 指数平滑后的读数（dBm） */
    val smooth: Float? = null,
    /** 本次测量中见过的最强读数（dBm） */
    val best: Int? = null,
    val history: List<Sample> = emptyList(),
    val lastUpdateAt: Long = 0L,
    val activeSource: SignalSource? = null,
    val gattStatus: SourceStatus = SourceStatus.IDLE,
    val advStatus: SourceStatus = SourceStatus.IDLE,
    val classicStatus: SourceStatus = SourceStatus.IDLE,
    val running: Boolean = false,
) {
    val hasSignal: Boolean get() = smooth != null
}

/** 读数是否仍然“新鲜”。经典蓝牙搜索每轮约 12 秒，所以容忍时间更长 */
fun LocatorState.isFresh(now: Long): Boolean {
    val s = smooth ?: return false
    val limit = if (activeSource == SignalSource.CLASSIC) 18_000L else 4_000L
    return now - lastUpdateAt < limit && s.isFinite()
}

/**
 * RSSI 定位引擎。所有状态变更都发生在主线程（蓝牙回调先 post 到主线程）。
 *
 * 同时尝试三路来源，谁先给出读数就用谁：
 *  1. BLE GATT：connectGatt 后每 0.5 秒 readRemoteRssi()，最稳、最实时，适合双模耳机等 BLE 设备；
 *  2. BLE 广播：低延迟扫描该地址的广播包，设备还在广播时无需连接即可持续得到 RSSI；
 *  3. 经典蓝牙搜索：若 2.8 秒内 BLE 两路都没结果，则开始经典 discovery，从 ACTION_FOUND 里取 RSSI（约 12 秒/轮）。
 *
 * 注意：系统里「已连接」的经典蓝牙设备通常不会响应 inquiry（不可被发现），只靠经典搜索永远拿不到读数。
 * 很多标成 CLASSIC 的耳机其实是双模（音频走经典、App 控制走 BLE），所以经典类型也会照常开 BLE 广播扫描，
 * 并按地址或名称匹配；一旦扫到它的 BLE 广播，就用这个 LE 地址建立 GATT 轮询 RSSI。
 */
class RssiLocator(context: Context) {

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val manager: BluetoothManager? = app.getSystemService(BluetoothManager::class.java)

    private val _state = MutableStateFlow(LocatorState())
    val state: StateFlow<LocatorState> = _state.asStateFlow()

    private var target: TargetDevice? = null
    private var running = false
    private var lastReadingAt = 0L

    // ---------------- GATT ----------------
    private var gatt: BluetoothGatt? = null
    private var gattConnected = false
    private var gattEverConnected = false
    private var gattFailures = 0
    private var readPending = false

    /** BLE 广播匹配到的设备；它的 LE 地址可能与经典蓝牙地址不同，GATT 优先连它 */
    private var bleDevice: BluetoothDevice? = null

    // ---------------- BLE 广播扫描 ----------------
    private var scanner: BluetoothLeScanner? = null
    private var scanStarted = false

    // ---------------- 经典蓝牙搜索 ----------------
    private var classicStarted = false
    private var receiverRegistered = false
    private var discoveryFailures = 0

    fun start(device: TargetDevice) {
        stop()
        target = device
        running = true
        lastReadingAt = 0L
        gattEverConnected = false
        gattFailures = 0
        discoveryFailures = 0
        bleDevice = null
        _state.value = LocatorState(device = device, running = true)

        val bleScanning = startAdvScan()
        if (device.kind == DeviceKind.CLASSIC) {
            // 系统只缓存了经典类型：先等 BLE 广播（地址或名称匹配）发现它的 LE 入口，再建立 GATT
            _state.update {
                it.copy(gattStatus = if (bleScanning) SourceStatus.SEARCHING else SourceStatus.UNAVAILABLE)
            }
        } else {
            startGatt()
        }
        main.postDelayed(classicFallback, CLASSIC_FALLBACK_DELAY_MS)
    }

    fun stop() {
        running = false
        main.removeCallbacksAndMessages(null)
        stopAdvScan()
        stopClassic()
        closeGatt()
        bleDevice = null
        target = null
        main.removeCallbacks(classicFallback)
        main.removeCallbacks(classicRestart)
        main.removeCallbacks(classicWatchdog)
        _state.update { it.copy(running = false) }
    }

    // ======================= GATT =======================

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            main.post { handleGattState(g, status, newState) }
        }

        override fun onReadRemoteRssi(g: BluetoothGatt, rssi: Int, status: Int) {
            main.post {
                if (!running || g !== gatt) return@post
                readPending = false
                main.removeCallbacks(readTimeout)
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    onReading(SignalSource.BLE_GATT, rssi)
                }
                scheduleRead(READ_INTERVAL_MS)
            }
        }
    }

    private val gattTimeout = Runnable {
        if (!running || gattConnected) return@Runnable
        Log.w(TAG, "GATT connect timeout")
        closeGatt()
        handleGattLost()
    }

    private val gattRetry = Runnable {
        if (running && gatt == null) startGatt()
    }

    private val readTick = Runnable {
        if (!running || !gattConnected) return@Runnable
        val g = gatt ?: return@Runnable
        if (readPending) return@Runnable
        val ok = try {
            g.readRemoteRssi()
        } catch (e: Exception) {
            false
        }
        if (!ok) {
            scheduleRead(800L)
        } else {
            readPending = true
            main.removeCallbacks(readTimeout)
            main.postDelayed(readTimeout, READ_TIMEOUT_MS)
        }
    }

    private val readTimeout = Runnable {
        // 个别机型偶尔丢失 onReadRemoteRssi 回调，超时后继续下一轮，避免卡死
        if (!readPending) return@Runnable
        readPending = false
        scheduleRead(200L)
    }

    private fun startGatt() {
        val dev = target ?: return
        if (!running || gatt != null) return
        val adapter = manager?.adapter
        if (adapter == null) {
            _state.update { it.copy(gattStatus = SourceStatus.UNAVAILABLE) }
            return
        }
        val remote: BluetoothDevice = bleDevice ?: if (dev.kind == DeviceKind.CLASSIC) {
            // 纯经典设备还没有 BLE 线索：保持「搜索中」，等广播匹配到再连（见 handleBleDeviceFound）
            _state.update { it.copy(gattStatus = SourceStatus.SEARCHING) }
            return
        } else {
            adapter.getRemoteDevice(dev.address)
        }
        _state.update { it.copy(gattStatus = SourceStatus.CONNECTING) }
        val g = try {
            // 带 transport 参数的重载在 API 37 被标记为 deprecated，但仍全版本可用；
            // API 37 的新接口 BluetoothGattConnectionSettings 语义不同，这里保持旧调用以兼容各机型。
            @Suppress("DEPRECATION")
            remote.connectGatt(app, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } catch (e: Exception) {
            Log.w(TAG, "connectGatt failed", e)
            null
        }
        if (g == null) {
            gattFailures = MAX_GATT_ATTEMPTS
            _state.update { it.copy(gattStatus = SourceStatus.UNAVAILABLE) }
            return
        }
        gatt = g
        main.removeCallbacks(gattTimeout)
        main.postDelayed(gattTimeout, GATT_CONNECT_TIMEOUT_MS)
    }

    private fun handleGattState(g: BluetoothGatt, status: Int, newState: Int) {
        if (g !== gatt) {
            // 属于已经关闭的旧连接，直接释放
            try {
                g.close()
            } catch (_: Exception) {
            }
            return
        }
        when (newState) {
            BluetoothProfile.STATE_CONNECTED -> {
                main.removeCallbacks(gattTimeout)
                main.removeCallbacks(gattRetry)
                gattConnected = true
                gattEverConnected = true
                gattFailures = 0
                readPending = false
                _state.update { it.copy(gattStatus = SourceStatus.ACTIVE) }
                scheduleRead(0L)
            }

            BluetoothProfile.STATE_DISCONNECTED -> {
                closeGatt()
                if (running) handleGattLost()
            }
        }
    }

    private fun handleGattLost() {
        if (!running) return
        gattFailures++
        if (!gattEverConnected && gattFailures >= MAX_GATT_ATTEMPTS) {
            _state.update { it.copy(gattStatus = SourceStatus.UNAVAILABLE) }
        } else {
            _state.update { it.copy(gattStatus = SourceStatus.SEARCHING) }
            main.removeCallbacks(gattRetry)
            main.postDelayed(gattRetry, GATT_RETRY_DELAY_MS)
        }
    }

    private fun scheduleRead(delayMs: Long) {
        main.removeCallbacks(readTick)
        main.postDelayed(readTick, delayMs)
    }

    private fun closeGatt() {
        main.removeCallbacks(gattTimeout)
        main.removeCallbacks(gattRetry)
        main.removeCallbacks(readTick)
        main.removeCallbacks(readTimeout)
        val g = gatt
        gatt = null
        gattConnected = false
        readPending = false
        if (g != null) {
            try {
                g.disconnect()
            } catch (_: Exception) {
            }
            try {
                g.close()
            } catch (_: Exception) {
            }
        }
    }

    // ======================= BLE 广播扫描 =======================

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val dev = result.device ?: return
            val t = target ?: return
            val exactAddress = dev.address.equals(t.address, ignoreCase = true)
            // 双模耳机的 BLE 地址有时与经典地址不同，退而按广播名称匹配
            val sameName = !exactAddress && nameEquals(advertisedName(result), t.name)
            if (!exactAddress && !sameName) return
            val rssi = result.rssi
            main.post {
                if (!running) return@post
                onReading(SignalSource.BLE_ADV, rssi)
                handleBleDeviceFound(dev, exactAddress)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            Log.w(TAG, "BLE scan failed: $errorCode")
            main.post {
                if (!running) return@post
                if (errorCode != SCAN_FAILED_ALREADY_STARTED) {
                    scanStarted = false
                    _state.update { it.copy(advStatus = SourceStatus.UNAVAILABLE) }
                }
            }
        }
    }

    private fun startAdvScan(): Boolean {
        val adapter = manager?.adapter
        val sc: BluetoothLeScanner? = try {
            adapter?.bluetoothLeScanner
        } catch (e: Exception) {
            null
        }
        if (sc == null) {
            _state.update { it.copy(advStatus = SourceStatus.UNAVAILABLE) }
            return false
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setReportDelay(0L)
            .build()
        return try {
            // 不设过滤器，自行按地址 / 名称匹配：避免设备使用可解析私有地址或 LE 地址与经典地址不同时漏掉
            sc.startScan(null, settings, scanCallback)
            scanner = sc
            scanStarted = true
            _state.update { it.copy(advStatus = SourceStatus.SEARCHING) }
            true
        } catch (e: Exception) {
            Log.w(TAG, "startScan failed", e)
            scanStarted = false
            scanner = null
            _state.update { it.copy(advStatus = SourceStatus.UNAVAILABLE) }
            false
        }
    }

    /** 收到匹配的 BLE 广播：记下这个 LE 设备；若是经典类型或之前没连上，就用它发起 / 重试 GATT */
    private fun handleBleDeviceFound(dev: BluetoothDevice, exactAddress: Boolean) {
        val cur = bleDevice
        val accept = when {
            exactAddress -> cur == null || !cur.address.equals(dev.address, ignoreCase = true)
            cur == null -> true
            else -> false
        }
        if (!accept) return
        bleDevice = dev
        if (gatt == null && gattFailures < MAX_GATT_ATTEMPTS) startGatt()
    }

    private fun advertisedName(result: ScanResult): String? {
        val fromRecord = result.scanRecord?.deviceName
        if (!fromRecord.isNullOrBlank()) return fromRecord
        return try {
            result.device?.name
        } catch (_: Exception) {
            null
        }
    }

    private fun nameEquals(a: String?, b: String?): Boolean {
        val x = a?.trim()?.lowercase().orEmpty()
        val y = b?.trim()?.lowercase().orEmpty()
        return x.isNotEmpty() && x == y
    }

    private fun stopAdvScan() {
        val sc = scanner
        scanner = null
        if (sc != null && scanStarted) {
            try {
                sc.stopScan(scanCallback)
            } catch (_: Exception) {
            }
        }
        scanStarted = false
    }

    // ======================= 经典蓝牙搜索 =======================

    private val classicFallback = Runnable {
        if (running && lastReadingAt == 0L && !classicStarted) startClassic()
    }

    private val classicRestart = Runnable { launchDiscovery() }

    /** 个别机型 startDiscovery 返回 true 后既不广播 ACTION_FOUND 也不广播 FINISHED，超时兜底重启 */
    private val classicWatchdog: Runnable = object : Runnable {
        override fun run() {
            if (!running || !classicStarted) return
            val discovering = try {
                manager?.adapter?.isDiscovering == true
            } catch (_: Exception) {
                false
            }
            if (discovering) {
                main.postDelayed(this, CLASSIC_WATCHDOG_MS)
            } else {
                launchDiscovery()
            }
        }
    }

    private val classicReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val d = intent.bluetoothDeviceExtra()
                    val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
                    if (d != null && rssi != Short.MIN_VALUE.toInt() && running &&
                        d.address.equals(target?.address, ignoreCase = true)
                    ) {
                        onReading(SignalSource.CLASSIC, rssi)
                    }
                }

                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    if (running && classicStarted) {
                        main.removeCallbacks(classicRestart)
                        main.postDelayed(classicRestart, CLASSIC_RETRY_DELAY_MS)
                    }
                }
            }
        }
    }

    private fun startClassic() {
        val dev = target ?: return
        if (!running || classicStarted) return
        if (dev.kind == DeviceKind.LE) {
            _state.update { it.copy(classicStatus = SourceStatus.UNAVAILABLE) }
            return
        }
        if (manager?.adapter == null) {
            _state.update { it.copy(classicStatus = SourceStatus.UNAVAILABLE) }
            return
        }
        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_FOUND)
                addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            }
            try {
                ContextCompat.registerReceiver(app, classicReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
                receiverRegistered = true
            } catch (e: Exception) {
                Log.w(TAG, "registerReceiver failed", e)
            }
        }
        classicStarted = true
        _state.update { it.copy(classicStatus = SourceStatus.SEARCHING) }
        launchDiscovery()
    }

    @SuppressLint("MissingPermission")
    private fun launchDiscovery() {
        if (!running || !classicStarted) return
        main.removeCallbacks(classicRestart)
        main.removeCallbacks(classicWatchdog)
        val adapter = manager?.adapter
        if (adapter == null) {
            _state.update { it.copy(classicStatus = SourceStatus.UNAVAILABLE) }
            return
        }
        val ok = try {
            if (adapter.isDiscovering) adapter.cancelDiscovery()
            adapter.startDiscovery()
        } catch (e: Exception) {
            Log.w(TAG, "startDiscovery failed", e)
            false
        }
        if (ok) {
            discoveryFailures = 0
            main.postDelayed(classicWatchdog, CLASSIC_WATCHDOG_MS)
        } else {
            discoveryFailures++
            if (discoveryFailures >= MAX_DISCOVERY_FAILURES) {
                // 权限被拒或机型限制：不再无限重试，明确显示这一路不可用
                _state.update { it.copy(classicStatus = SourceStatus.UNAVAILABLE) }
            } else {
                main.postDelayed(classicRestart, 1500L)
            }
        }
    }

    private fun stopClassic() {
        main.removeCallbacks(classicFallback)
        main.removeCallbacks(classicRestart)
        main.removeCallbacks(classicWatchdog)
        if (classicStarted) {
            classicStarted = false
            try {
                manager?.adapter?.cancelDiscovery()
            } catch (_: Exception) {
            }
        }
        if (receiverRegistered) {
            receiverRegistered = false
            try {
                app.unregisterReceiver(classicReceiver)
            } catch (_: Exception) {
            }
        }
    }

    // ======================= 读数处理 =======================

    private fun onReading(source: SignalSource, rssi: Int) {
        if (!running) return
        if (rssi >= 0 || rssi <= -127) return // 无效读数
        val now = SystemClock.elapsedRealtime()
        // BLE 广播在高刷新率下每秒可能上报几十次，这里统一限流，避免 UI 过度重组
        if (lastReadingAt != 0L && now - lastReadingAt < MIN_SAMPLE_GAP_MS) return
        val prev = _state.value
        val smooth: Float = if (prev.smooth == null || now - prev.lastUpdateAt > SMOOTH_RESET_GAP_MS) {
            rssi.toFloat()
        } else {
            prev.smooth + SMOOTH_ALPHA * (rssi - prev.smooth)
        }
        val history = ArrayList<Sample>(prev.history.size + 1)
        for (s in prev.history) {
            if (now - s.t <= HISTORY_WINDOW_MS) history.add(s)
        }
        history.add(Sample(now, smooth))
        while (history.size > HISTORY_MAX) history.removeAt(0)

        lastReadingAt = now
        // BLE 已经能给出读数时，不再跑经典搜索（inquiry 会干扰音频并额外耗电）
        if (source != SignalSource.CLASSIC && classicStarted) stopClassic()

        _state.update {
            it.copy(
                raw = rssi,
                smooth = smooth,
                best = maxOf(it.best ?: rssi, rssi),
                history = history,
                lastUpdateAt = now,
                activeSource = source,
                gattStatus = if (source == SignalSource.BLE_GATT) SourceStatus.ACTIVE else it.gattStatus,
                advStatus = if (source == SignalSource.BLE_ADV) SourceStatus.ACTIVE else it.advStatus,
                classicStatus = when {
                    source == SignalSource.CLASSIC -> SourceStatus.ACTIVE
                    classicStarted -> it.classicStatus
                    else -> it.classicStatus.takeIf { s -> s != SourceStatus.SEARCHING && s != SourceStatus.ACTIVE }
                        ?: SourceStatus.IDLE
                },
            )
        }
    }

    private companion object {
        const val TAG = "RssiLocator"
        const val READ_INTERVAL_MS = 500L
        const val READ_TIMEOUT_MS = 2500L
        const val GATT_CONNECT_TIMEOUT_MS = 6000L
        const val GATT_RETRY_DELAY_MS = 1500L
        const val MAX_GATT_ATTEMPTS = 3
        const val CLASSIC_FALLBACK_DELAY_MS = 2800L
        const val CLASSIC_RETRY_DELAY_MS = 900L
        const val MAX_DISCOVERY_FAILURES = 5
        const val CLASSIC_WATCHDOG_MS = 16_000L
        const val HISTORY_WINDOW_MS = 60_000L
        const val HISTORY_MAX = 240
        const val MIN_SAMPLE_GAP_MS = 120L
        const val SMOOTH_ALPHA = 0.30f
        const val SMOOTH_RESET_GAP_MS = 4500L
    }
}

private fun Intent.bluetoothDeviceExtra(): BluetoothDevice? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
    } else {
        @Suppress("DEPRECATION")
        getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
    }
