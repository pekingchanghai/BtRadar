package com.eric.btradar.bt

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.eric.btradar.util.DiagLog

/**
 * 读取系统蓝牙状态与设备列表（已连接 + 已配对）。
 *
 * 注意：`BluetoothManager.getConnectedDevices(profile)` 在 AOSP 里只支持 GATT / GATT_SERVER，
 * 传 A2DP、HEADSET 等其它 profile 会抛 IllegalArgumentException（旧实现把异常吞掉了，
 * 结果所有经典蓝牙 / LE Audio 设备永远显示为「未连接」）。
 * 所以其它 profile 必须先用 `BluetoothAdapter.getProfileProxy` 异步拿到代理，
 * 再用代理的 `connectedDevices` 查询；代理连接成功后回调 [onProxiesChanged] 通知界面刷新。
 */
class BtDeviceRepository(context: Context) {

    private val app = context.applicationContext
    private val manager: BluetoothManager? = app.getSystemService(BluetoothManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val proxies = HashMap<Int, BluetoothProfile>()
    private val pending = HashSet<Int>()
    private val failed = HashSet<Int>()
    private var closed = false
    private var lastLoggedSnapshot = ""

    /** 某个 profile 代理异步就绪（或断开）后回调，总是在主线程；用于让界面立刻重新读取设备列表 */
    var onProxiesChanged: (() -> Unit)? = null

    val adapter: BluetoothAdapter? get() = manager?.adapter

    val supported: Boolean get() = adapter != null

    @SuppressLint("MissingPermission")
    fun isEnabled(): Boolean = try {
        adapter?.isEnabled == true
    } catch (e: SecurityException) {
        false
    }

    // API 37 起部分 BluetoothProfile 常量不再公开（HID_HOST / A2DP_SINK / HEADSET_CLIENT 等），
    // 但 profile 编号在 AOSP 中是稳定值，这里用本地常量替代。LE_AUDIO 在 API 33 才加入，
    // 用本地常量 + SDK 判断，避免在旧系统上请求不存在的代理。
    private val profileSpecs: List<ProfileSpec> = buildList {
        add(ProfileSpec(BluetoothProfile.A2DP, ProfileTag.AUDIO))
        add(ProfileSpec(BluetoothProfile.HEADSET, ProfileTag.CALL))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(ProfileSpec(PROFILE_LE_AUDIO, ProfileTag.LE_AUDIO))
        }
        add(ProfileSpec(PROFILE_HID_HOST, ProfileTag.INPUT))
        add(ProfileSpec(PROFILE_A2DP_SINK, ProfileTag.AUDIO_SINK))
        add(ProfileSpec(PROFILE_HEADSET_CLIENT, ProfileTag.CALL))
    }

    @SuppressLint("MissingPermission")
    fun loadDevices(): List<TargetDevice> {
        val bt = adapter ?: return emptyList()
        val mgr = manager ?: return emptyList()

        ensureProxies(bt)

        val connectedLabels = LinkedHashMap<String, LinkedHashSet<ProfileTag>>()
        val deviceByAddress = LinkedHashMap<String, BluetoothDevice>()

        fun record(list: List<BluetoothDevice>?, tag: ProfileTag) {
            if (list == null) return
            for (d in list) {
                connectedLabels.getOrPut(d.address) { LinkedHashSet() }.add(tag)
                deviceByAddress[d.address] = d
            }
        }

        // GATT / GATT_SERVER：BluetoothManager 直接支持，不走代理
        for ((profile, tag) in gattProfiles) {
            val list = try {
                mgr.getConnectedDevices(profile)
            } catch (e: Exception) {
                // 无权限或系统实现差异
                null
            }
            record(list, tag)
        }

        // 经典蓝牙音频 / 通话 / LE Audio / HID 等：必须通过代理查询
        for (spec in profileSpecs) {
            val proxy = proxies[spec.profile] ?: continue
            val list = try {
                proxy.connectedDevices
            } catch (e: Exception) {
                Log.w(TAG, "proxy.connectedDevices failed for profile ${spec.profile}", e)
                null
            }
            record(list, spec.tag)
        }

        val bonded: Set<BluetoothDevice> = try {
            bt.bondedDevices ?: emptySet()
        } catch (e: Exception) {
            emptySet()
        }
        for (d in bonded) {
            if (!deviceByAddress.containsKey(d.address)) deviceByAddress[d.address] = d
        }
        val bondedAddresses = bonded.map { it.address }.toHashSet()

        // 只在设备/连接/代理状态变化时记一次日志，避免轮询刷屏
        val snapshot = buildString {
            append("btEnabled=").append(isEnabled()).append(" ")
            append("proxies=")
            append(
                profileSpecs.joinToString(",") { spec ->
                    val state = when {
                        proxies.containsKey(spec.profile) -> "ok"
                        pending.contains(spec.profile) -> "pending"
                        failed.contains(spec.profile) -> "failed"
                        else -> "-"
                    }
                    "${profileName(spec.profile)}:$state"
                },
            )
            append(" connected=")
            append(
                connectedLabels.entries.joinToString(";") { "${it.key}[${it.value.joinToString(",")}]" }
                    .ifEmpty { "none" },
            )
            append(" bonded=").append(bondedAddresses.joinToString(",").ifEmpty { "none" })
        }
        if (snapshot != lastLoggedSnapshot) {
            lastLoggedSnapshot = snapshot
            DiagLog.i(TAG, "device state changed: $snapshot")
            DiagLog.i(
                TAG,
                "devices: " + deviceByAddress.values.joinToString("; ") { d ->
                    val labels = connectedLabels[d.address]?.joinToString(",") ?: ""
                    "${safeName(d).ifEmpty { "?" }}(${d.address}) type=${deviceTypeName(safeType(d))}" +
                        if (labels.isNotEmpty()) "[$labels]" else ""
                },
            )
        }

        return deviceByAddress.values.map { d ->
            TargetDevice(
                name = safeName(d),
                address = d.address,
                kind = DeviceKind.fromType(safeType(d)),
                bonded = bondedAddresses.contains(d.address),
                connectedProfiles = connectedLabels[d.address]?.toList() ?: emptyList(),
            )
        }.sortedWith(
            compareByDescending<TargetDevice> { it.connected }
                .thenBy { it.name.lowercase() }
                .thenBy { it.address }
        )
    }

