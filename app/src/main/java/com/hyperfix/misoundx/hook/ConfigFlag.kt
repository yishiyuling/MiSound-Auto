package com.hyperfix.misoundx.hook

import android.content.Context
import com.hyperfix.misoundx.core.Ipc
import com.hyperfix.misoundx.core.RemotePrefs

/**
 * 跨进程读取模块配置的**唯一入口**（Flag 模式）。
 *
 * 【设计来源】借鉴 HyperExtreme 的 `*Flag` 组织方式：
 * 每个跨进程状态用一个 `object` 统一封装"怎么推、怎么读、读不到怎么办"，
 * 并把踩过的坑写进注释，而不是让每个调用点各写一套。
 *
 * 【为什么要有这一层 —— MiSoundX 的真实教训】
 * 「详细日志」开关连续三个版本没修好，根因每次都在**读取方式**上：
 *
 *  1. `XSharedPreferences` 是**构造时加载一次的快照**，不 reload 永远读到旧值；
 *  2. provider 不可达时静默回退到旧快照，用户设的 false 被 true 覆盖；
 *  3. "键不存在"和"值为 false"混为一谈，默认值冒充了真实值。
 *
 * 现在把三条规则固化在这里，任何新的跨进程开关只要调 [read]，
 * 就不会再各自踩一遍同样的坑。
 *
 * 【一致性约束】
 * 一次业务判断可能要读多个键（比如"总开关 + 详细日志"）。
 * 必须**同一轮读完**，不能分两个通道、两个时间点读 ——
 * 否则会出现"总开关已刷新、详细日志还是旧的"半新半旧状态。
 */
object ConfigFlag {

    /**
     * 读一个布尔配置。
     *
     * @return 明确值；`null` 表示两个通道都拿不到（调用方应重试或按保守值处理，
     *         而不是当作用户设了某个值）
     *
     * 【为什么可能返回 null】provider 不可达（目标应用刚启动、模块进程被杀、binder 异常）
     * 且 XSharedPreferences 里也没有这个键（用户从未拨过这个开关）。
     * 这种情况下返回 `def` 会把"从未设置"伪装成"用户设成了 def"。
     */
    fun read(context: Context?, key: String): Boolean? {
        // 1. provider 实时值：无任何缓存，最可靠
        if (context != null) {
            val v = runCatching { Ipc.readPrefBool(context, key) }.getOrNull()
            if (v != null) return v
        }
        // 2. XSharedPreferences：先 reload（否则是旧快照），再确认键确实存在
        if (!RemotePrefs.contains(key)) return null
        return runCatching { RemotePrefs.bool(key, false) }.getOrNull()
    }

    /**
     * 读一个布尔配置，拿不到就用默认值。
     *
     * 只在"默认值本身就是可接受的保守行为"时使用
     * （例如总开关默认 true —— 读不到时保持功能可用比误关更安全）。
     */
    fun readOr(context: Context?, key: String, def: Boolean): Boolean =
        read(context, key) ?: def

    /**
     * 一次性读一组布尔配置，保证**同一轮**取到一致快照。
     *
     * 任一键拿不到就返回 null —— 整个判断应该推迟到下次，
     * 而不是用半新半旧的值做决定。
     */
    fun readAll(context: Context?, keys: List<String>): Map<String, Boolean>? {
        val out = LinkedHashMap<String, Boolean>(keys.size)
        for (k in keys) {
            val v = read(context, k) ?: return null
            out[k] = v
        }
        return out
    }
}
