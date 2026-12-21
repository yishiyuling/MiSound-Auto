package com.hyperfix.misoundx.core

/** 模块配置键。UI 与 Hook 两侧共用，改名等于配置失效，谨慎修改。 */
object PrefKeys {
    /** 必须与核心模块使用同一个文件名，LSPosed 的 xposedsharedprefs 才能读到 */
    const val FILE = "hyperfix_prefs"

    const val ENABLED = "enabled"                        // 总开关
    const val DIAGNOSTIC = "diagnostic_logging"          // 详细日志
    const val IPC_TOKEN = "ipc_token"                    // 跨进程日志通道校验串

    // ---------- 命令与规则 ----------
    /** 手动命令槽：UI 写入 "<payload>@<时间戳>"，Hook 2 秒轮询消费 */
    const val CMD_SLOT = "cmd_effect"
    /** 未锁定设备的自动切换开关：蓝牙切原声 / 其他恢复记忆 */
    const val RULE_AUTO = "rule_auto"
    /** 优先高刷新率（只影响本窗口） */
    const val HIGH_REFRESH = "high_refresh"
    /** 切换入口失效时自动拉起目标设置页（默认关） */
    const val AUTO_WAKE_ENTRY = "auto_wake_entry"

    // ---------- 按设备锁定档位 ----------
    /** 已发现设备列表，格式 "id|名称,id|名称"（Hook 上报后累积，设置页读取渲染） */
    const val KNOWN_DEVICES = "known_devices"
    /** 当前输出设备标识（Hook 上报，供设置页高亮） */
    const val CURRENT_DEVICE = "current_device_id"
    /** 单设备锁定档位的键前缀：device_lock_<设备标识> */
    const val DEVICE_LOCK_PREFIX = "device_lock_"
}
