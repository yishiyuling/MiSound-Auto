package com.hyperfix.misoundx.ui

/**
 * 界面状态快照 —— **状态计算与视图渲染分离**。
 *
 * 【设计来源】借鉴 HyperExtreme 的 `ui/MaskUiState.kt`：
 * 页面状态收敛成一个对象，UI 层只负责"把状态画出来"，
 * 而不是在一个长方法里边算边 `textView.text = ...`。
 *
 * 好处：
 *  - 状态计算可以独立推理，不依赖 View 是否已经 inflate；
 *  - 同一份状态可以喂给多个视图（主页行、顶栏胶囊、关于页）；
 *  - 改动渲染方式时不会碰到业务判断。
 *
 * 所有字段都是**不可变**的：一次刷新产出一个新快照，
 * 不存在"算到一半被另一个线程改掉"的中间态。
 */

/**
 * 主页状态卡 + 顶栏胶囊的完整快照。
 *
 * 由 MainActivity 从数据源（LogRepo / Prefs）算出，再交给页面 Binder 渲染。
 */
data class StatusUiState(
    /** 状态行文字，如"运行中 · 12 秒前" */
    val statusText: String,
    /** 顶栏胶囊文字（比状态行更短） */
    val topStatusText: String,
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

/** 目标应用信息快照 */
data class TargetUiState(
    val text: String
)

/** 档位按钮的高亮状态 */
data class EffectSelectionState(
    /** 当前应高亮的档位取值；空串表示未知（三个都不高亮） */
    val current: String
)

/**
 * 主页「沉浸声 开 / 关」的高亮状态。
 *
 * null = Hook 侧尚未上报（两个都不高亮）；
 * true/false = 目标应用里沉浸声的实际开关状态。
 */
data class SpatialUiState(val on: Boolean?)
