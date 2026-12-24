package com.hyperfix.misoundx.ui

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import com.hyperfix.misoundx.core.LogRepo
import com.hyperfix.misoundx.core.Prefs
import com.hyperfix.misoundx.ui.compose.AppRoot
import com.hyperfix.misoundx.ui.compose.AppState

/**
 * 主界面入口（v0.30.0 起整体迁移到 Compose）。
 *
 * 这里只保留与界面无关的初始化：
 *  - 日志仓库挂载与 IPC token 准备
 *  - 导航条对比度关闭（保持沉浸）
 *  - 高刷新率申请
 *
 * 所有业务链路（Prefs / LogRepo / cmd_effect 命令槽）保持不变，
 * 仅把渲染层从 XML + View 换成 miuix Compose 组件。
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LogRepo.attach(applicationContext)
        Prefs.ensureToken(applicationContext)

        // 沉浸式边到边：让液态玻璃流体光影铺满状态栏与导航栏后方
        WindowCompat.setDecorFitsSystemWindows(window, false)

        // 主题已把状态栏/导航条设为透明，再关掉导航条对比度强制，
        // 否则系统会在透明导航条后再糊一层 scrim，看起来不沉浸。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        val state = AppState(this)
        state.applyRefreshRate()
        state.loadSettings()

        setContent {
            AppRoot(activity = this, state = state)
        }
    }
}
