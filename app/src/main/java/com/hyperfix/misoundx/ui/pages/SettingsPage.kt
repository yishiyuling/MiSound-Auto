package com.hyperfix.misoundx.ui.pages

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import com.hyperfix.misoundx.Config
import com.hyperfix.misoundx.R
import com.hyperfix.misoundx.core.PrefKeys
import com.hyperfix.misoundx.core.Prefs
import com.hyperfix.misoundx.ui.Haptics
import com.hyperfix.misoundx.ui.UiHost

/**
 * 设置页：4 个开关。
 * 「优先高刷新率」已从界面移除（Requirement 2），应用仍按已保存偏好申请高刷。
 * 「详细日志」开关及其回显已整体移除（日志页同步移除），配置键仍保留在底层。
 *
 * 【设计来源】借鉴 HyperExtreme 的 `ui/<Name>Page.kt` 组织方式。
 *
 * 【触感约束】Switch 内部**已经振过一次**，所以 `setOnCheckedChangeListener`
 * 里不要再调触感 —— 否则一次点击连振两下。开关本体的反馈交给系统控件。
 */
class SettingsPage(
    private val activity: Activity,
    private val root: View,
    private val host: UiHost
) {

    /** 设置页需要宿主代为执行的跨页动作（note/toast/触感来自 [UiHost]） */
    interface Host : UiHost {
        /** 高刷新率开关变化后重新申请窗口参数 */
        fun onRefreshRateChanged()
    }

    private val switchEnable: Switch = root.findViewById(R.id.switchEnable)
    private val switchAuto: Switch = root.findViewById(R.id.switchAuto)
    private val switchSpatial: Switch = root.findViewById(R.id.switchSpatial)
    private val switchSpatialRestore: Switch = root.findViewById(R.id.switchSpatialRestore)
    private val deviceLockList: LinearLayout = root.findViewById(R.id.deviceLockList)

    /** 全部开关，供宿主统一挂交互光效（开关没有按压缩放，单独挂） */
    val switches: List<Switch>
        get() = listOf(
            switchEnable, switchAuto, switchSpatial, switchSpatialRestore
        )

    fun wire(host: Host) {
        switchEnable.isChecked = Prefs.isEnabled(activity)

        switchEnable.setOnCheckedChangeListener { _, v ->
            Prefs.setBoolean(activity, PrefKeys.ENABLED, v)
            host.note("${activity.getString(R.string.switch_master)} → ${onOff(v)}")
        }

        switchAuto.isChecked = Prefs.sp(activity).getBoolean("rule_auto", true)
        switchAuto.setOnCheckedChangeListener { _, v ->
            Prefs.setBoolean(activity, "rule_auto", v)
            host.note("蓝牙自动切换 → ${onOff(v)}")
        }

        switchSpatial.isChecked =
            Prefs.sp(activity).getBoolean(Config.PREF_SPATIAL_WITH_DOLBY, true)
        switchSpatial.setOnCheckedChangeListener { _, v ->
            Prefs.setBoolean(activity, Config.PREF_SPATIAL_WITH_DOLBY, v)
            host.note("杜比联动沉浸声 → ${onOff(v)}")
        }

        switchSpatialRestore.isChecked =
            Prefs.sp(activity).getBoolean(Config.PREF_SPATIAL_RESTORE, true)
        switchSpatialRestore.setOnCheckedChangeListener { _, v ->
            Prefs.setBoolean(activity, Config.PREF_SPATIAL_RESTORE, v)
            host.note("切走还原沉浸声 → ${onOff(v)}")
        }

        renderDeviceLocks()
    }

    // ---------- 按设备锁定档位 ----------

    /**
     * 渲染设备锁定列表：扬声器固定一行 + Hook 上报过的蓝牙/有线设备。
     * 每个设备三个档位按钮，点击写入 `device_lock_<id>`（模块 SP），
     * Hook 侧在下次设备事件时实时读到并硬锁。
     */
    fun renderDeviceLocks() {
        deviceLockList.removeAllViews()
        val sp = Prefs.sp(activity)
        val current = sp.getString(PrefKeys.CURRENT_DEVICE, "").orEmpty()

        val devices = mutableListOf<Pair<String, String>>()
        devices.add("speaker" to activity.getString(R.string.device_lock_speaker))
        sp.getString(PrefKeys.KNOWN_DEVICES, "").orEmpty()
            .split(',')
            .filter { it.isNotBlank() }
            .forEach { entry ->
                val id = entry.substringBefore('|')
                val label = entry.substringAfter('|', id)
                if (id != "speaker") devices.add(id to label)
            }

        if (devices.size == 1) {
            val empty = TextView(activity).apply {
                text = activity.getString(R.string.device_lock_empty)
                textSize = 13f
                setTextColor(activity.getColor(R.color.hx_text_secondary))
            }
            deviceLockList.addView(empty)
        }

        devices.forEach { (id, label) -> deviceLockList.addView(buildDeviceRow(id, label, id == current)) }
    }

    private fun buildDeviceRow(id: String, label: String, isCurrent: Boolean): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val title = TextView(activity).apply {
            text = if (isCurrent) "$label　·　${activity.getString(R.string.device_lock_current)}" else label
            textSize = 14f
            setTextColor(activity.getColor(R.color.hx_text_primary))
            setPadding(0, 0, 0, activity.dp(4))
        }
        row.addView(title)

        val track = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundResource(R.drawable.bg_segment_track)
            val p = activity.dp(3)
            setPadding(p, p, p, p)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val locked = Prefs.sp(activity).getString(PrefKeys.DEVICE_LOCK_PREFIX + id, "").orEmpty()
        val segments = listOf(
            Config.EFFECT_MISOUND to R.string.btn_misound,
            Config.EFFECT_DOLBY to R.string.btn_dolby,
            Config.EFFECT_NONE to R.string.btn_none
        )
        val buttons = mutableListOf<TextView>()
        segments.forEachIndexed { i, (value, labelRes) ->
            val btn = TextView(activity).apply {
                text = activity.getString(labelRes)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, activity.dp(40), 1f).apply {
                    if (i > 0) marginStart = activity.dp(4)
                }
                setOnClickListener {
                    Haptics.click(this)
                    Prefs.setString(activity, PrefKeys.DEVICE_LOCK_PREFIX + id, value)
                    buttons.forEach { b -> paintSegment(b, b.tag as String == value) }
                    host.note("${label}锁定 → ${activity.getString(labelRes)}")
                }
                tag = value
            }
            paintSegment(btn, locked == value)
            buttons.add(btn)
            track.addView(btn)
        }
        row.addView(track)
        return row
    }

    /** 复用主页分段控件的两套样式，保证选中/未选中尺寸一致不跳版 */
    private fun paintSegment(view: TextView, selected: Boolean) {
        view.setTextAppearance(
            if (selected) R.style.Text_HyperFix_SegmentSelected else R.style.Text_HyperFix_Segment
        )
        view.setBackgroundResource(
            if (selected) R.drawable.bg_btn_primary_state else R.drawable.bg_btn_ghost_state
        )
        view.setTextColor(activity.getColor(if (selected) R.color.hx_on_accent else R.color.glass_btn_text))
    }

    private fun Activity.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun onOff(v: Boolean): String =
        activity.getString(if (v) R.string.state_on else R.string.state_off)

    /** 触发一次点击触感（供整行点击场景使用；开关本体不要调） */
    fun clickHaptic(view: View) = Haptics.click(view)
}
