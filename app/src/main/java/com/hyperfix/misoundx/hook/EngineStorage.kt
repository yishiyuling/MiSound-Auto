package com.hyperfix.misoundx.hook

import android.content.Context
import android.content.Intent
import com.hyperfix.misoundx.Config
import com.hyperfix.misoundx.core.HookLog
import com.hyperfix.misoundx.core.PrefKeys
import com.hyperfix.misoundx.core.RemotePrefs

/**
 * 引擎持久化存储：状态 SP、目标应用偏好定位/同步与 A 方案直写兜底。
 * 从 EffectSwitchEngine 拆出，避免状态机文件继续膨胀。
 */
internal class EngineStorage {

    @Volatile
    private var prefStoreName: String? = null

    private var lastFallbackAt = 0L
    private var lastFallbackValue: String? = null

    data class PersistedApplied(
        val device: String,
        val value: String?,
        val lock: String?,
        val lastCmd: String
    )

    fun state(context: Context) =
        context.getSharedPreferences(EffectSwitchEngine.STATE_FILE, Context.MODE_PRIVATE)

    fun readApplied(context: Context): PersistedApplied {
        val sp = state(context)
        val dev = sp.getString(EffectSwitchEngine.KEY_LAST_APPLIED_DEVICE, "") ?: ""
        val value = sp.getString(EffectSwitchEngine.KEY_LAST_APPLIED, null)
            ?.takeIf { it in Config.EFFECT_VALUES }
        val lock = sp.getString(EffectSwitchEngine.KEY_LAST_APPLIED_LOCK, "")
            ?.takeIf { it.isNotEmpty() }
        val lastCmd = sp.getString(EffectSwitchEngine.KEY_LAST_CMD, "") ?: ""
        return PersistedApplied(dev, value, lock, lastCmd)
    }

    fun persistApplied(context: Context, device: String, value: String?, lock: String?) {
        runCatching {
            state(context).edit()
                .putString(EffectSwitchEngine.KEY_LAST_APPLIED, value ?: "")
                .putString(EffectSwitchEngine.KEY_LAST_APPLIED_DEVICE, device)
                .putString(EffectSwitchEngine.KEY_LAST_APPLIED_LOCK, lock ?: "")
                .apply()
        }
    }

    fun lastUserEffect(context: Context): String? {
        val v = state(context).getString(EffectSwitchEngine.KEY_LAST_USER, null) ?: return null
        if (v !in Config.EFFECT_VALUES || v == Config.EFFECT_NONE) {
            state(context).edit()
                .remove(EffectSwitchEngine.KEY_LAST_USER)
                .remove(EffectSwitchEngine.KEY_LAST_USER_DEVICE)
                .apply()
            return null
        }
        return v
    }

    fun rememberUserChoice(cls: String, value: String) {
        val ctx = com.hyperfix.misoundx.core.HookEnv.context() ?: return
        state(ctx).edit()
            .putString(EffectSwitchEngine.KEY_LAST_USER, value)
            .putString(EffectSwitchEngine.KEY_LAST_USER_DEVICE, cls)
            .apply()
        HookLog.d(EffectSwitchEngine.TAG, "记住用户档位=$value（设备=$cls）")
    }

    fun setCmdCursor(context: Context, raw: String) {
        runCatching { state(context).edit().putString(EffectSwitchEngine.KEY_LAST_CMD, raw).apply() }
    }

    fun spatialForced(context: Context): Boolean =
        state(context).getBoolean(EffectSwitchEngine.KEY_SPATIAL_FORCED, false)

    fun setSpatialForced(context: Context, on: Boolean) {
        state(context).edit().putBoolean(EffectSwitchEngine.KEY_SPATIAL_FORCED, on).apply()
    }

