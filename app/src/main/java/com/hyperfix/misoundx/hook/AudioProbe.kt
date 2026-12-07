package com.hyperfix.misoundx.hook

import android.content.Context
import android.media.AudioManager
import com.hyperfix.misoundx.core.HookLog

/**
 * 输出设备探测（公开 API）。
 *
 * 设备类型用数值常量，避免引用 API 31+ 才有的字段在低版本抛 NoSuchFieldError。
 * 数值与官方 `AudioDeviceInfo.TYPE_*` 一一对应（已用 android-35 的 android.jar 核对）。
 */
object AudioProbe {

    const val TYPE_EARPIECE = 1
    const val TYPE_SPEAKER = 2
    const val TYPE_WIRED_HEADSET = 3
    const val TYPE_WIRED_HEADPHONES = 4
    const val TYPE_BLUETOOTH_SCO = 7
    const val TYPE_BLUETOOTH_A2DP = 8
    const val TYPE_USB_HEADSET = 22
    const val TYPE_BLE_HEADSET = 26
    const val TYPE_BLE_SPEAKER = 27
    const val TYPE_BLE_BROADCAST = 30

    private val BLUETOOTH_TYPES = setOf(
        TYPE_BLUETOOTH_SCO,
        TYPE_BLUETOOTH_A2DP,
        TYPE_BLE_HEADSET,
        TYPE_BLE_SPEAKER,
        TYPE_BLE_BROADCAST
    )

    private val WIRED_TYPES = setOf(
        TYPE_WIRED_HEADSET,
        TYPE_WIRED_HEADPHONES,
        TYPE_USB_HEADSET
    )

    fun types(context: Context): List<Int> = runCatching {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return emptyList()
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type }.toList()
    }.getOrElse {
        HookLog.w("Audio", "读取输出设备失败：${it.javaClass.simpleName}")
        emptyList()
    }

    fun isBluetoothAudioConnected(context: Context): Boolean =
        types(context).any { it in BLUETOOTH_TYPES }

    /** P2 用：把"当前是什么设备"收敛成三态，避免多设备列表带来的歧义 */
    fun classify(context: Context): String {
        val t = types(context)
        return when {
            t.any { it in BLUETOOTH_TYPES } -> "蓝牙"
            t.any { it in WIRED_TYPES } -> "有线"
            t.any { it == TYPE_SPEAKER || it == TYPE_EARPIECE } -> "外放"
            else -> "无"
        }
    }

    /** 带名字的输出列表，便于人读日志（t18=通话、t2=扬声器…） */
    fun describeOutputs(context: Context): String {
        val t = types(context)
        if (t.isEmpty()) return "-"
        return t.joinToString(" / ") { name(it) }
    }

    fun name(type: Int): String = when (type) {
        TYPE_EARPIECE -> "听筒"
        TYPE_SPEAKER -> "扬声器"
        TYPE_WIRED_HEADSET -> "有线耳机"
        TYPE_WIRED_HEADPHONES -> "有线耳机"
        5 -> "模拟线路"
        6 -> "数字线路"
        TYPE_BLUETOOTH_SCO -> "蓝牙SCO"
        TYPE_BLUETOOTH_A2DP -> "蓝牙A2DP"
        9 -> "HDMI"
        10 -> "HDMI ARC"
        11 -> "USB 设备"
        13 -> "底座"
        14 -> "FM"
        18 -> "通话"
        19 -> "AUX"
        21 -> "总线"
        TYPE_USB_HEADSET -> "USB 耳机"
        TYPE_BLE_HEADSET -> "LE 耳机"
        TYPE_BLE_SPEAKER -> "LE 音箱"
        TYPE_BLE_BROADCAST -> "LE 广播"
        else -> "type=$type"
    }
}
