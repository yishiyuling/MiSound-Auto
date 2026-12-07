package com.hyperfix.misoundx.ui.pages

import android.app.Activity
import android.content.res.ColorStateList
import android.view.View
import android.widget.TextView
import com.hyperfix.misoundx.Config
import com.hyperfix.misoundx.R
import com.hyperfix.misoundx.ui.EffectSelectionState
import com.hyperfix.misoundx.ui.Haptics
import com.hyperfix.misoundx.ui.SpatialUiState
import com.hyperfix.misoundx.ui.StatusUiState
import com.hyperfix.misoundx.ui.UiHost

/**
 * 主页：状态卡 + 切换卡。
 *
 * 【设计来源】借鉴 HyperExtreme 的 `ui/<Name>Page.kt` 组织方式 ——
 * 一页一个文件，自持 View 引用与渲染，宿主只管生命周期与跨页服务。
 *
 * 【职责边界】
 *  - 持有本页所有 View 引用
 *  - 把 [StatusUiState] / [EffectSelectionState] 画出来
 *  - 把用户点击转成"要做什么"，交给 [Host] 去执行
 *
 * 不做：读数据源、写偏好、下发命令 —— 这些都在宿主与 core 层。
 */
class HomePage(
    private val activity: Activity,
    private val root: View,
    private val host: UiHost
) {

    /** 主页需要宿主代为执行的跨页动作 */
    interface Host : UiHost {
        /** 下发一条命令（写偏好槽，目标进程轮询执行） */
        fun sendCommand(payload: String, label: String)

        /** 按钮进入"已下发"短暂禁用态 */
        fun flashLoading(view: TextView)
    }

    private val statusDot: View = root.findViewById(R.id.statusDot)
    private val tvStatusValue: TextView = root.findViewById(R.id.tvStatusValue)
    private val tvBeatValue: TextView = root.findViewById(R.id.tvBeatValue)
    private val tvTargetValue: TextView = root.findViewById(R.id.tvTargetValue)
    private val tvRulesValue: TextView = root.findViewById(R.id.tvRulesValue)
    private val tvLastWrite: TextView = root.findViewById(R.id.tvLastWrite)

    private val btnMisound: TextView = root.findViewById(R.id.btnMisound)
    private val btnDolby: TextView = root.findViewById(R.id.btnDolby)
    private val btnNone: TextView = root.findViewById(R.id.btnNone)
    private val btnSpatialOn: TextView = root.findViewById(R.id.btnSpatialOn)
    private val btnSpatialOff: TextView = root.findViewById(R.id.btnSpatialOff)

    /** 三个档位按钮与其取值，顺序即显示顺序 */
    private val segments: List<Pair<TextView, String>> = listOf(
        btnMisound to Config.EFFECT_MISOUND,
        btnDolby to Config.EFFECT_DOLBY,
        btnNone to Config.EFFECT_NONE
    )

    /** 全部可点击控件，供宿主统一挂按压反馈与光效 */
    val clickableViews: List<View>
        get() = listOf(btnMisound, btnDolby, btnNone, btnSpatialOn, btnSpatialOff)

    private var highlighted = ""

    /** 沉浸声开关的高亮状态；null = 未知（两个都不高亮） */
    private var spatialOn: Boolean? = null

    /**
     * 绑定命令按钮。
     *
     * 档位按钮会先乐观高亮（点了立刻有反馈），
     * 等 Hook 侧真正生效并上报后，会被真实值覆盖。
     */
    fun wireCommands(host: Host) {
        bindCommand(btnMisound, Config.EFFECT_MISOUND, "切换 → 小米音效", host)
        bindCommand(btnDolby, Config.EFFECT_DOLBY, "切换 → 杜比全景声", host)
        bindCommand(btnNone, Config.EFFECT_NONE, "切换 → 原声", host)
        bindCommand(btnSpatialOn, "spatial:on", "沉浸声 开", host)
        bindCommand(btnSpatialOff, "spatial:off", "沉浸声 关", host)
    }

    private fun bindCommand(view: TextView, payload: String, label: String, host: Host) {
        view.setOnClickListener {
            Haptics.click(view)
            // 沉浸声按钮：先本地点亮，立刻反馈；Hook 上报的真实值随后覆盖
            if (payload == "spatial:on" || payload == "spatial:off") {
                spatialOn = payload == "spatial:on"
                applySpatialSelection()
            }
            host.flashLoading(view)
            if (payload in Config.EFFECT_VALUES) {
                applyEffectSelection(EffectSelectionState(payload))
            }
            host.sendCommand(payload, label)
        }
    }

    /**
     * 用 Hook 上报的真实沉浸声状态刷新高亮。
     * 上报到达前本地点击已经点亮，上报到达后以实际状态为准。
     */
    fun renderSpatial(state: SpatialUiState) {
        spatialOn = state.on
        applySpatialSelection()
    }

    private fun applySpatialSelection() {
        applyButtonVisual(btnSpatialOn, spatialOn == true)
        applyButtonVisual(btnSpatialOff, spatialOn == false && spatialOn != null)
    }

    /**
     * setTextAppearance 只应用 TextAppearance 属性，不会改变 android:background ——
     * 这正是"档位高亮不实时更新"的根因：文字色变了，底色没换。
     * 因此文字外观、背景、文字颜色必须一起设置。
     */
    private fun applySegmentVisual(view: TextView, selected: Boolean) {
        view.setTextAppearance(
            if (selected) R.style.Text_HyperFix_SegmentSelected else R.style.Text_HyperFix_Segment
        )
        view.setBackgroundResource(
            if (selected) R.drawable.bg_btn_primary_state else R.drawable.bg_btn_ghost_state
        )
        view.setTextColor(activity.getColor(if (selected) R.color.hx_on_accent else R.color.glass_btn_text))
    }

    private fun applyButtonVisual(view: TextView, selected: Boolean) {
        view.setTextAppearance(
            if (selected) R.style.Text_HyperFix_ButtonPrimary else R.style.Text_HyperFix_ButtonGhost
        )
        view.setBackgroundResource(
            if (selected) R.drawable.bg_btn_primary_state else R.drawable.bg_btn_ghost_state
        )
        view.setTextColor(activity.getColor(if (selected) R.color.hx_on_accent else R.color.glass_btn_text))
    }

    /** 渲染状态卡 */
    fun renderStatus(state: StatusUiState) {
        tvStatusValue.text = state.statusText
        tvBeatValue.text = state.beatText
        tvRulesValue.text = state.rulesText
        tvLastWrite.text = state.lastWriteText
        statusDot.backgroundTintList =
            ColorStateList.valueOf(activity.getColor(state.dotColorRes))

        // 总开关关闭时，切换按钮同步禁用：避免"点了没反应"的错觉
        clickableViews.forEach { v ->
            v.isEnabled = state.enabled
            v.alpha = if (state.enabled) 1f else 0.5f
        }
    }

    /** 渲染目标应用信息 */
    fun renderTarget(text: String) {
        tvTargetValue.text = text
    }

    /**
     * 渲染档位高亮。
     *
     * 选中态与未选中态是两套尺寸一致的样式，切换不会跳版。
     * 取值为空表示未知 —— 三个都不高亮，不猜。
     */
    fun applyEffectSelection(state: EffectSelectionState) {
        if (state.current == highlighted) return
        highlighted = state.current
        segments.forEach { (view, value) -> applySegmentVisual(view, value == state.current) }
    }
}