    fun cacheStoreName(preference: Any) {
        if (prefStoreName != null) return
        runCatching {
            val pm = HookDsl.callMethod(preference, "getPreferenceManager") ?: return
            val name = HookDsl.callMethod(pm, "getSharedPreferencesName") as? String
            if (!name.isNullOrEmpty()) {
                prefStoreName = name
                HookLog.i(EffectSwitchEngine.TAG, "档位偏好存储：$name")
            }
        }
    }

    private fun fallbackStoreName(context: Context): String? {
        prefStoreName?.let { return it }
        val candidates = listOf(
            context.packageName + "_preferences",
            "com.miui.misound_preferences"
        )
        for (name in candidates.distinct()) {
            val sp = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            if (sp.contains(Config.EFFECT_KEY)) {
                prefStoreName = name
                return name
            }
        }
        return null
    }

    fun resolveStoreName(context: Context): String? {
        prefStoreName?.let { return it }
        fallbackStoreName(context)?.let { return it }
        runCatching {
            val dir = java.io.File(context.applicationInfo.dataDir, "shared_prefs")
            val hit = dir.listFiles()?.firstOrNull { f ->
                f.isFile && f.name.endsWith(".xml") &&
                    runCatching { f.readText().contains(Config.EFFECT_KEY) }.getOrDefault(false)
            } ?: return@runCatching
            val name = hit.name.removeSuffix(".xml")
            prefStoreName = name
            HookLog.i(EffectSwitchEngine.TAG, "档位偏好存储（扫描）：$name")
            return name
        }
        return null
    }

    fun syncStoredState(
        context: Context,
        effect: String? = null,
        spatial: Boolean? = null,
        reason: String
    ) {
        if (effect == null && spatial == null) return
        runCatching {
            val name = resolveStoreName(context) ?: (context.packageName + "_preferences")
            val sp = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            val edit = sp.edit()
            var changed = false
            if (effect != null) {
                val old = sp.getString(Config.EFFECT_KEY, null)
                if (old != effect) {
                    edit.putString(Config.EFFECT_KEY, effect)
                    HookLog.d(EffectSwitchEngine.TAG, "同步偏好存储：$old → $effect（$name，$reason）")
                    changed = true
                }
            }
            if (spatial != null) {
                val had = sp.contains(Config.SPATIAL_KEY)
                val old = sp.getBoolean(Config.SPATIAL_KEY, false)
                if (!had || old != spatial) {
                    edit.putBoolean(Config.SPATIAL_KEY, spatial)
                    HookLog.d(
                        EffectSwitchEngine.TAG,
                        "同步沉浸声偏好：${if (had) old.toString() else "无"} → $spatial（$name，$reason）"
                    )
                    changed = true
                }
            }
            if (changed) edit.commit()
            runCatching {
                context.sendBroadcast(
                    Intent(Config.REFRESH_ACTION).setPackage(Config.TARGET_PACKAGES.first())
                )
            }
        }.onFailure { HookLog.d(EffectSwitchEngine.TAG, "同步偏好存储失败：${it.javaClass.simpleName}") }
    }

    fun fallbackWrite(context: Context, value: String, reason: String): Boolean {
        if (!RemotePrefs.bool(context, PrefKeys.AUTO_WAKE_ENTRY, true)) return false
        val now = System.currentTimeMillis()
        if (value == lastFallbackValue && now - lastFallbackAt < EffectSwitchEngine.FALLBACK_THROTTLE_MS) {
            return false
        }
        val name = resolveStoreName(context) ?: (context.packageName + "_preferences")
        return runCatching {
            val sp = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            val old = sp.getString(Config.EFFECT_KEY, null)
            sp.edit().putString(Config.EFFECT_KEY, value).commit()
            runCatching {
                context.sendBroadcast(
                    Intent(Config.REFRESH_ACTION).setPackage(Config.TARGET_PACKAGES.first())
                )
            }
            lastFallbackAt = now
            lastFallbackValue = value
            HookLog.i("Cal", "$value（engine:fallback-sp, old=$old, store=$name, $reason）")
            true
        }.getOrDefault(false)
    }
}
