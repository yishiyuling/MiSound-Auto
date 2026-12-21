package com.hyperfix.misoundx.hook

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import com.hyperfix.misoundx.Config
import com.hyperfix.misoundx.core.HookLog
import java.util.concurrent.ConcurrentHashMap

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

    /**
     * 当前输出设备的稳定标识，用于「按设备锁定档位」。
     *
     * 规则：
     *  - 蓝牙设备：优先 MAC 地址（`getAddress`，Android 12+ 需 BLUETOOTH_CONNECT 权限，
     *    目标应用是系统应用通常有；拿不到则回退产品名），前缀 `bt:`；
     *  - 有线设备：产品名或类型值，前缀 `wire:`；
     *  - 外放/听筒：固定 `speaker`；
     *  - 读不到任何输出：`none`。
     *
     * 只用第一个匹配的设备做标识（A2DP 优先于 SCO），避免多设备歧义。
     */
    /**
     * 蓝牙设备 MAC↔名称缓存。
     *
     * 无 BLUETOOTH_CONNECT 权限、或系统刷新间隙 `getAddress()` 暂时拿不到时，
     * 用曾见过的映射维持同一个 `bt:<MAC>` 标识，避免设备标识漂移导致锁定键失效。
     */
    private val btAddrByName = ConcurrentHashMap<String, String>()

    private const val ZERO_ADDR = "00:00:00:00:00:00"

    /** 设备名用作标识/列表字段时清掉分隔符，避免破坏 known_devices 的 `,`/`|` 编码 */
    private fun safeIdPart(raw: String): String =
        raw.replace(',', '_').replace('|', '_')

    /** 单台蓝牙设备的稳定标识：MAC 优先，其次缓存/名称回退，最后类型兜底 */
    private fun btDeviceId(d: AudioDeviceInfo): String {
        val addr = runCatching { d.address }.getOrNull()
            ?.takeIf { it.isNotBlank() && it != ZERO_ADDR }
        val name = runCatching { d.productName?.toString() }.getOrNull()
            ?.takeIf { it.isNotBlank() }
        if (addr != null) {
            if (name != null) {
                btAddrByName[name] = addr
            }
            return "bt:$addr"
        }
        if (name != null) {
            // 本次读不到 MAC：同名设备曾见过就用缓存的 MAC，标识不漂
            btAddrByName[name]?.let { return "bt:$it" }
            return "bt:" + safeIdPart(name)
        }
        return "bt:type${d.type}"
    }

    fun deviceId(context: Context): String = runCatching {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return "none"
        val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()
        // 多台蓝牙并存时：A2DP 优先，其次按标识字典序，
        // 不依赖系统列表顺序，避免同一批设备两次读取顺序不同导致标识抖动
        val bt = devices.filter { it.type in BLUETOOTH_TYPES }
            .map { it.type to btDeviceId(it) }
            .sortedWith(
                compareByDescending<Pair<Int, String>> { it.first == TYPE_BLUETOOTH_A2DP }
                    .thenBy { it.second }
            )
            .firstOrNull()
        if (bt != null) return bt.second
        val wire = devices.firstOrNull { it.type in WIRED_TYPES }
        if (wire != null) {
            val name = runCatching { wire.productName?.toString() }.getOrNull()
                ?.takeIf { it.isNotBlank() }
            return "wire:" + (name?.let { safeIdPart(it) } ?: wire.type.toString())
        }
        if (devices.any { it.type == TYPE_SPEAKER || it.type == TYPE_EARPIECE }) {
            return Config.DEVICE_SPEAKER
        }
        "none"
    }.getOrElse { "none" }

    /** 设备标识对应的可读名称（设置页列表用） */
    fun deviceLabel(context: Context, id: String): String = when {
        id == Config.DEVICE_SPEAKER -> "扬声器"
        id == "none" -> "无输出设备"
        id.startsWith("bt:") -> id.removePrefix("bt:").let { "蓝牙 · $it" }
        id.startsWith("wire:") -> id.removePrefix("wire:").let { "有线 · $it" }
        else -> id
    }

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
