package com.hyperfix.misoundx.core

import android.content.Context
import android.content.SharedPreferences
import java.util.UUID

/** 模块自身（UI 进程）读写配置。Hook 侧请用 [RemotePrefs]。 */
object Prefs {

    fun sp(context: Context): SharedPreferences {
        val base = context.applicationContext ?: context
        return base.getSharedPreferences(PrefKeys.FILE, Context.MODE_PRIVATE)
    }

    /** 默认关闭：与 Hook 侧 LiveConfig 的 fail-closed 语义一致（未写入时不产生 D 级日志） */
    fun isDiagnosticEnabled(context: Context): Boolean =
        sp(context).getBoolean(PrefKeys.DIAGNOSTIC, false)

    fun setBoolean(context: Context, key: String, value: Boolean) {
        sp(context).edit().putBoolean(key, value).apply()
    }

    fun setString(context: Context, key: String, value: String) {
        sp(context).edit().putString(key, value).apply()
    }

    /** 删除配置键（设备解锁用：删掉 `device_lock_<id>` 即恢复未锁定） */
    fun remove(context: Context, key: String) {
        sp(context).edit().remove(key).apply()
    }

    /**
     * 首次使用时生成一个随机串，用于跨进程日志通道的弱校验（见 LogProvider 的注释）。
     * 目标应用进程通过 XSharedPreferences 读到同一个值后随请求一起发回。
     */
    fun ensureToken(context: Context): String {
        val sp = sp(context)
        val exist = sp.getString(PrefKeys.IPC_TOKEN, null)
        if (!exist.isNullOrEmpty()) return exist
        val token = UUID.randomUUID().toString().replace("-", "")
        sp.edit().putString(PrefKeys.IPC_TOKEN, token).commit()
        return token
    }
}
