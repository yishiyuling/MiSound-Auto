package com.hyperfix.misoundx.ui

/**
 * 界面与刷新相关的度量常量（单一来源）。
 *
 * View 时代的按压/光效/玻璃/环境色采样参数已随对应 View 类一并移除（见 docs/09）。
 */
object UiMetrics {

    /** 状态心跳轮询周期 */
    const val TICK_MS = 2_000L

    /** 判定"心跳新鲜"的阈值 */
    const val FRESH_MS = 60_000L

    /**
     * 命令回执超时：手动指令发出后等待"实际档位回报"的最长时间。
     * 必须大于 2 秒轮询周期，超时后兜底解锁，避免按钮永久禁用。
     */
    const val PENDING_TIMEOUT_MS = 2_800L

    /** 启动遮罩最短时长（从进程创建算起），等系统图标展开动画播完 */
    const val LAUNCH_HOLD_MS = 400L

    /** 请求的高刷新率 */
    const val PREFERRED_REFRESH_HZ = 120f

    /** 心跳超过该时长视为目标应用已失活（进程被杀/冻结） */
    const val HEARTBEAT_STALE_MS = 180_000L
}
