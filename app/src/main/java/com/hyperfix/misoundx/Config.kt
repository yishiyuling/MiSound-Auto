package com.hyperfix.misoundx

/**
 * MiSoundX 全局配置。
 *
 * P0 阶段只放"骨架需要"的常量；P1/P2 的键名、类名在各自阶段追加，
 * 避免一开始就把未验证的东西写死。
 */
object Config {

    const val VERSION = "0.41.1"

    /** 项目仓库地址（关于页「项目仓库」按钮跳转） */
    const val REPO_URL = "https://github.com/yishiyuling/MiSound-Auto"

    // ---------- 日志 ----------
    const val LOG_TAG = "MiSoundAuto"
    const val LOG_FILE_NAME = "hook.log"
    const val MAX_LOG_LINES = 300
    const val MIRROR_TO_XPOSED_LOG = true

    // ---------- 目标 ----------
    val TARGET_PACKAGES = setOf("com.miui.misound")
    const val TARGET_MAIN_ACTIVITY = "com.miui.misound.HeadsetSettingsActivity"

    /** 目标应用自己的 Application（来自其清单），用于尽早拿 Context */
    const val APP_APPLICATION_CLASS = "com.miui.misound.MiSoundApplication"
    val APP_CONTEXT_METHODS = listOf("attachBaseContext", "onCreate")

    const val HEARTBEAT_MIN_INTERVAL_MS = 3000L

    /**
     * 音效相关键的**全家族**。
     *
     * v0.2.1 只盯 effect_selection 一个键，结果"切小米音效/杜比"时它根本不变 ——
     * 真正被写的很可能是 misound_effect / dolby_effect 这类开关键。
     * 校准阶段必须广撒网，等确认了再收敛。
     */
    val EFFECT_KEYS = listOf(
        "effect_selection",
        "scenario_selection",
        "speaker_scenario_value",
        "misound_effect",
        "dolby_effect",
        "harman_kardon_enable",
        "spatial_audio",
        "spatial_audio_enabled",
        "audio_effect",
        "sound_effect"
    )

    /**
     * 档位取值（实测得到，2026-12-06 于小米14 / OS4）：
     *   小米音效 = "misound"、杜比全景声 = "dolby"、原声 = "none"
     * 这是 Preference 的值，不是 Settings 里的数字。
     */
    /** 音效档位在 Preference 里的 key（实测确认） */
    const val EFFECT_KEY = "effect_selection"

    const val EFFECT_MISOUND = "misound"
    const val EFFECT_DOLBY = "dolby"
    const val EFFECT_NONE = "none"
    val EFFECT_VALUES = listOf(EFFECT_MISOUND, EFFECT_DOLBY, EFFECT_NONE)

    /**
     * 沉浸声开关（杜比全景声的前置开关）。
     * 实测日志里出现过 `spatial_audio_switch → true`，是 Boolean 型 Preference。
     */
    const val SPATIAL_KEY = "spatial_audio_switch"

    /** 目标应用自己的刷新广播：直写偏好兜底后用它催目标应用重读 */
    const val REFRESH_ACTION = "miui.intent.action.ACTION_AUDIO_EFFECT_REFRESH"

    /** 手动命令槽中"沉浸声 开/关"的 payload（UI 写、Hook 解析） */
    const val CMD_SPATIAL_ON = "spatial:on"
    const val CMD_SPATIAL_OFF = "spatial:off"

    /** 切的杜比时是否顺带把沉浸声打开 */
    const val PREF_SPATIAL_WITH_DOLBY = "spatial_with_dolby"

    /** 切回其它档位时，是否把"模块打开的"沉浸声还原 */
    const val PREF_SPATIAL_RESTORE = "spatial_restore_on_switch"

    /** 输出设备标识：扬声器/外放（Hook 探测与 UI 设备列表共用的固定 id） */
    const val DEVICE_SPEAKER = "speaker"
}
