package com.hyperfix.misoundx.core

import android.content.Context
import de.robv.android.xposed.XSharedPreferences

/**
 * Hook 侧读取模块配置。
 *
 * 关键点：
 *  - 依赖 AndroidManifest 里的 `xposedsharedprefs=true` 元数据；
 *  - 每次事件前调用 [reload]，这样 UI 上拨动开关后**无需重启目标应用**即可生效；
 *  - 所有异常都吞掉并返回默认值：配置读不到时模块应当"安静地不做事"，而不是报错崩溃。
 */
object RemotePrefs {

    private const val MODULE_PKG = "com.hyperfix.misoundx"

    @Volatile
    private var prefs: XSharedPreferences? = null

    private fun ensure(): XSharedPreferences? {
        prefs?.let { return it }
        synchronized(this) {
            prefs?.let { return it }
            return try {
                val p = XSharedPreferences(MODULE_PKG, PrefKeys.FILE)
                runCatching { p.makeWorldReadable() }
                prefs = p
                p
            } catch (t: Throwable) {
                null
            }
        }
    }

    fun reload() {
        runCatching { ensure()?.reload() }
    }

    /**
     * 键是否存在（强制 reload 后判断）。
     *
     * 用途：区分"用户显式设成了 false"和"这个键从没写过"。
     * 前者必须返回 false，后者应让调用方去问 provider 或用默认值 ——
     * 混为一谈会让"关掉详细日志"变成"读不到就用默认 true"。
     */
    fun contains(key: String): Boolean {
        reload()
        return runCatching { ensure()?.contains(key) ?: false }.getOrDefault(false)
    }

    /**
     * 读布尔配置的三态版本（provider 实时值 → XSharedPreferences 回退）。
     *
     * @return 明确值；`null` 表示 provider 不可达且 XSharedPreferences 里也没有该键
     *         （无法判断是"没设过"还是"读不到"，调用方应按保守值处理）
     */
    fun readBool(context: Context?, key: String): Boolean? {
        if (context != null) {
            val v = runCatching { Ipc.readPrefBool(context, key) }.getOrNull()
            if (v != null) return v
        }
        if (!contains(key)) return null
        return runCatching { bool(key, false) }.getOrNull()
    }

    /**
     * 带 Context 的读取：先向模块进程要实时值（provider 无缓存），
     * 拿不到再退回 XSharedPreferences。
     * UI 刚拨动的开关必须走这条，否则会读到旧值 —— 这正是"开关拨不动"的根因。
     *
     * 注意 [Ipc.readPrefBool] 只在 provider 明确给出 bool 值时返回非 null，
     * 通道不可达或键不存在时返回 null，从而正确落到 XSharedPreferences 回退。
     */
    fun bool(context: Context?, key: String, def: Boolean): Boolean =
        readBool(context, key) ?: def

    fun string(context: Context?, key: String, def: String): String {
        if (context != null) {
            when (val r = runCatching { Ipc.lookupPrefString(context, key) }.getOrNull()) {
                is Ipc.PrefLookup.Value -> return r.value
                Ipc.PrefLookup.NotFound -> return def       // provider 明确：键不存在
                else -> Unit                                // Unavailable / 异常 → 回退 XSP
            }
        }
        return string(key, def)
    }

    /**
     * 【v0.16.2 关键修复】读取前必须 [reload]。
     *
     * XSharedPreferences 是**构造时加载一次**的快照，之后不会自动感知文件变化。
     * 旧实现直接 `getBoolean` 拿到的是首次装载时的旧值 ——
     * 用户在 UI 里关掉详细日志后，Hook 侧永远读到 true，
     * 这就是"开关失效"屡次修不掉的真根因。
     *
     * 尤其在 [HookEnv.context] 为 null（目标应用 Context 还没就绪、
     * provider 不可达）时，这是唯一回退路径，不 reload 就彻底读不到新值。
     */
    fun bool(key: String, def: Boolean): Boolean {
        reload()
        return runCatching { ensure()?.getBoolean(key, def) ?: def }.getOrDefault(def)
    }

    fun string(key: String, def: String): String {
        reload()
        return runCatching { ensure()?.getString(key, def) ?: def }.getOrDefault(def)
    }

    fun token(): String = string(PrefKeys.IPC_TOKEN, "")
}
