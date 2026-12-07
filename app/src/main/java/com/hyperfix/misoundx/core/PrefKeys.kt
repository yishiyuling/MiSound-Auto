package com.hyperfix.misoundx.core

/** 模块配置键。UI 与 Hook 两侧共用，改名等于配置失效，谨慎修改。 */
object PrefKeys {
    /** 必须与核心模块使用同一个文件名，LSPosed 的 xposedsharedprefs 才能读到 */
    const val FILE = "hyperfix_prefs"

    const val ENABLED = "enabled"                        // 总开关
    const val RESTORE_ON_DISCONNECT = "restore_on_disconnect" // 断开蓝牙后恢复音效
    const val DIAGNOSTIC = "diagnostic_logging"          // 详细日志
    const val IPC_TOKEN = "ipc_token"                    // 跨进程日志通道校验串
}
