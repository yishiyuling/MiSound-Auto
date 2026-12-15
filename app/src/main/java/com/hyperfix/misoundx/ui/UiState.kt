package com.hyperfix.misoundx.ui

/**
 * 主页状态卡快照 —— 状态计算与视图渲染分离。
 *
 * 由 AppState.buildStatus() 从 LogRepo / Prefs 算出，再交给 Compose 渲染。
 * 所有字段不可变：一次刷新产出一个新快照。
 */
data class StatusUiState(
    /** 状态行文字，如"运行中 · 12 秒前" */
    val statusText: String,
    /** 状态圆点颜色资源 id（`R.color.hx_dot_*`） */
    val dotColorRes: Int,
    /** 注入来源 */
    val beatText: String,
    /** 已装规则 */
    val rulesText: String,
    /** 最近切换 */
    val lastWriteText: String,
    /** 模块总开关是否开启 —— 决定切换按钮是否可用 */
    val enabled: Boolean
)
