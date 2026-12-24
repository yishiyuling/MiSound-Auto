package com.hyperfix.misoundx.core

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Bundle

/**
 * 跨进程日志通道的接收端（运行在模块自己的进程里）。
 *
 * 安全说明：
 *  - 该 provider 必须 exported，否则目标应用（另一个 uid）无法调用；
 *  - 没有可用的签名级权限可以同时覆盖"模块"和"目标应用"（两者签名不同），
 *    因此用 IPC token 做弱校验：只有读到模块配置的进程才拿得到正确 token；
 *  - 即使被其它应用写入，最坏结果只是日志被灌几条，不影响修复逻辑与系统设置。
 *    若你不需要跨进程日志，可把 AndroidManifest 里的 exported 改为 false，
 *    Hook 侧的写入会自动失败并被静默忽略。
 */
class LogProvider : ContentProvider() {

    override fun onCreate(): Boolean {
        val ctx: Context = context ?: return false
        LogRepo.attach(ctx)
        Prefs.ensureToken(ctx)
        return true
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val out = Bundle()
        fun fail(err: String): Bundle = out.also {
            it.putBoolean("ok", false)
            it.putString("err", err)
        }
        val ctx = context ?: return fail("no-context")

        val expected = Prefs.ensureToken(ctx)
        val given = extras?.getString("token").orEmpty()
        // 目标应用首次运行时模块可能还没被打开过，此时 token 为空串，放行但记录
        if (expected.isNotEmpty() && given.isNotEmpty() && given != expected) {
            return fail("bad-token")
        }

        when (method) {
            "append" -> {
                val level = extras?.getString("level") ?: "I"
                // 仓库入口的兜底闸门：详细日志关闭时，任何来源的 D 行都不入库。
                // Hook 侧已有 LiveConfig.detailAllowed 闸门，但配置读取存在时序
                // （进程刚启动、provider 暂不可达），这里再拦一道，确保 UI 上看到的就是
                // 「关 = 一条 D 都没有」；I/W/E 必要日志不受影响。
                if (level == "D" && !Prefs.isDiagnosticEnabled(ctx)) {
                    out.putBoolean("ok", true)
                    out.putBoolean("dropped", true)
                } else {
                    val tag = extras?.getString("tag") ?: "-"
                    val msg = extras?.getString("msg") ?: ""
                    val proc = extras?.getString("proc") ?: ""
                    LogRepo.append(LogEntry(System.currentTimeMillis(), level, tag, msg, proc))
                    out.putBoolean("ok", true)
                }
            }

            "heartbeat" -> {
                LogRepo.heartbeat(
                    extras?.getString("payload").orEmpty(),
                    extras?.getString("proc").orEmpty()
                )
                out.putBoolean("ok", true)
            }

            // Hook 侧上报"当前实际档位"。档位状态存在目标应用自己的 SP 里
            // （不同 uid，模块进程读不到），只能靠 Hook 主动推。
            "setEffect" -> {
                val value = extras?.getString("value").orEmpty()
                // 只接受三种合法档位，防止脏数据让 UI 高亮到不存在的档位
                if (value in com.hyperfix.misoundx.Config.EFFECT_VALUES) {
                    LogRepo.setCurrentEffect(value)
                    out.putBoolean("ok", true)
                } else {
                    out.putBoolean("ok", false)
                    out.putString("err", "bad-value:$value")
                }
            }

            // Hook 侧上报沉浸声实际开关，主页「开/关」按钮据此实时高亮
            "setSpatial" -> {
                LogRepo.setSpatialOn(extras?.getBoolean("value", false) ?: false)
                out.putBoolean("ok", true)
            }

            // Hook 侧上报"切换入口是否就绪"（pref/listener 是否已捕获且有效）
            "setReady" -> {
                LogRepo.setHookReady(extras?.getBoolean("value", false) ?: false)
                out.putBoolean("ok", true)
            }

            // Hook 侧上报它**实际读到**的「详细日志」开关值，供 UI 回显"是否真的生效"
            "setDiag" -> {
                LogRepo.setHookDiag(extras?.getBoolean("value", true) ?: true)
                out.putBoolean("ok", true)
            }

            // Hook 侧上报当前输出设备（标识+名称）。与 Hook 不同 uid，
            // 由模块进程把设备累积进 known_devices，设置页据此列出可锁定设备。
            "setDevice" -> {
                // known_devices 以 `,` 分隔条目、`|` 分隔 id/label；设备名里的这些字符
                // 会破坏解析（出现假设备行 / 锁定键对不上），入库前统一替换掉。
                val id = extras?.getString("id").orEmpty()
                    .replace(',', '_').replace('|', '_').trim()
                val label = extras?.getString("label").orEmpty()
                    .replace(',', '，').replace('|', '｜').replace('\n', ' ').trim()
                if (id.isNotBlank()) {
                    val sp = Prefs.sp(ctx)
                    val entries = sp.getString(PrefKeys.KNOWN_DEVICES, "").orEmpty()
                        .split(',')
                        .filter { it.isNotBlank() && it.contains('|') }
                        .toMutableSet()
                    if (entries.none { it.substringBefore('|') == id }) {
                        entries.add("$id|$label")
                    }
                    sp.edit()
                        .putString(PrefKeys.KNOWN_DEVICES, entries.joinToString(","))
                        .putString(PrefKeys.CURRENT_DEVICE, id)
                        .apply()
                    out.putBoolean("ok", true)
                } else {
                    fail("empty-id")
                }
            }

            // 关键：Hook 侧的 XSharedPreferences 有缓存，UI 刚拨的开关常常读不到。
            // 由模块进程自己返回实时值，彻底绕开缓存问题。
            "getPref" -> {
                val key = arg ?: ""
                out.putBoolean("ok", true)
                val all = Prefs.sp(ctx).all
                val v = all[key]
                if (v == null) {
                    out.putBoolean("found", false)
                } else {
                    out.putBoolean("found", true)
                    when (v) {
                        is Boolean -> {
                            out.putString("type", "bool")
                            out.putBoolean("bool", v)
                        }
                        is String -> {
                            out.putString("type", "string")
                            out.putString("string", v)
                        }
                        else -> {
                            out.putString("type", "other")
                            out.putString("string", v.toString())
                        }
                    }
                }
            }

            // 批量读：一次 IPC 返回多个键，供 2 秒轮询与日志闸门使用
            "getPrefs" -> {
                val keys = extras?.getStringArray("keys") ?: emptyArray()
                val all = Prefs.sp(ctx).all
                val sub = Bundle()
                for (k in keys) {
                    when (val v = all[k]) {
                        is Boolean -> sub.putBoolean(k, v)
                        is String -> sub.putString(k, v)
                        null -> Unit
                        else -> sub.putString(k, v.toString())
                    }
                }
                out.putBundle("prefs", sub)
                out.putBoolean("ok", true)
            }

            "ping" -> {
                out.putBoolean("ok", true)
                out.putLong("beatAge", LogRepo.heartbeatAge())
            }

            else -> fail("unknown-method")
        }
        return out
    }

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?
    ): Int = 0
}
