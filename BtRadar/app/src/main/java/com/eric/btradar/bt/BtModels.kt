package com.eric.btradar.bt

import android.bluetooth.BluetoothDevice
import androidx.annotation.StringRes
import com.eric.btradar.R

enum class DeviceKind {
    CLASSIC, LE, DUAL, UNKNOWN;

    companion object {
        fun fromType(type: Int): DeviceKind = when (type) {
            BluetoothDevice.DEVICE_TYPE_CLASSIC -> CLASSIC
            BluetoothDevice.DEVICE_TYPE_LE -> LE
            BluetoothDevice.DEVICE_TYPE_DUAL -> DUAL
            else -> UNKNOWN
        }
    }
}

/** 已连接的蓝牙协议标签，界面按当前语言解析成文案 */
enum class ProfileTag(@StringRes val labelRes: Int) {
    AUDIO(R.string.profile_audio),
    CALL(R.string.profile_call),
    LOW_ENERGY(R.string.profile_le),
    INPUT(R.string.profile_input),
    AUDIO_SINK(R.string.profile_audio_sink),
    LE_AUDIO(R.string.profile_le_audio),
}

/** 设备列表 / 定位页用的设备模型（name 为空表示系统没给出设备名，由界面显示「未知设备」） */
data class TargetDevice(
    val name: String,
    val address: String,
    val kind: DeviceKind,
    val bonded: Boolean,
    /** 当前已连接的协议标签；空表示未连接 */
    val connectedProfiles: List<ProfileTag>,
) {
    val connected: Boolean get() = connectedProfiles.isNotEmpty()

    @get:StringRes
    val kindLabelRes: Int
        get() = when (kind) {
            DeviceKind.CLASSIC -> R.string.kind_classic
            DeviceKind.LE -> R.string.kind_le
            DeviceKind.DUAL -> R.string.kind_dual
            DeviceKind.UNKNOWN -> R.string.kind_unknown
        }
}