    /** 为尚未拿到代理的 profile 发起异步请求；已拿到 / 请求中 / 明确不支持的会跳过 */
    @SuppressLint("MissingPermission")
    private fun ensureProxies(bt: BluetoothAdapter) {
        if (closed) return
        if (!isEnabled()) {
            // 蓝牙关闭期间拿不到代理，也不应把 profile 记为永久失败；等重新开启后再请求
            if (failed.isNotEmpty()) {
                DiagLog.i(TAG, "bluetooth off: reset failed proxies ${failed.map { profileName(it) }}")
            }
            failed.clear()
            return
        }
        for (spec in profileSpecs) {
            val profile = spec.profile
            if (proxies.containsKey(profile) || pending.contains(profile) || failed.contains(profile)) continue
            val requested = try {
                bt.getProfileProxy(app, object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
                        mainHandler.post {
                            pending.remove(profile)
                            if (proxy != null && !closed) {
                                proxies[profile] = proxy
                                DiagLog.i(TAG, "profile proxy ${profileName(profile)} connected")
                            } else {
                                failed.add(profile)
                                DiagLog.w(TAG, "profile proxy ${profileName(profile)} unavailable (proxy=${if (proxy == null) "null" else "released"})")
                            }
                            onProxiesChanged?.invoke()
                        }
                    }

                    override fun onServiceDisconnected(profile: Int) {
                        mainHandler.post {
                            proxies.remove(profile)
                            pending.remove(profile)
                            DiagLog.w(TAG, "profile proxy ${profileName(profile)} disconnected")
                            // 蓝牙开关切换等场景后允许重新请求
                            if (!closed) onProxiesChanged?.invoke()
                        }
                    }
                }, profile)
            } catch (e: Exception) {
                DiagLog.w(TAG, "getProfileProxy(${profileName(profile)}) threw ${e.javaClass.simpleName}: ${e.message}")
                Log.w(TAG, "getProfileProxy failed for profile $profile", e)
                false
            }
            if (requested) pending.add(profile) else failed.add(profile)
        }
    }

    /** 释放 profile 代理（ViewModel 结束时调用） */
    fun close() {
        if (proxies.isNotEmpty() || pending.isNotEmpty()) {
            DiagLog.i(TAG, "close repository: proxies=${proxies.keys.map { profileName(it) }} pending=${pending.map { profileName(it) }}")
        }
        closed = true
        val bt = adapter
        for ((profile, proxy) in proxies) {
            try {
                bt?.closeProfileProxy(profile, proxy)
            } catch (e: Exception) {
                Log.w(TAG, "closeProfileProxy failed for profile $profile", e)
            }
        }
        proxies.clear()
        pending.clear()
        failed.clear()
        onProxiesChanged = null
    }

    private data class ProfileSpec(val profile: Int, val tag: ProfileTag)

    @SuppressLint("MissingPermission")
    private fun safeName(d: BluetoothDevice): String {
        val n = try {
            d.name
        } catch (e: Exception) {
            null
        }
        return n?.trim()?.takeIf { it.isNotEmpty() } ?: ""
    }

    @SuppressLint("MissingPermission")
    private fun safeType(d: BluetoothDevice): Int = try {
        d.type
    } catch (e: Exception) {
        Log.w(TAG, "read device type failed", e)
        0
    }

    companion object {
        private const val TAG = "BtDeviceRepository"
        const val PROFILE_HID_HOST = 4
        const val PROFILE_A2DP_SINK = 11
        const val PROFILE_HEADSET_CLIENT = 16
        const val PROFILE_LE_AUDIO = 22

        private val gattProfiles: List<Pair<Int, ProfileTag>> = listOf(
            BluetoothProfile.GATT to ProfileTag.LOW_ENERGY,
            BluetoothProfile.GATT_SERVER to ProfileTag.LOW_ENERGY,
        )

        fun profileName(profile: Int): String = when (profile) {
            BluetoothProfile.A2DP -> "A2DP"
            BluetoothProfile.HEADSET -> "HEADSET"
            BluetoothProfile.GATT -> "GATT"
            BluetoothProfile.GATT_SERVER -> "GATT_SERVER"
            PROFILE_HID_HOST -> "HID_HOST"
            PROFILE_A2DP_SINK -> "A2DP_SINK"
            PROFILE_HEADSET_CLIENT -> "HEADSET_CLIENT"
            PROFILE_LE_AUDIO -> "LE_AUDIO"
            else -> "PROFILE_$profile"
        }

        fun deviceTypeName(type: Int): String = when (type) {
            BluetoothDevice.DEVICE_TYPE_CLASSIC -> "CLASSIC"
            BluetoothDevice.DEVICE_TYPE_LE -> "LE"
            BluetoothDevice.DEVICE_TYPE_DUAL -> "DUAL"
            else -> "UNKNOWN($type)"
        }
    }
}
