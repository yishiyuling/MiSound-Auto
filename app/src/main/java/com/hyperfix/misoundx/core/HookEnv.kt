package com.hyperfix.misoundx.core

import android.content.Context
import android.app.AndroidAppHelper

/** 目标应用进程内的 Context 缓存。拿不到时返回 null，调用方必须做空判断。 */
object HookEnv {

    @Volatile
    private var ctx: Context? = null

    fun attach(context: Context?) {
        if (context != null && ctx == null) {
            ctx = context.applicationContext ?: context
        }
    }

    fun context(): Context? {
        ctx?.let { return it }
        return try {
            val app = AndroidAppHelper.currentApplication()
            if (app != null) ctx = app
            app
        } catch (t: Throwable) {
            null
        }
    }

    fun hasContext(): Boolean = ctx != null
}
