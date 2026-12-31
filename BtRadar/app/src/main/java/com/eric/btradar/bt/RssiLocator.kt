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
import com.eric.btradar.util.DiagLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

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

    // ---------------- 诊断日志计数（供 DiagTick / DiagHint 汇总） ----------------
    private var diagStartAt = 0L
    private var diagHintLogged = false
    private var lastLoggedSource: SignalSource? = null
    private var gattConnectAttempts = 0
    private var gattReadRequests = 0
    private var gattReadOk = 0
    private var gattReadFail = 0
    private var gattReadTimeouts = 0
    private var gattLastCallback = "none"
    private var classicRounds = 0
    private var classicFoundAny = 0
    private var classicFoundTarget = 0
    private val classicSeen = HashMap<String, String>()
    private val scanResultsTotal = AtomicInteger(0)
    private val scanAddrMatches = AtomicInteger(0)
    private val scanNameMatches = AtomicInteger(0)
    private val scanSeen = ConcurrentHashMap<String, String>()

    fun start(device: TargetDevice) {
        stop()
        target = device
        running = true
        lastReadingAt = 0L
        gattEverConnected = false
        gattFailures = 0
        discoveryFailures = 0
        bleDevice = null
        diagStartAt = SystemClock.elapsedRealtime()
        diagHintLogged = false
        lastLoggedSource = null
        gattConnectAttempts = 0
        gattReadRequests = 0
        gattReadOk = 0
        gattReadFail = 0
        gattReadTimeouts = 0
        gattLastCallback = "none"
        classicRounds = 0
        classicFoundAny = 0
        classicFoundTarget = 0
        classicSeen.clear()
        scanSeen.clear()
        scanResultsTotal.set(0)
        scanAddrMatches.set(0)
        scanNameMatches.set(0)
        _state.value = LocatorState(device = device, running = true)

        DiagLog.i(TAG, "===== start locating =====")
        DiagLog.i(
            TAG,
            "target: name=\"${device.name}\" addr=${device.address} kind=${device.kind} bonded=${device.bonded} " +
                "connectedProfiles=${device.connectedProfiles}",
        )
        logTargetDetails(device)

        startDiagTick()
        startAdvScan()
        // 经典类型也直接尝试用该地址发起 LE GATT（双模耳机的 BLE 地址可能与经典地址相同），失败状态会记入日志
        startGatt()
        main.postDelayed(classicFallback, CLASSIC_FALLBACK_DELAY_MS)
    }

    fun stop() {
        if (running || gatt != null || scanStarted || classicStarted) {
            val elapsed = if (diagStartAt != 0L) (SystemClock.elapsedRealtime() - diagStartAt) / 1000 else 0
            DiagLog.i(
                TAG,
                "stop locating: elapsed=${elapsed}s gatt=${_state.value.gattStatus} adv=${_state.value.advStatus} " +
                    "classic=${_state.value.classicStatus} source=${_state.value.activeSource}",
            )
        }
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
            DiagLog.i(
                TAG,
                "GATT onConnectionStateChange addr=${safeDeviceAddress(g)} status=$status(${gattStatusName(status)}) " +
                    "newState=${profileStateName(newState)}",
            )
            main.post { handleGattState(g, status, newState) }
        }

        override fun onReadRemoteRssi(g: BluetoothGatt, rssi: Int, status: Int) {
            main.post {
                if (!running || g !== gatt) return@post
                readPending = false
                main.removeCallbacks(readTimeout)
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    gattReadOk++
                    if (gattReadOk == 1 || gattReadOk % 40 == 0) {
                        DiagLog.i(TAG, "GATT readRemoteRssi ok #$gattReadOk: rssi=$rssi dBm (fail=$gattReadFail timeout=$gattReadTimeouts)")
                    }
                    onReading(SignalSource.BLE_GATT, rssi)
                } else {
                    gattReadFail++
                    DiagLog.w(TAG, "GATT readRemoteRssi failed status=$status(${gattStatusName(status)}) rssi=$rssi (ok=$gattReadOk fail=$gattReadFail)")
                }
                scheduleRead(READ_INTERVAL_MS)
            }
        }
    }

    private val gattTimeout = Runnable {
        if (!running || gattConnected) return@Runnable
        DiagLog.w(TAG, "GATT connect timeout ${GATT_CONNECT_TIMEOUT_MS}ms (attempts=$gattConnectAttempts, failures=$gattFailures)")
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
        gattReadRequests++
        val ok = try {
            g.readRemoteRssi()
        } catch (e: Exception) {
            if (gattReadRequests <= 3) DiagLog.w(TAG, "readRemoteRssi threw ${e.javaClass.simpleName}: ${e.message}")
            false
        }
        if (!ok) {
            if (gattReadRequests <= 3 || gattReadRequests % 25 == 0) {
                DiagLog.w(TAG, "readRemoteRssi returned false (request #$gattReadRequests, ok=$gattReadOk fail=$gattReadFail)")
            }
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
        gattReadTimeouts++
        if (gattReadTimeouts <= 3 || gattReadTimeouts % 20 == 0) {
            DiagLog.w(TAG, "GATT readRemoteRssi callback timeout #$gattReadTimeouts (ok=$gattReadOk fail=$gattReadFail)")
        }
        scheduleRead(200L)
    }

    /** 每 5 秒汇总一次三路状态与计数，日志里能直接看到“扫描在跑但没有结果”还是“收不到任何广播” */
    private val diagTick = object : Runnable {
        override fun run() {
            if (!running) return
            val elapsedMs = SystemClock.elapsedRealtime() - diagStartAt
            val st = _state.value
            DiagLog.i(
                "DiagTick",
                "t=${elapsedMs / 1000}s gatt=${st.gattStatus}[attempts=$gattConnectAttempts req=$gattReadRequests ok=$gattReadOk " +
                    "fail=$gattReadFail timeout=$gattReadTimeouts lastCallback=$gattLastCallback] " +
                    "adv=${st.advStatus}[results=${scanResultsTotal.get()} unique=${scanSeen.size} " +
                    "addrMatch=${scanAddrMatches.get()} nameMatch=${scanNameMatches.get()}] " +
                    "classic=${st.classicStatus}[rounds=$classicRounds foundAny=$classicFoundAny " +
                    "foundTarget=$classicFoundTarget failures=$discoveryFailures isDiscovering=${safeIsDiscovering()}] " +
                    "lastReadingAgo=${if (lastReadingAt == 0L) "never" else "${SystemClock.elapsedRealtime() - lastReadingAt}ms"} " +
                    "source=${st.activeSource}",
            )
            if (!diagHintLogged && elapsedMs >= DIAG_HINT_AFTER_MS && lastReadingAt == 0L) {
                diagHintLogged = true
                DiagLog.w("DiagHint", buildHint())
            }
            main.postDelayed(this, DIAG_TICK_MS)
        }
    }

    private fun startDiagTick() {
        main.removeCallbacks(diagTick)
        main.postDelayed(diagTick, DIAG_TICK_MS)
    }

    /** [DIAG_HINT_AFTER_MS] 内仍无读数时，按计数给出自动判断，便于直接从日志定位该查哪一类原因 */
    private fun buildHint(): String {
        val st = _state.value
        val results = scanResultsTotal.get()
        val parts = ArrayList<String>()
        parts.add("${DIAG_HINT_AFTER_MS / 1000} 秒内没有任何 RSSI 读数（gatt=${st.gattStatus}, adv=${st.advStatus}, classic=${st.classicStatus}）")
        if (results == 0 && classicFoundAny == 0) {
            parts.add("BLE 扫描与经典搜索都没有发现任何设备：优先检查系统定位开关/定位权限（Android 11 及以下必需）、附近设备权限、系统是否限制扫描")
        } else if (results > 0 && scanAddrMatches.get() == 0 && scanNameMatches.get() == 0) {
            parts.add(
                "BLE 扫描能收到 $results 个广播（${scanSeen.size} 个不同设备）但地址/名称都没有匹配到目标：" +
                    "目标设备很可能没有在广播 BLE，或广播名称与系统记录不一致（对照上方 BLE-adv scan result 列表）",
            )
        } else if (scanAddrMatches.get() + scanNameMatches.get() > 0) {
            parts.add("BLE 广播已匹配到目标但还没有读数：检查上方 GATT 连接的状态码")
        }
        if (classicFoundAny > 0 && classicFoundTarget == 0) {
            parts.add("经典搜索能发现 $classicFoundAny 个其它设备但从未发现目标：已连接的经典设备通常不响应 inquiry（不可发现）")
        }
        if (discoveryFailures > 0) {
            parts.add("startDiscovery 已失败 $discoveryFailures 次：可能缺少定位权限/定位开关关闭/系统限制")
        }
        parts.add(
            "GATT: attempts=$gattConnectAttempts req=$gattReadRequests ok=$gattReadOk fail=$gattReadFail " +
                "timeout=$gattReadTimeouts lastCallback=$gattLastCallback",
        )
        return parts.joinToString("；")
    }

    private fun logTargetDetails(device: TargetDevice) {
        val adapter = manager?.adapter
        if (adapter == null) {
            DiagLog.w(TAG, "adapter=null; cannot inspect target BluetoothDevice")
            return
        }
        val adapterState = runCatching { adapter.state }.getOrNull()
        DiagLog.i(
            TAG,
            "adapter: state=${adapterState?.let { adapterStateName(it) }} " +
                "enabled=${runCatching { adapter.isEnabled }.getOrNull()} " +
                "discovering=${runCatching { adapter.isDiscovering }.getOrNull()} " +
                "name=\"${runCatching { adapter.name }.getOrNull().orEmpty()}\"",
        )
        try {
            val d = adapter.getRemoteDevice(device.address)
            val uuids = runCatching { d.uuids?.joinToString(",") { it.uuid.toString().take(8) } }.getOrNull()
            DiagLog.i(
                TAG,
                "remote device: type=${d.type}(${deviceTypeName(d.type)}) bondState=${d.bondState}(${bondStateName(d.bondState)}) " +
                    "uuids=[${uuids.orEmpty()}]",
            )
        } catch (e: Exception) {
            DiagLog.w(TAG, "inspect remote device failed: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    private fun safeIsDiscovering(): Any? = try {
        manager?.adapter?.isDiscovering
    } catch (_: Exception) {
        null
    }

    private fun startGatt() {
        val dev = target ?: return
        if (!running || gatt != null) return
        val adapter = manager?.adapter
        if (adapter == null) {
            DiagLog.w(TAG, "startGatt: adapter=null -> UNAVAILABLE")
            _state.update { it.copy(gattStatus = SourceStatus.UNAVAILABLE) }
            return
        }
        val fromAdv = bleDevice != null
        val remote: BluetoothDevice = bleDevice ?: try {
            adapter.getRemoteDevice(dev.address)
        } catch (e: Exception) {
            DiagLog.w(TAG, "startGatt: getRemoteDevice(${dev.address}) threw ${e.javaClass.simpleName}: ${e.message}")
            gattFailures = MAX_GATT_ATTEMPTS
            _state.update { it.copy(gattStatus = SourceStatus.UNAVAILABLE) }
            return
        }
        val source = when {
            fromAdv -> "BLE adv matched device"
            dev.kind == DeviceKind.CLASSIC -> "direct classic address (LE probe)"
            else -> "target device address"
        }
        gattConnectAttempts++
        gattLastCallback = "none"
        DiagLog.i(
            TAG,
            "GATT connect #$gattConnectAttempts -> addr=${remote.address} source=[$source] transport=LE timeout=${GATT_CONNECT_TIMEOUT_MS}ms",
        )
        _state.update { it.copy(gattStatus = SourceStatus.CONNECTING) }
        val g = try {
            // 带 transport 参数的重载在 API 37 被标记为 deprecated，但仍全版本可用；
            // API 37 的新接口 BluetoothGattConnectionSettings 语义不同，这里保持旧调用以兼容各机型。
            @Suppress("DEPRECATION")
            remote.connectGatt(app, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
        } catch (e: Exception) {
            DiagLog.w(TAG, "connectGatt threw ${e.javaClass.simpleName}: ${e.message}")
            Log.w(TAG, "connectGatt failed", e)
            null
        }
        if (g == null) {
            DiagLog.w(TAG, "connectGatt returned null -> UNAVAILABLE (attempt #$gattConnectAttempts)")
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
            DiagLog.w(
                TAG,
                "ignoring GATT callback from stale connection addr=${safeDeviceAddress(g)} " +
                    "status=$status(${gattStatusName(status)}) newState=${profileStateName(newState)}",
            )
            // 属于已经关闭的旧连接，直接释放
            try {
                g.close()
            } catch (_: Exception) {
            }
            return
        }
        gattLastCallback = "status=$status(${gattStatusName(status)}) state=${profileStateName(newState)}"
        when (newState) {
            BluetoothProfile.STATE_CONNECTED -> {
                main.removeCallbacks(gattTimeout)
                main.removeCallbacks(gattRetry)
                gattConnected = true
                gattEverConnected = true
                gattFailures = 0
                readPending = false
                DiagLog.i(
                    TAG,
                    "GATT connected addr=${safeDeviceAddress(g)} status=$status(${gattStatusName(status)}) (attempt #$gattConnectAttempts)",
                )
                _state.update { it.copy(gattStatus = SourceStatus.ACTIVE) }
                scheduleRead(0L)
            }

            BluetoothProfile.STATE_DISCONNECTED -> {
                DiagLog.w(
                    TAG,
                    "GATT disconnected addr=${safeDeviceAddress(g)} status=$status(${gattStatusName(status)}) " +
                        "everConnected=$gattEverConnected failures=$gattFailures",
                )
                closeGatt()
                if (running) handleGattLost()
            }

            else -> DiagLog.i(TAG, "GATT state=${profileStateName(newState)} status=$status(${gattStatusName(status)})")
        }
    }

    private fun handleGattLost() {
        if (!running) return
        gattFailures++
        if (!gattEverConnected && gattFailures >= MAX_GATT_ATTEMPTS) {
            gattLastCallback = "gave up after $gattFailures attempts"
            DiagLog.w(TAG, "GATT giving up after $gattFailures failed attempts -> UNAVAILABLE")
            _state.update { it.copy(gattStatus = SourceStatus.UNAVAILABLE) }
        } else {
            DiagLog.i(TAG, "GATT retry in ${GATT_RETRY_DELAY_MS}ms (failure #$gattFailures/$MAX_GATT_ATTEMPTS, everConnected=$gattEverConnected)")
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
        if (g != null) DiagLog.i(TAG, "closeGatt addr=${safeDeviceAddress(g)} connected=$gattConnected")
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
            val name = advertisedName(result)
            val exactAddress = dev.address.equals(t.address, ignoreCase = true)
            // 双模耳机的 BLE 地址有时与经典地址不同，退而按广播名称匹配
            val sameName = !exactAddress && nameEquals(name, t.name)
            scanResultsTotal.incrementAndGet()
            logAdvertiser(dev.address, name, result)
            if (exactAddress) scanAddrMatches.incrementAndGet()
            if (sameName) scanNameMatches.incrementAndGet()
            if (!exactAddress && !sameName) return
            if (scanAddrMatches.get() + scanNameMatches.get() <= 2) {
                DiagLog.i(
                    TAG,
                    "BLE adv matched by ${if (exactAddress) "address" else "name"}: addr=${dev.address} " +
                        "name=\"${name.orEmpty()}\" rssi=${result.rssi} target=${t.address}/${t.name}",
                )
            }
            val rssi = result.rssi
            main.post {
                if (!running) return@post
                onReading(SignalSource.BLE_ADV, rssi)
                handleBleDeviceFound(dev, exactAddress)
            }
        }

        override fun onScanFailed(errorCode: Int) {
            DiagLog.w(TAG, "BLE scan onScanFailed errorCode=$errorCode(${scanFailureName(errorCode)})")
            Log.w(TAG, "BLE scan failed: $errorCode")
            main.post {
                if (!running) return@post
                if (errorCode != SCAN_FAILED_ALREADY_STARTED) {
                    scanStarted = false
                    _state.update { it.copy(advStatus = SourceStatus.UNAVAILABLE) }
                    DiagLog.w(TAG, "BLE scan marked UNAVAILABLE due to errorCode=$errorCode")
                } else {
                    DiagLog.i(TAG, "BLE scan ALREADY_STARTED ignored, state unchanged")
                }
            }
        }
    }

    /** 每个新出现的广播设备记录一次（最多 [MAX_LOGGED_ADVERTISERS] 个），用于判断目标是否在广播、名称是否不同 */
    private fun logAdvertiser(address: String, name: String?, result: ScanResult) {
        val prev = scanSeen.putIfAbsent(address, name.orEmpty())
        if (prev == null) {
            val idx = scanSeen.size
            if (idx <= MAX_LOGGED_ADVERTISERS) {
                DiagLog.i(
                    "BLE-adv",
                    "scan result #$idx addr=$address rssi=${result.rssi} name=\"${name.orEmpty()}\" " +
                        "connectable=${runCatching { result.isConnectable }.getOrNull()} " +
                        "txPower=${runCatching { result.txPower }.getOrNull()}",
                )
            } else if (idx == MAX_LOGGED_ADVERTISERS + 1) {
                DiagLog.i("BLE-adv", "further advertisers suppressed (cap=$MAX_LOGGED_ADVERTISERS)")
            }
        } else if (prev.isEmpty() && !name.isNullOrEmpty()) {
            // 某些设备第一次扫描响应里没有名字，后续广播才带上
            if (scanSeen.replace(address, prev, name)) {
                DiagLog.i("BLE-adv", "advertiser name update addr=$address name=\"$name\"")
            }
        }
    }

    private fun startAdvScan(): Boolean {
        val adapter = manager?.adapter
        if (adapter == null) {
            DiagLog.w(TAG, "startAdvScan: adapter=null -> UNAVAILABLE")
            _state.update { it.copy(advStatus = SourceStatus.UNAVAILABLE) }
            return false
        }
        val sc: BluetoothLeScanner? = try {
            adapter.bluetoothLeScanner
        } catch (e: Exception) {
            DiagLog.w(TAG, "startAdvScan: get bluetoothLeScanner threw ${e.javaClass.simpleName}: ${e.message}")
            null
        }
        if (sc == null) {
            DiagLog.w(
                TAG,
                "startAdvScan: bluetoothLeScanner=null (adapterEnabled=${runCatching { adapter.isEnabled }.getOrNull()}) -> UNAVAILABLE",
            )
            _state.update { it.copy(advStatus = SourceStatus.UNAVAILABLE) }
            return false
        }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setReportDelay(0L)
            .build()
        scanSeen.clear()
        scanResultsTotal.set(0)
        scanAddrMatches.set(0)
        scanNameMatches.set(0)
        DiagLog.i(
            TAG,
            "BLE startScan: mode=LOW_LATENCY reportDelay=0 filter=none targetAddr=${target?.address} " +
                "targetName=\"${target?.name.orEmpty()}\"",
        )
        return try {
            // 不设过滤器，自行按地址 / 名称匹配：避免设备使用可解析私有地址或 LE 地址与经典地址不同时漏掉
            sc.startScan(null, settings, scanCallback)
            scanner = sc
            scanStarted = true
            DiagLog.i(TAG, "BLE startScan accepted (no exception)")
            _state.update { it.copy(advStatus = SourceStatus.SEARCHING) }
            true
        } catch (e: Exception) {
            DiagLog.w(TAG, "BLE startScan threw ${e.javaClass.simpleName}: ${e.message}")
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
        DiagLog.i(
            TAG,
            "BLE match accepted: addr=${dev.address} via=${if (exactAddress) "address" else "name"} " +
                "previous=${cur?.address ?: "none"} -> use for GATT",
        )
        bleDevice = dev
        // 有新线索时重新给 GATT 机会
        gattFailures = 0
        if (gatt != null && !gattConnected) {
            DiagLog.i(TAG, "GATT was connecting to previous address; switching to ${dev.address}")
            closeGatt()
        }
        if (gatt == null) startGatt()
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
            DiagLog.i(TAG, "BLE stopScan (results=${scanResultsTotal.get()} unique=${scanSeen.size})")
            try {
                sc.stopScan(scanCallback)
            } catch (_: Exception) {
            }
        }
        scanStarted = false
    }

    // ======================= 经典蓝牙搜索 =======================

    private val classicFallback = Runnable {
        if (running && lastReadingAt == 0L && !classicStarted) {
            DiagLog.i("Classic", "no BLE reading after ${CLASSIC_FALLBACK_DELAY_MS}ms -> start classic discovery fallback")
            startClassic()
        }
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
                DiagLog.i("Classic", "watchdog: discovery still in progress after ${CLASSIC_WATCHDOG_MS}ms (round=$classicRounds)")
                main.postDelayed(this, CLASSIC_WATCHDOG_MS)
            } else {
                DiagLog.w("Classic", "watchdog: not discovering after ${CLASSIC_WATCHDOG_MS}ms (round=$classicRounds foundAny=$classicFoundAny) -> restart discovery")
                launchDiscovery()
            }
        }
    }

    private val classicReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                    if (classicStarted) DiagLog.i("Classic", "ACTION_DISCOVERY_STARTED round=${classicRounds + 1}")
                }

                BluetoothDevice.ACTION_FOUND -> {
                    val d = intent.bluetoothDeviceExtra() ?: return
                    val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
                    val isTarget = d.address.equals(target?.address, ignoreCase = true)
                    val name = safeDeviceName(d)
                    classicFoundAny++
                    if (isTarget) {
                        classicFoundTarget++
                        DiagLog.i("Classic", "ACTION_FOUND TARGET addr=${d.address} rssi=$rssi name=\"${name.orEmpty()}\"")
                        if (rssi != Short.MIN_VALUE.toInt() && running) {
                            onReading(SignalSource.CLASSIC, rssi)
                        }
                    } else {
                        val prev = classicSeen.putIfAbsent(d.address, name.orEmpty())
                        if (prev == null && classicSeen.size <= MAX_LOGGED_CLASSIC) {
                            DiagLog.i("Classic", "ACTION_FOUND other #${classicSeen.size} addr=${d.address} rssi=$rssi name=\"${name.orEmpty()}\"")
                        } else if (prev == null && classicSeen.size == MAX_LOGGED_CLASSIC + 1) {
                            DiagLog.i("Classic", "further classic devices suppressed (cap=$MAX_LOGGED_CLASSIC)")
                        }
                    }
                }

                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    if (classicStarted) {
                        DiagLog.i(
                            "Classic",
                            "ACTION_DISCOVERY_FINISHED round=$classicRounds foundAny=$classicFoundAny " +
                                "foundTarget=$classicFoundTarget -> next round in ${CLASSIC_RETRY_DELAY_MS}ms",
                        )
                    }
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
            DiagLog.i("Classic", "skip classic scan: device kind is LE")
            _state.update { it.copy(classicStatus = SourceStatus.UNAVAILABLE) }
            return
        }
        if (manager?.adapter == null) {
            DiagLog.w("Classic", "skip classic scan: adapter=null")
            _state.update { it.copy(classicStatus = SourceStatus.UNAVAILABLE) }
            return
        }
        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_FOUND)
                addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
                addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            }
            try {
                ContextCompat.registerReceiver(app, classicReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
                receiverRegistered = true
            } catch (e: Exception) {
                DiagLog.w("Classic", "registerReceiver threw ${e.javaClass.simpleName}: ${e.message}")
                Log.w(TAG, "registerReceiver failed", e)
            }
        }
        classicStarted = true
        DiagLog.i("Classic", "starting classic discovery for ${dev.address} (target kind=${dev.kind})")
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
            DiagLog.w("Classic", "launchDiscovery: adapter=null -> UNAVAILABLE")
            _state.update { it.copy(classicStatus = SourceStatus.UNAVAILABLE) }
            return
        }
        val wasDiscovering = try {
            adapter.isDiscovering
        } catch (_: Exception) {
            false
        }
        val ok = try {
            if (wasDiscovering) adapter.cancelDiscovery()
            adapter.startDiscovery()
        } catch (e: Exception) {
            DiagLog.w("Classic", "startDiscovery threw ${e.javaClass.simpleName}: ${e.message}")
            Log.w(TAG, "startDiscovery failed", e)
            false
        }
        if (ok) {
            classicRounds++
            discoveryFailures = 0
            DiagLog.i("Classic", "startDiscovery=true (round=$classicRounds, wasDiscovering=$wasDiscovering)")
            main.postDelayed(classicWatchdog, CLASSIC_WATCHDOG_MS)
        } else {
            discoveryFailures++
            DiagLog.w("Classic", "startDiscovery=false (consecutive failure $discoveryFailures/$MAX_DISCOVERY_FAILURES)")
            if (discoveryFailures >= MAX_DISCOVERY_FAILURES) {
                DiagLog.w("Classic", "too many discovery failures -> UNAVAILABLE")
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
            DiagLog.i("Classic", "stop classic discovery (rounds=$classicRounds foundAny=$classicFoundAny foundTarget=$classicFoundTarget)")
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
        if (source != lastLoggedSource) {
            lastLoggedSource = source
            val elapsed = now - diagStartAt
            DiagLog.i(
                TAG,
                "RSSI locked from $source: rssi=$rssi dBm (elapsed=${elapsed}ms, gattAttempts=$gattConnectAttempts, " +
                    "advResults=${scanResultsTotal.get()}, classicRounds=$classicRounds)",
            )
        }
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
        const val DIAG_TICK_MS = 5_000L
        const val DIAG_HINT_AFTER_MS = 10_000L
        const val MAX_LOGGED_ADVERTISERS = 40
        const val MAX_LOGGED_CLASSIC = 20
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

private fun gattStatusName(status: Int): String = when (status) {
    0 -> "GATT_SUCCESS"
    1 -> "GATT_INVALID_HANDLE"
    2 -> "GATT_READ_NOT_PERMIT"
    3 -> "GATT_WRITE_NOT_PERMIT"
    4 -> "GATT_INVALID_PDU"
    5 -> "GATT_INSUF_AUTHENTICATION"
    6 -> "GATT_REQ_NOT_SUPPORTED"
    7 -> "GATT_INVALID_OFFSET"
    8 -> "GATT_INSUF_AUTHORIZATION"
    10 -> "GATT_NOT_FOUND"
    11 -> "GATT_NOT_LONG"
    12 -> "GATT_INSUF_KEY_SIZE"
    13 -> "GATT_INVALID_ATTR_LEN"
    14 -> "GATT_INTERNAL_ERROR"
    15 -> "GATT_INSUF_ENCRYPTION"
    17 -> "GATT_INVALID_PARM"
    34 -> "GATT_CONNECTION_CONGESTED"
    133 -> "GATT_ERROR(0x85)"
    257 -> "GATT_FAILURE"
    else -> "STATUS_$status"
}

private fun profileStateName(state: Int): String = when (state) {
    BluetoothProfile.STATE_DISCONNECTED -> "DISCONNECTED"
    BluetoothProfile.STATE_CONNECTING -> "CONNECTING"
    BluetoothProfile.STATE_CONNECTED -> "CONNECTED"
    BluetoothProfile.STATE_DISCONNECTING -> "DISCONNECTING"
    else -> "STATE_$state"
}

private fun deviceTypeName(type: Int): String = when (type) {
    BluetoothDevice.DEVICE_TYPE_UNKNOWN -> "UNKNOWN"
    BluetoothDevice.DEVICE_TYPE_CLASSIC -> "CLASSIC"
    BluetoothDevice.DEVICE_TYPE_LE -> "LE"
    BluetoothDevice.DEVICE_TYPE_DUAL -> "DUAL"
    else -> "TYPE_$type"
}

private fun bondStateName(state: Int): String = when (state) {
    BluetoothDevice.BOND_NONE -> "NONE"
    BluetoothDevice.BOND_BONDING -> "BONDING"
    BluetoothDevice.BOND_BONDED -> "BONDED"
    else -> "BOND_$state"
}

private fun adapterStateName(state: Int): String = when (state) {
    BluetoothAdapter.STATE_OFF -> "OFF"
    BluetoothAdapter.STATE_TURNING_ON -> "TURNING_ON"
    BluetoothAdapter.STATE_ON -> "ON"
    BluetoothAdapter.STATE_TURNING_OFF -> "TURNING_OFF"
    else -> "STATE_$state"
}

private fun scanFailureName(code: Int): String = when (code) {
    1 -> "SCAN_FAILED_ALREADY_STARTED"
    2 -> "SCAN_FAILED_APPLICATION_REGISTRATION_FAILED"
    3 -> "SCAN_FAILED_INTERNAL_ERROR"
    4 -> "SCAN_FAILED_FEATURE_UNSUPPORTED"
    5 -> "SCAN_FAILED_OUT_OF_HARDWARE_RESOURCES"
    6 -> "SCAN_FAILED_SCANNING_TOO_FREQUENTLY"
    else -> "SCAN_FAILED_UNKNOWN"
}

private fun safeDeviceAddress(g: BluetoothGatt): String = try {
    g.device?.address ?: "?"
} catch (_: Exception) {
    "?"
}

private fun safeDeviceName(d: BluetoothDevice): String? = try {
    d.name
} catch (_: Exception) {
    null
}
