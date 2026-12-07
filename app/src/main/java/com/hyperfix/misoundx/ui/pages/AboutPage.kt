package com.hyperfix.misoundx.ui.pages

import android.view.View
import android.widget.TextView
import com.hyperfix.misoundx.R
import com.hyperfix.misoundx.ui.Haptics
import com.hyperfix.misoundx.ui.UiHost

/**
 * 关于页：版本 / 目标应用 / 接管方式 + 抓取日志入口。
 *
 * 【设计来源】借鉴 HyperExtreme 的 `ui/<Name>Page.kt` 组织方式。
 * 抓取日志需要宿主提供剪贴板与 Toast 能力，因此引入最小 [Host] 契约。
 */
class AboutPage(
    private val root: View,
    private val host: Host
) {

    /** 关于页需要宿主代为执行的动作 */
    interface Host : UiHost {
        /** 把运行日志复制到剪贴板 */
        fun captureLog()

        /** 打开项目 GitHub 仓库 */
        fun openGitHub()
    }

    private val tvVersion: TextView = root.findViewById(R.id.tvAboutVersion)
    private val tvTarget: TextView = root.findViewById(R.id.tvAboutTarget)
    private val btnCaptureLog: View = root.findViewById(R.id.btnCaptureLog)
    private val btnGitHub: View = root.findViewById(R.id.btnGitHub)

    /** 需要按压反馈与光效的控件 */
    val clickableViews: List<View>
        get() = listOf(btnCaptureLog, btnGitHub)

    fun wire() {
        btnCaptureLog.setOnClickListener {
            Haptics.click(btnCaptureLog)
            host.captureLog()
        }
        btnGitHub.setOnClickListener {
            Haptics.click(btnGitHub)
            host.openGitHub()
        }
    }

    fun render(version: String, target: String) {
        tvVersion.text = version
        tvTarget.text = target
    }
}
