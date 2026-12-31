package com.eric.btradar

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.eric.btradar.audio.Sonar
import com.eric.btradar.bt.BtDeviceRepository
import com.eric.btradar.bt.DeviceKind
import com.eric.btradar.bt.LocatorState
import com.eric.btradar.bt.ProfileTag
import com.eric.btradar.bt.RssiLocator
import com.eric.btradar.bt.Sample
import com.eric.btradar.bt.SignalSource
import com.eric.btradar.bt.SourceStatus
import com.eric.btradar.bt.TargetDevice
import com.eric.btradar.bt.isFresh
import com.eric.btradar.util.DiagLog
import com.eric.btradar.util.SignalMath
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = BtDeviceRepository(application)
    private val locator = RssiLocator(application)
    private val sonar = Sonar(application)
    private val prefs = application.getSharedPreferences("btradar", Context.MODE_PRIVATE)

    init {
        DiagLog.init(application)
        // profile 代理是异步就绪的，连上后立刻重读一次，避免等下一轮轮询
        repo.onProxiesChanged = { refreshDevices() }
    }

    /** 演示模式状态（仅调试版可用）；非空时覆盖真实定位状态 */
    private val _demo = MutableStateFlow<LocatorState?>(null)
    private var demoJob: Job? = null

    /** 界面看到的定位状态：演示模式优先，否则是真实定位引擎的状态 */
    val locatorState: StateFlow<LocatorState> = combine(locator.state, _demo) { real, demo ->
        demo ?: real
    }.stateIn(viewModelScope, SharingStarted.Eagerly, LocatorState())

    private val _devices = MutableStateFlow<List<TargetDevice>>(emptyList())
    val devices: StateFlow<List<TargetDevice>> = _devices.asStateFlow()

    private val _selected = MutableStateFlow<TargetDevice?>(null)
    val selected: StateFlow<TargetDevice?> = _selected.asStateFlow()

    private val _soundEnabled = MutableStateFlow(prefs.getBoolean(KEY_SOUND, true))
    val soundEnabled: StateFlow<Boolean> = _soundEnabled.asStateFlow()

    private val _vibrateEnabled = MutableStateFlow(prefs.getBoolean(KEY_VIBRATE, true))
    val vibrateEnabled: StateFlow<Boolean> = _vibrateEnabled.asStateFlow()

    private var feedbackJob: Job? = null

    fun isBluetoothSupported(): Boolean = repo.supported

    fun isBluetoothEnabled(): Boolean = repo.isEnabled()

    fun refreshDevices() {
        _devices.value = repo.loadDevices()
    }

    fun selectDevice(device: TargetDevice) {
        if (_selected.value?.address == device.address) return
        DiagLog.i("VM", "selectDevice: name=\"${device.name}\" addr=${device.address} kind=${device.kind} connected=${device.connected} profiles=${device.connectedProfiles}")
        _selected.value = device
        startLocating(device)
    }

    fun closeRadar() {
        DiagLog.i("VM", "closeRadar")
        demoJob?.cancel()
        demoJob = null
        _demo.value = null
        stopLocating()
        _selected.value = null
    }

    /** 重新开始一轮定位（清空历史、重新连接） */
    fun restartLocating() {
        val d = _selected.value ?: return
        DiagLog.i("VM", "restartLocating addr=${d.address}")
        if (_demo.value != null) {
            startDemoLoop(d)
        } else {
            startLocating(d)
        }
    }

    /** Activity onStart：从后台回来时恢复定位 */
    fun onAppForeground() {
        DiagLog.i("VM", "app foreground (selected=${_selected.value?.address ?: "none"}, locatorRunning=${locator.state.value.running})")
        val d = _selected.value ?: return
        if (_demo.value != null) {
            if (feedbackJob == null) {
                sonar.audioEnabled = _soundEnabled.value
                sonar.vibrateEnabled = _vibrateEnabled.value
                sonar.start()
                startFeedback()
            }
            return
        }
        if (!locator.state.value.running) startLocating(d)
    }

    /** Activity onStop：退到后台时停掉定位与提示音，省电 */
    fun onAppBackground() {
        if (locator.state.value.running || _selected.value != null) DiagLog.i("VM", "app background -> stop locating")
        stopLocating()
    }

    fun setSoundEnabled(enabled: Boolean) {
        _soundEnabled.value = enabled
        prefs.edit().putBoolean(KEY_SOUND, enabled).apply()
    }

    fun setVibrateEnabled(enabled: Boolean) {
        _vibrateEnabled.value = enabled
        prefs.edit().putBoolean(KEY_VIBRATE, enabled).apply()
    }

    // ---------------- 真实定位 ----------------

    private fun startLocating(device: TargetDevice) {
        stopLocating()
        _demo.value = null
        sonar.audioEnabled = _soundEnabled.value
        sonar.vibrateEnabled = _vibrateEnabled.value
        sonar.strength = -1f
        locator.start(device)
        sonar.start()
        startFeedback()
    }

    private fun stopLocating() {
        feedbackJob?.cancel()
        feedbackJob = null
        sonar.strength = -1f
        sonar.stop()
        locator.stop()
    }

    /** 把当前的平滑 RSSI 换算成 0..1 接近度喂给 Sonar；信号过期（断开/丢失）时静音 */
    private fun startFeedback() {
        feedbackJob?.cancel()
        feedbackJob = viewModelScope.launch {
            while (isActive) {
                val st = locatorState.value
                val now = SystemClock.elapsedRealtime()
                val s = st.smooth
                sonar.strength = if (s != null && st.isFresh(now)) SignalMath.closeness(s) else -1f
                sonar.audioEnabled = _soundEnabled.value
                sonar.vibrateEnabled = _vibrateEnabled.value
                delay(100)
            }
        }
    }

    // ---------------- 演示模式（仅调试版入口） ----------------

    fun startDemo() {
        if (_selected.value != null) return
        val app = getApplication<Application>()
        val device = TargetDevice(
            name = app.getString(R.string.demo_device_name),
            address = "DE:MO:00:11:22:33",
            kind = DeviceKind.DUAL,
            bonded = true,
            connectedProfiles = listOf(ProfileTag.AUDIO),
        )
        _selected.value = device
        startDemoLoop(device)
        sonar.audioEnabled = _soundEnabled.value
        sonar.vibrateEnabled = _vibrateEnabled.value
        sonar.strength = -1f
        sonar.start()
        startFeedback()
    }

    /** 模拟：前 2 秒“正在连接”，之后信号在 -88 ~ -50 dBm 之间缓慢起伏，像拿着手机走来走去 */
    private fun startDemoLoop(device: TargetDevice) {
        demoJob?.cancel()
        _demo.value = LocatorState(device = device, running = true, gattStatus = SourceStatus.SEARCHING)
        demoJob = viewModelScope.launch {
            val t0 = SystemClock.elapsedRealtime()
            var smooth: Float? = null
            var best: Int? = null
            var history = emptyList<Sample>()
            while (isActive) {
                val elapsed = (SystemClock.elapsedRealtime() - t0) / 1000f
                if (elapsed < 2.0f) {
                    _demo.update { cur ->
                        cur?.copy(
                            gattStatus = if (elapsed < 1.2f) SourceStatus.CONNECTING else SourceStatus.SEARCHING,
                            advStatus = SourceStatus.SEARCHING,
                            classicStatus = SourceStatus.IDLE,
                        )
                    }
                    delay(100)
                    continue
                }
                val now = SystemClock.elapsedRealtime()
                val t = elapsed - 2.0f
                val trueRssi = -69f + 17f * sin(t * 0.75f) + Random.nextFloat() * 3f - 1.5f
                val prevSmooth = smooth
                val newSmooth = if (prevSmooth == null) trueRssi else prevSmooth + 0.3f * (trueRssi - prevSmooth)
                smooth = newSmooth
                val raw = trueRssi.roundToInt().coerceIn(-99, -35)
                best = maxOf(best ?: raw, raw)
                history = (history + Sample(now, newSmooth)).filter { now - it.t <= 60_000L }
                _demo.value = LocatorState(
                    device = device,
                    raw = raw,
                    smooth = newSmooth,
                    best = best,
                    history = history,
                    lastUpdateAt = now,
                    activeSource = SignalSource.BLE_GATT,
                    gattStatus = SourceStatus.ACTIVE,
                    advStatus = SourceStatus.SEARCHING,
                    classicStatus = SourceStatus.IDLE,
                    running = true,
                )
                delay(500)
            }
        }
    }

    override fun onCleared() {
        stopLocating()
        demoJob?.cancel()
        repo.close()
        super.onCleared()
    }

    private companion object {
        const val KEY_SOUND = "sound_enabled"
        const val KEY_VIBRATE = "vibrate_enabled"
    }
}
