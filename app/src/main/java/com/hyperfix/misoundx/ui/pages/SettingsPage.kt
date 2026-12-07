package com.hyperfix.misoundx.ui.pages

import android.app.Activity
import android.view.View
import android.widget.Switch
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
    }

    private fun onOff(v: Boolean): String =
        activity.getString(if (v) R.string.state_on else R.string.state_off)

    /** 触发一次点击触感（供整行点击场景使用；开关本体不要调） */
    fun clickHaptic(view: View) = Haptics.click(view)
}
