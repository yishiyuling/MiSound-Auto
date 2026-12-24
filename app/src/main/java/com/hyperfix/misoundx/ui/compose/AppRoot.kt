package com.hyperfix.misoundx.ui.compose

import androidx.activity.ComponentActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.hyperfix.misoundx.Config
import com.hyperfix.misoundx.R
import com.hyperfix.misoundx.core.LogRepo
import com.hyperfix.misoundx.ui.UiMetrics
import kotlinx.coroutines.delay

/** HyperOS 浅色：主色 #0077CC、页面底 #F7F7F7、卡片纯白 */
private val LightScheme = lightColorScheme(
    primary = Color(0xFF0077CC),
    onPrimary = Color.White,
    primaryContainer = Color(0x1F0077CC),
    onPrimaryContainer = Color(0xFF0062A8),
    background = Color(0xFFF7F7F7),
    onBackground = Color(0xFF1A1A1A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1A1A1A),
    surfaceVariant = Color(0xFFF0F0F0),
    onSurfaceVariant = Color(0xFF6B6B6B),
    outlineVariant = Color(0x14000000)
)

/** HyperOS 深色：主色 #0097FF、页面底 #0E0E10、卡片 #1B1B1E */
private val DarkScheme = darkColorScheme(
    primary = Color(0xFF0097FF),
    onPrimary = Color.White,
    primaryContainer = Color(0x330097FF),
    onPrimaryContainer = Color(0xFF7FC4FF),
    background = Color(0xFF0E0E10),
    onBackground = Color(0xFFEDEDED),
    surface = Color(0xFF1B1B1E),
    onSurface = Color(0xFFEDEDED),
    surfaceVariant = Color(0xFF26262A),
    onSurfaceVariant = Color(0xFF9A9AA0),
    outlineVariant = Color(0x1FFFFFFF)
)

/**
 * Compose 根组件：主题 + 脚手架 + 导航 + 轮询。
 *
 * < 600dp 用底部 NavigationBar，≥ 600dp 用左侧 NavigationRail，
 * 与原来 layout / layout-sw600dp 的双布局语义一致。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(activity: ComponentActivity, state: AppState) {
    val dark = isSystemInDarkTheme()

    MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme) {
        val wide = LocalConfiguration.current.screenWidthDp >= 600
        val titles = listOf(
            stringResource(R.string.nav_home),
            stringResource(R.string.nav_settings),
            stringResource(R.string.nav_about)
        )
        val icons = listOf(Icons.Default.Home, Icons.Default.Settings, Icons.Default.Info)

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "${stringResource(R.string.app_name)} · ${titles[state.tab]}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (state.topStatus.isNotEmpty()) {
                                Text(
                                    text = state.topStatus,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            },
            bottomBar = {
                if (!wide) {
                    NavigationBar {
                        titles.forEachIndexed { index, label ->
                            NavigationBarItem(
                                selected = state.tab == index,
                                onClick = { state.selectTab(index) },
                                icon = { Icon(icons[index], contentDescription = label) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }
        ) { padding ->
            Row(modifier = Modifier.fillMaxSize().padding(padding)) {
                if (wide) {
                    NavigationRail {
                        titles.forEachIndexed { index, label ->
                            NavigationRailItem(
                                selected = state.tab == index,
                                onClick = { state.selectTab(index) },
                                icon = { Icon(icons[index], contentDescription = label) },
                                label = { Text(label) }
                            )
                        }
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (state.tab) {
                        AppState.TAB_HOME -> HomeScreen(state)
                        AppState.TAB_SETTINGS -> SettingsScreen(state)
                        else -> AboutScreen(state)
                    }
                }
            }
        }

        // 2 秒轮询：仅在界面处于 RESUMED 时运行，退后台即暂停，避免无谓耗电与重建
        val lifecycleOwner = LocalLifecycleOwner.current
        var resumed by remember {
            mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        }
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> resumed = true
                    Lifecycle.Event.ON_PAUSE -> resumed = false
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
        LaunchedEffect(resumed) {
            if (!resumed) return@LaunchedEffect
            while (true) {
                runCatching { state.refresh() }
                delay(UiMetrics.TICK_MS)
            }
        }

        // Hook 上报到达时立即刷新档位高亮，不等轮询
        DisposableEffect(Unit) {
            val listener: () -> Unit = {
                activity.runOnUiThread {
                    runCatching { state.refreshEffect() }
                }
            }
            LogRepo.addListener(listener)
            onDispose { LogRepo.removeListener(listener) }
        }

        // 命令回执：实际档位到达即解锁按钮；超时兜底，避免按钮永久禁用
        LaunchedEffect(state.pending, state.effect, state.spatial) {
            val payload = state.pending ?: return@LaunchedEffect
            val reached = when (payload) {
                Config.CMD_SPATIAL_ON -> state.spatial == true
                Config.CMD_SPATIAL_OFF -> state.spatial == false
                else -> state.effect == payload
            }
            if (reached) {
                state.clearPending()
                return@LaunchedEffect
            }
            delay(UiMetrics.PENDING_TIMEOUT_MS)
            if (state.pending == payload) state.clearPending()
        }
    }
}
