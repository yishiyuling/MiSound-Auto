package com.hyperfix.misoundx.core

import android.content.Context
import android.net.Uri
import android.os.Bundle

/**
 * Hook 进程 → 模块进程的单向通道。
 *
 * 为什么不用文件：两个进程 uid 不同，目标应用的应用目录模块读不到，模块目录目标应用写不了；
 * 内容提供者（ContentProvider.call）是唯一稳定且不需要任何权限的官方跨 uid 通路。
 *
 * 失败一律静默：日志通道不可用时模块功能照常工作，只是 UI 里看不到那一条。
 */
object Ipc {

    private const val AUTHORITY = "com.hyperfix.misoundx.logs"
    private val URI: Uri = Uri.parse("content://$AUTHORITY")

    fun append(context: Context?, level: String, tag: String, msg: String, proc: String) {
        val ctx = context ?: return
        runCatching {
            val extras = Bundle().apply {
                putString("token", RemotePrefs.token())
                putString("level", level)
                putString("tag", tag)
                putString("msg", msg)
                putString("proc", proc)
            }
            ctx.contentResolver.call(URI, "append", null, extras)
        }
    }

    /** 返回 null 表示"通道不可用/键不存在"，由调用方回退到本地读 */
    fun readPref(context: Context?, key: String): Bundle? {
        val ctx = context ?: return null
        return runCatching {
            val extras = Bundle().apply { putString("token", RemotePrefs.token()) }
            ctx.contentResolver.call(URI, "getPref", key, extras)
        }.getOrNull()?.takeIf { it.getBoolean("ok", false) && it.getBoolean("found", false) }
    }

    /**
     * 读布尔偏好。
     *
     * 【历史 bug】旧实现写成 `readPref(...)?.let { ... } ?: def`，
     * 而 `readPref` 不可达时返回 null → 这里直接给出 `def`，**永远不返回 null**。
     * 于是 [RemotePrefs.bool] 里 `if (v != null) return v` 恒成立，
     * XSharedPreferences 回退链彻底失效：provider 一旦不可达（目标应用刚启动、
     * 模块进程被杀、或 binder 异常），所有开关都会静默回到默认值 ——
     * 这正是"详细日志开关拨了不生效"的根因之一。
     *
     * 现在：只有 provider 明确返回了 bool 值才采用，否则返回 null 交由调用方回退。
     */
    fun readPrefBool(context: Context?, key: String): Boolean? {
        val b = readPref(context, key) ?: return null
        return if (b.getString("type") == "bool") b.getBoolean("bool", false) else null
    }

    /**
     * `getPref` 的三态结果：区分「provider 不可达」与「键确实不存在」。
     *
     * 旧实现把两者都折叠成 `null`；对于「读取失败时不要误判成未配置」
     * 的场景（例如按设备锁定档位），必须知道是"没锁"还是"读不到"。
     *
     * 判定依据是 LogProvider `getPref` 的返回字段：
     *  - `ok=true, found=false` → 模块进程可访问，只是这个键没写过 → [NotFound]
     *  - `found=true, type=string` → [Value]
     *  - `call` 抛异常 / 返回 null / `ok=false` → [Unavailable]
     */
    sealed class PrefLookup {
        data class Value(val value: String) : PrefLookup()
        object NotFound : PrefLookup()
        object Unavailable : PrefLookup()
    }

    fun lookupPrefString(context: Context?, key: String): PrefLookup {
        val ctx = context ?: return PrefLookup.Unavailable
        val b = runCatching {
            val extras = Bundle().apply { putString("token", RemotePrefs.token()) }
            ctx.contentResolver.call(URI, "getPref", key, extras)
        }.getOrNull() ?: return PrefLookup.Unavailable
        if (!b.getBoolean("ok", false)) return PrefLookup.Unavailable
        if (!b.getBoolean("found", false)) return PrefLookup.NotFound
        if (b.getString("type") != "string") return PrefLookup.NotFound
        return PrefLookup.Value(b.getString("string") ?: "")
    }

    fun heartbeat(context: Context?, payload: String) {
        val ctx = context ?: return
        runCatching {
            val extras = Bundle().apply {
                putString("token", RemotePrefs.token())
                putString("payload", payload)
                putString("proc", HookLog.processName())
            }
            ctx.contentResolver.call(URI, "heartbeat", null, extras)
        }
    }

    /** Hook 侧上报当前输出设备，由模块进程累积到 known_devices（设置页列出可锁定设备） */
    fun reportDevice(context: Context?, id: String, label: String) {
        val ctx = context ?: return
        runCatching {
            val extras = Bundle().apply {
                putString("token", RemotePrefs.token())
                putString("id", id)
                putString("label", label)
            }
            ctx.contentResolver.call(URI, "setDevice", null, extras)
        }
    }

    /**
     * 上报"当前实际档位"。
     *
     * 为什么需要专用通道：档位状态存在**目标应用自己的** SharedPreferences 里
     * （不同 uid，模块进程读不到），UI 只能靠 Hook 侧主动推。
     *
     * 上报时机（见 EffectSwitchEngine）：
     *   - 模块下发命令并 apply 成功
     *   - 蓝牙/有线事件触发自动切换
     *   - 用户在「音质音效」页面里手动切档位被捕获
     *
     * 这样 UI 上的高亮才能与真实档位保持一致。
     */
    fun reportEffect(context: Context?, value: String) {
        val ctx = context ?: return
        runCatching {
            val extras = Bundle().apply {
                putString("token", RemotePrefs.token())
                putString("value", value)
                putString("proc", HookLog.processName())
            }
            ctx.contentResolver.call(URI, "setEffect", null, extras)
        }
    }

    /** 上报 Hook 侧"切换入口（pref/listener）是否就绪" */
    fun reportReady(context: Context?, ready: Boolean) {
        val ctx = context ?: return
        runCatching {
            val extras = Bundle().apply {
                putString("token", RemotePrefs.token())
                putBoolean("value", ready)
            }
            ctx.contentResolver.call(URI, "setReady", null, extras)
        }
    }

    /**
     * 上报目标应用里沉浸声的实际开关状态。
     *
     * 与档位同理：状态在目标应用自己的 Preference 里，模块进程读不到，
     * 只能由 Hook 侧在切换/捕获到变化时推送，主页两个按钮据此实时高亮。
     */
    fun reportSpatial(context: Context?, on: Boolean) {
        val ctx = context ?: return
        runCatching {
            val extras = Bundle().apply {
                putString("token", RemotePrefs.token())
                putBoolean("value", on)
                putString("proc", HookLog.processName())
            }
            ctx.contentResolver.call(URI, "setSpatial", null, extras)
        }
    }

    /**
     * 上报 Hook 侧**实际读到**的「详细日志」开关值。
     *
     * 为什么需要：开关拨了之后，Hook 侧到底有没有生效，UI 完全不知道 ——
     * 用户只能靠"日志有没有变多"这种间接现象猜。
     * 现在 Hook 侧每次刷新配置后把真实读到的值推回来，
     * UI 在「详细日志」行直接显示"Hook 侧实际：开/关"，一眼可确认。
     */
    fun reportDiag(context: Context?, enabled: Boolean) {
        val ctx = context ?: return
        runCatching {
            val extras = Bundle().apply {
                putString("token", RemotePrefs.token())
                putBoolean("value", enabled)
            }
            ctx.contentResolver.call(URI, "setDiag", null, extras)
        }
    }
}
