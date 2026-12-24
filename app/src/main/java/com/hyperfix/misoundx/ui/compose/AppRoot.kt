package com.hyperfix.misoundx.ui.compose

import androidx.activity.ComponentActivity
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.hyperfix.misoundx.Config
import com.hyperfix.misoundx.R
import com.hyperfix.misoundx.core.LogRepo
import com.hyperfix.misoundx.ui.UiMetrics
import com.hyperfix.misoundx.ui.liquid.LiquidFloatingBottomTabs
import com.hyperfix.misoundx.ui.liquid.LiquidFloatingSideRail
import com.hyperfix.misoundx.ui.liquid.LiquidIcons
import com.hyperfix.misoundx.ui.liquid.LiquidMeshBackground
import com.hyperfix.misoundx.ui.liquid.LiquidPalette
import com.hyperfix.misoundx.ui.liquid.LiquidTopBar
import com.hyperfix.misoundx.ui.liquid.LocalLiquidBackdrop
import com.hyperfix.misoundx.ui.liquid.LocalLiquidPalette
import com.hyperfix.misoundx.ui.liquid.layerBackdrop
import com.hyperfix.misoundx.ui.liquid.rememberLayerBackdrop
import kotlinx.coroutines.delay

/** 液态玻璃浅色 Material 方案（兜底给系统文字/菜单组件使用） */
private val LightScheme = lightColorScheme(
    primary = Color(0xFF0088FF),
    onPrimary = Color.White,
    primaryContainer = Color(0x220088FF),
    onPrimaryContainer = Color(0xFF0062B8),
    background = Color(0xFFE7F2FC),
    onBackground = Color(0xFF0A1424),
    surface = Color(0xB8FFFFFF),
    onSurface = Color(0xFF0A1424),
    surfaceVariant = Color(0x66FFFFFF),
    onSurfaceVariant = Color(0xFF42546C),
    outlineVariant = Color(0x140A1424)
)

/** 液态玻璃深色 Material 方案 */
private val DarkScheme = darkColorScheme(
    primary = Color(0xFF0A91FF),
    onPrimary = Color.White,
    primaryContainer = Color(0x330A91FF),
    onPrimaryContainer = Color(0xFF7FC4FF),
    background = Color(0xFF040914),
    onBackground = Color(0xFFF3F7FF),
    surface = Color(0x70131C2D),
    onSurface = Color(0xFFF3F7FF),
    surfaceVariant = Color(0x24FFFFFF),
    onSurfaceVariant = Color(0xFFA9B8CE),
    outlineVariant = Color(0x1AFFFFFF)
)

/**
 * Compose 根组件：液态玻璃流体光影底 + 双层折射管线 + 悬浮导航 + 轮询。
 *
 * 折射分层设计：
 *  - meshBackdrop：只录制底层流体光影背景，供页面内玻璃卡片与按钮采样
 *  - contentBackdrop：录制「流体背景 + 滚动内容」，供悬浮顶栏与悬浮底栏采样，
 *    卡片滚动经过顶栏/底栏下方时呈现真实折射与色散效果。
 *
 * < 600dp 用悬浮 LiquidFloatingBottomTabs，≥ 600dp 用左侧 LiquidFloatingSideRail。
 */
@Composable
fun AppRoot(activity: ComponentActivity, state: AppState) {
    val dark = isSystemInDarkTheme()
    val palette = if (dark) LiquidPalette.Dark else LiquidPalette.Light

    // 动态同步系统状态栏/导航条图标深浅色，适配沉浸式全屏背景
    DisposableEffect(activity, dark) {
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
        onDispose {}
    }

    MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme) {
        val wide = LocalConfiguration.current.screenWidthDp >= 600
        val titles = listOf(
            stringResource(R.string.nav_home),
            stringResource(R.string.nav_settings),
            stringResource(R.string.nav_about)
        )
        val icons = listOf(LiquidIcons.Home, LiquidIcons.Settings, LiquidIcons.About)

        val meshBackdrop = rememberLayerBackdrop()
        val contentBackdrop = rememberLayerBackdrop()

        val statusDotColor = state.status?.let { colorResource(it.dotColorRes) } ?: palette.danger

        Box(modifier = Modifier.fillMaxSize()) {
            // 第一层：内容 + 背景共同录入 contentBackdrop，供悬浮栏采样折射
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(contentBackdrop)
            ) {
                // 底层流体光影，单独录入 meshBackdrop，供卡片/按钮采样折射
                LiquidMeshBackground(
                    modifier = Modifier
                        .fillMaxSize()
                        .layerBackdrop(meshBackdrop),
                    dark = dark
                )

                CompositionLocalProvider(
                    LocalLiquidBackdrop provides meshBackdrop,
                    LocalLiquidPalette provides palette
                ) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        if (wide) {
                            // 大屏占位宽度，避免内容被左侧悬浮导览条遮挡
                            Box(modifier = Modifier.padding(start = 104.dp))
                        }
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            Crossfade(
                                targetState = state.tab,
                                // 与标签栏指示胶囊同一套弹簧参数（DampedDragAnimation.valueSpec：1f / 1000f / 0.001f），
                                // 指示器滑动与页面淡入由相同物理曲线驱动，观感同步
                                animationSpec = spring(1f, 1000f, 0.001f),
                                label = "tabCrossfade"
                            ) { tabIndex ->
                                when (tabIndex) {
                                    AppState.TAB_HOME -> HomeScreen(state)
                                    AppState.TAB_SETTINGS -> SettingsScreen(state)
                                    else -> AboutScreen(state)
                                }
                            }
                        }
                    }
                }
            }

            // 第二层：悬浮液态玻璃顶栏 + 悬浮液态玻璃导航（采样 contentBackdrop 实现滚动穿透折射）
            CompositionLocalProvider(
                LocalLiquidBackdrop provides contentBackdrop,
                LocalLiquidPalette provides palette
            ) {
                LiquidTopBar(
                    title = titles[state.tab],
                    statusText = state.topStatus,
                    dotColor = statusDotColor,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                )

                if (wide) {
                    LiquidFloatingSideRail(
                        selectedTabIndex = { state.tab },
                        onTabSelected = { state.selectTab(it) },
                        labels = titles,
                        icons = icons,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    )
                } else {
                    LiquidFloatingBottomTabs(
                        selectedTabIndex = { state.tab },
                        onTabSelected = { state.selectTab(it) },
                        labels = titles,
                        icons = icons,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 14.dp)
                    )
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
