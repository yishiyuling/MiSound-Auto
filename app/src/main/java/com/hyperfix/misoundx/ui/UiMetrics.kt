package com.hyperfix.misoundx.ui

import android.view.animation.PathInterpolator

/**
 * 界面度量与动效参数的**单一来源**。
 *
 * 【设计来源】借鉴 HyperExtreme 的 `ui/nav/NavMetrics.kt` 组织方式：
 * 把一个界面区域相关的度量收敛到一处，并在注释里写清"这个数为什么是它"，
 * 而不是散落在多个文件的魔法数字里。
 *
 * 本文件只收**代码里直接写死的值**（Java/Kotlin 侧判断与绘制用的）；
 * 能进 XML 的值仍然走 `res/values/dimens.xml` —— 两边职责分开：
 *   dimens.xml  → 布局 XML 用的尺寸
 *   UiMetrics   → 代码里算位置 / 画图 / 设动效用的值
 * 同一个含义的值只在一处定义，避免改了一边忘了另一边。
 */
object UiMetrics {

    // ================= 动效 =================

    /**
     * 按压反馈曲线：cubic-bezier(.32,.72,0,1)。
     * 收尾快、不过冲 —— 与澎湃 OS 系统按钮的按压手感同档。
     */
    val PressInterpolator = PathInterpolator(0.32f, 0.72f, 0f, 1f)

    /** 按下：略微缩小，快速响应 */
    const val PRESS_SCALE = 0.97f
    const val PRESS_DOWN_MS = 150L

    /** 回弹：比按下稍慢，避免弹跳感 */
    const val PRESS_UP_MS = 200L

    /** 命令下发后按钮的短暂禁用时长（显示"已下发"） */
    const val FLASH_LOADING_MS = 700L

    /**
     * 命令回执超时：手动指令发出后等待"实际档位回报"的最长时间。
     * 必须大于 2 秒轮询周期，超时后兜底解锁，避免按钮永久禁用。
     */
    const val PENDING_TIMEOUT_MS = 2_800L

    // ================= 交互光效 =================

    /** 点击光晕的峰值半径（dp） */
    const val GLOW_TAP_RADIUS_DP = 96f

    /** 拖拽光流的轨迹半径（dp） */
    const val GLOW_TRAIL_RADIUS_DP = 44f

    /** 光斑颜色混入环境色的比例 */
    const val GLOW_AMBIENT_MIX = 0.25f

    // ================= 玻璃采样 =================

    /**
     * 玻璃降采样比例。
     * 有 RenderEffect 真模糊时采样 1/4 足够；纯降采样时需要更糊，用 1/8。
     */
    const val GLASS_BLUR_SCALE_REAL = 4
    const val GLASS_BLUR_SCALE_FALLBACK = 8

    /** 真高斯模糊半径（dp）：与 HyperOS puredThinGlass 材质一致 */
    const val GLASS_BLUR_RADIUS_DP = 20f

    /** 启动遮罩最短时长（从进程创建算起），等系统图标展开动画播完 */
    const val LAUNCH_HOLD_MS = 400L

    /** 交互光效寿命：按规范收敛到 150–200ms 的短促淡出 */
    const val GLOW_TAP_LIFE_MS = 200L
    const val GLOW_TRAIL_LIFE_MS = 150L

    /** 采样延迟：布局完成/滚动停止后等一帧再拍，避免拍到半成品 */
    const val GLASS_CAPTURE_DELAY_MS = 120L

    // ================= 环境色分析 =================

    /** 采样网格：16×8 足以代表整体，全量遍历纯属浪费 */
    const val ANALYZE_GRID_X = 16
    const val ANALYZE_GRID_Y = 8

    /** 自适应通透度：基准系数与增益 */
    const val ADAPTIVE_BASE = 0.85f
    const val ADAPTIVE_GAIN = 0.55f

    /** 自适应信号权重：偏离度 / 繁忙度 */
    const val ADAPTIVE_WEIGHT_DIVERGE = 0.6f
    const val ADAPTIVE_WEIGHT_BUSY = 0.4f

    /** 繁忙度放大倍数（亮度标准差通常远小于 1） */
    const val ADAPTIVE_BUSY_SCALE = 3f

    /** 不透明度下限相对基准的比例 */
    const val ADAPTIVE_MIN_RATIO = 0.75f

    // ================= 刷新 =================

    /** 状态心跳：2 秒一次，兼顾及时性与开销 */
    const val TICK_MS = 2_000L

    /** 判定"心跳新鲜"的阈值 */
    const val FRESH_MS = 60_000L

    /** 日志页最多渲染的行数 */
    const val MAX_LOG_LINES = 200

    /** 请求的高刷新率 */
    const val PREFERRED_REFRESH_HZ = 120f
}
