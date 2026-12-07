package com.hyperfix.misoundx.ui

import android.view.View

/**
 * 页面 Binder 与宿主 Activity 之间的**最小契约**。
 *
 * 【设计来源】借鉴 HyperExtreme 的 `ui/` 按职责分文件：
 * 每个页面自成一个文件、自持自己的 View 引用与渲染逻辑，
 * 不再让 MainActivity 变成持有 28 个 lateinit 字段的 God Class。
 *
 * Binder 需要宿主提供的能力只有三样：记日志、弹 Toast、触发触感。
 * 用接口而不是直接依赖 Activity，是为了让"这个 Binder 要什么"在类型上可见，
 * 也避免 Binder 反向拿到 Activity 后又去碰别的东西。
 */
interface UiHost {

    /** 记一条 UI 侧日志（写入 LogRepo） */
    fun note(line: String)

    /** 弹一个短 Toast */
    fun toast(message: String)

    /** 触发一次点击触感（统一入口，见 [Haptics]） */
    fun clickHaptic(view: View? = null)
}
