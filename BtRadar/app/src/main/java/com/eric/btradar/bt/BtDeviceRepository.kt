package com.eric.btradar.bt

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.util.Log

/** 读取系统蓝牙状态与设备列表（已连接 + 已配对） */
class BtDeviceRepository(context: Context) {

    private val app = context.applicationContext
    private val manager: BluetoothManager? = app.getSystemService(BluetoothManager::class.java)

    val adapter: BluetoothAdapter? get() = manager?.adapter

    val supported: Boolean get() = adapter != null

    @SuppressLint("MissingPermission")
    fun isEnabled(): Boolean = try {
        adapter?.isEnabled == true
    } catch (e: SecurityException) {
        false
    }

    // API 37 起部分 BluetoothProfile 常量不再公开（HID_HOST / A2DP_SINK / HEADSET_CLIENT 等），
    // 但 profile 编号在 AOSP 中是稳定值，这里用本地常量替代。
    private val profiles: List<Pair<Int, ProfileTag>> = listOf(
        BluetoothProfile.A2DP to ProfileTag.AUDIO,
        BluetoothProfile.HEADSET to ProfileTag.CALL,
        BluetoothProfile.GATT to ProfileTag.LOW_ENERGY,
        BluetoothProfile.GATT_SERVER to ProfileTag.LOW_ENERGY,
        PROFILE_HID_HOST to ProfileTag.INPUT,
        PROFILE_A2DP_SINK to ProfileTag.AUDIO_SINK,
        PROFILE_HEADSET_CLIENT to ProfileTag.CALL,
    )

    @SuppressLint("MissingPermission")
    fun loadDevices(): List<TargetDevice> {
        val btAdapter = adapter ?: return emptyList()
        val mgr = manager ?: return emptyList()

        val connectedLabels = LinkedHashMap<String, LinkedHashSet<ProfileTag>>()
        val deviceByAddress = LinkedHashMap<String, android.bluetooth.BluetoothDevice>()

        for ((profile, label) in profiles) {
            val list = try {
                mgr.getConnectedDevices(profile)
            } catch (e: Exception) {
                // 部分机型不支持某些 profile，或无权限
                null
            } ?: continue
            for (d in list) {
                connectedLabels.getOrPut(d.address) { LinkedHashSet() }.add(label)
                deviceByAddress[d.address] = d
            }
        }

        val bonded: Set<android.bluetooth.BluetoothDevice> = try {
            btAdapter.bondedDevices ?: emptySet()
        } catch (e: Exception) {
            emptySet()
        }
        for (d in bonded) {
            if (!deviceByAddress.containsKey(d.address)) deviceByAddress[d.address] = d
        }
        val bondedAddresses = bonded.map { it.address }.toHashSet()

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

    @SuppressLint("MissingPermission")
    private fun safeName(d: android.bluetooth.BluetoothDevice): String {
        val n = try {
            d.name
        } catch (e: Exception) {
            null
        }
        return n?.trim()?.takeIf { it.isNotEmpty() } ?: ""
    }

    @SuppressLint("MissingPermission")
    private fun safeType(d: android.bluetooth.BluetoothDevice): Int = try {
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
    }
}
