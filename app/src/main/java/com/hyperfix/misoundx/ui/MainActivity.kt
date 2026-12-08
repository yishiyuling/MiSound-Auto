package com.hyperfix.misoundx.ui

import android.app.Activity
import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.hyperfix.misoundx.Config
import com.hyperfix.misoundx.R
import com.hyperfix.misoundx.core.LogEntry
import com.hyperfix.misoundx.core.LogRepo
import com.hyperfix.misoundx.core.Prefs
import com.hyperfix.misoundx.ui.pages.AboutPage
import com.hyperfix.misoundx.ui.pages.HomePage
import com.hyperfix.misoundx.ui.pages.SettingsPage

/**
 * 主界面**装配层**：生命周期 + 导航 + 跨页服务。
 *
 * 【设计来源】借鉴 HyperExtreme 的 `ui/` 组织方式 ——
 * 页面各自成文件（`ui/pages/<Name>Page.kt`），状态收敛为不可变快照（[UiState.kt]），
 * 度量集中一处（[UiMetrics]），触感单一入口（[Haptics]）。
 * 本类不再持有 28 个 lateinit View 字段，只负责把它们装配起来。
 *
 * 【架构约束 —— 未改动】数据链路、状态管理、接口调用保持不变：
 *   - 配置读写一律走 [Prefs] / [com.hyperfix.misoundx.core.PrefKeys] / [Config]
 *   - 日志一律走 [LogRepo]
 *   - 命令下发仍写 `cmd_effect` 偏好槽，目标进程 2 秒轮询（见 [sendCommand]）
 *
 * 【布局分支】手机用 `layout/activity_main.xml`（底部悬浮导航）；
 *   sw600dp 起用 `layout-sw600dp/activity_main.xml`（左侧 Navigation rail，
 *   官方要求大屏以 rail 取代底部导航条）。两套布局 View ID 完全一致，
 *   本类不做布局分支 —— 导航玻璃形态按 View 实际高度自适应。
 */
class MainActivity : Activity(), UiHost, HomePage.Host, SettingsPage.Host, AboutPage.Host {

    private companion object {
        const val TAB_HOME = 0
        const val TAB_SETTINGS = 1
        const val TAB_ABOUT = 2
    }

    // ---------- 页面 ----------
    private lateinit var pageHome: View
    private lateinit var pageSettings: View
    private lateinit var pageAbout: View

    private lateinit var home: HomePage
    private lateinit var settings: SettingsPage
    private lateinit var about: AboutPage

    // ---------- 外壳 ----------
    private lateinit var tabHome: TextView
    private lateinit var tabSettings: TextView
    private lateinit var tabAbout: TextView
    private lateinit var tvTitle: TextView
    private lateinit var tvTopStatus: TextView
    private lateinit var navBar: GlassSurfaceLayout
    private lateinit var topBar: GlassSurfaceLayout
    private lateinit var glowOverlay: LightGlowOverlay

    /** 系统关闭动画（开发者选项里的动画缩放=0）时不做任何缩放动效 */
    private val animationsEnabled: Boolean by lazy {
        val scale = runCatching {
            Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
        scale != 0f
    }

    /** 低内存设备：关掉阴影与缩放，避免掉帧 */
    private val lowEnd: Boolean by lazy {
        runCatching {
            (getSystemService(ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice
        }.getOrDefault(false)
    }

    /** 柔光玻璃能力档位（官方 OS4 按 SoC 分级；本模块按渲染能力与设备档位近似判定） */
    private val glassLevel: GlassCapability.Level by lazy {
        GlassCapability.levelOf(lowEnd)
    }

    private val ui = Handler(Looper.getMainLooper())
    private var currentTab = TAB_HOME

    /** 2 秒心跳：刷新状态与档位高亮 */
    private val ticker = object : Runnable {
        override fun run() {
            runCatching { refreshStatus() }
            ui.postDelayed(this, UiMetrics.TICK_MS)
        }
    }

    private val logListener: () -> Unit = {
        ui.post {
            runCatching {
                // Hook 侧上报档位会触发 listener —— 立即同步高亮，不等 2 秒轮询
                applyEffectSelection()
                // 沉浸声上报到达后立刻刷新主页高亮
                home.renderSpatial(SpatialUiState(LogRepo.spatialOn()))
            }
        }
    }

    // ================= 生命周期 =================

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LogRepo.attach(applicationContext)
        Prefs.ensureToken(applicationContext)
        // 沉浸式系统栏：主题已把状态栏/导航条设为透明，再关掉导航条对比度强制，
        // 否则系统会在透明导航条后再糊一层 scrim，看起来不沉浸。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        setContentView(R.layout.activity_main)

        bindShell()
        applyNavItemMetrics()
        inflatePages()
        wireAll()

        about.render("v${Config.VERSION}", Config.TARGET_PACKAGES.first())

        bindNavGlass()
        applyRefreshRate()
        applyCardBackgrounds()
        bindGlow()
        showTab(TAB_HOME)
        refreshTarget()
        refreshStatus()
        applyEffectSelection()
    }

    override fun onStart() {
        super.onStart()
        LogRepo.addListener(logListener)
        ui.post(ticker)
    }

    override fun onStop() {
        super.onStop()
        ui.removeCallbacks(ticker)
        LogRepo.removeListener(logListener)
    }

    // ================= 装配 =================

    private fun bindShell() {
        tabHome = findViewById(R.id.tabHome)
        tabSettings = findViewById(R.id.tabSettings)
        tabAbout = findViewById(R.id.tabAbout)
        tvTitle = findViewById(R.id.tvTitle)
        tvTopStatus = findViewById(R.id.tvTopStatus)
        navBar = findViewById(R.id.navBar)
        topBar = findViewById(R.id.topBar)
        glowOverlay = findViewById(R.id.glowOverlay)
    }

    /**
     * 统一三个导航项的图标尺寸与文字度量。
     *
     * 图标是 drawableTop，vector 自身 24dp；大屏 rail 与手机底部导航共用同一个
     * [Text.HyperFix.NavItem] 样式，但 item 高度不同（52 / 64dp）。这里把图标 bounds
     * 强制设为 nav_icon_size，并把文字大小设为 nav_text_size，保证两套布局下
     * 图标与文字的相对比例、居中方式完全一致，避免出现"大小不一/偏离中心"。
     */
    private fun applyNavItemMetrics() {
        val iconPx = resources.getDimensionPixelSize(R.dimen.nav_icon_size)
        for (tab in listOf(tabHome, tabSettings, tabAbout)) {
            val top = tab.compoundDrawables[1] ?: continue
            top.setBounds(0, 0, iconPx, iconPx)
            tab.setCompoundDrawables(null, top, null, null)
        }
        // 文字大小由 Text.HyperFix.NavItem 的 @dimen/nav_text_size 统一管理，
        // 不在代码里重复换算，避免 px↔sp 精度误差。
    }

    private fun inflatePages() {
        val container = findViewById<FrameLayout>(R.id.pageContainer)
        val inflater = LayoutInflater.from(this)
        pageHome = inflater.inflate(R.layout.page_home, container, false)
        pageSettings = inflater.inflate(R.layout.page_settings, container, false)
        pageAbout = inflater.inflate(R.layout.page_about, container, false)
        container.addView(pageHome)
        container.addView(pageSettings)
        container.addView(pageAbout)

        home = HomePage(this, pageHome, this)
        settings = SettingsPage(this, pageSettings, this)
        about = AboutPage(pageAbout, this)
    }

    private fun wireAll() {
        // 导航
        tabHome.setOnClickListener { clickHaptic(); showTab(TAB_HOME) }
        tabSettings.setOnClickListener { clickHaptic(); showTab(TAB_SETTINGS) }
        tabAbout.setOnClickListener { clickHaptic(); showTab(TAB_ABOUT) }

        // 各页自持 View 引用，这里只把跨页动作接上
        home.wireCommands(this)
        settings.wire(this)
        about.wire()

        // 按压反馈：导航 + 各页可点击控件
        (listOf(tabHome, tabSettings, tabAbout) + home.clickableViews + about.clickableViews)
            .forEach { bindPress(it) }
    }

    // ================= 交互反馈 =================

    /**
     * 按压反馈：缩放下沉 + 交互光效（官方 OS4「感知交互行为，用灵动的光效响应操作」）。
     *
     * 二者必须共用同一个 OnTouchListener —— 都调用 setOnTouchListener 会互相覆盖。
     * 返回 false 让点击事件照常派发；系统关闭动画或低端设备时整体跳过。
     */
    private fun bindPress(view: View) {
        if (!animationsEnabled || lowEnd) return
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate()
                    .scaleX(UiMetrics.PRESS_SCALE).scaleY(UiMetrics.PRESS_SCALE)
                    .setDuration(UiMetrics.PRESS_DOWN_MS)
                    .setInterpolator(UiMetrics.PressInterpolator)
                    .start()

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate()
                    .scaleX(1f).scaleY(1f)
                    .setDuration(UiMetrics.PRESS_UP_MS)
                    .setInterpolator(UiMetrics.PressInterpolator)
                    .start()
            }
            glowOverlay.onTouch(v, event)
            false
        }
    }

    /**
     * 交互光效初始化。
     *
     * 光效转发已并入 [bindPress]（共用 OnTouchListener），这里只负责：
     * 开关判定、光斑配色、以及给没有按压缩放的控件（开关）补上光效。
     */
    private fun bindGlow() {
        // 官方把交互光效绑定在旗舰 SoC 上；非 FULL 档位直接关闭，保住帧率
        glowOverlay.glowEnabled = animationsEnabled && glassLevel == GlassCapability.Level.FULL
        if (!glowOverlay.glowEnabled) return

        glowOverlay.tapColor = getColor(R.color.glow_tap)
        glowOverlay.dragColor = getColor(R.color.glow_drag)

        // 开关类控件没有按压缩放，单独挂光效
        settings.switches.forEach { glowOverlay.bind(it) }

        // 光斑颜色跟随环境色：玻璃采样完成后把感知结果交给光效层
        navBar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            glowOverlay.tapColor = blendWithAmbient(getColor(R.color.glow_tap))
            glowOverlay.dragColor = blendWithAmbient(getColor(R.color.glow_drag))
        }
    }

    /** 把玻璃感知到的环境色按比例混入光斑色，让光效与内容冷暖一致 */
    private fun blendWithAmbient(base: Int): Int {
        val ambient = navBar.ambientColor
        if (ambient == android.graphics.Color.TRANSPARENT) return base
        val a = android.graphics.Color.alpha(base)
        val k = UiMetrics.GLOW_AMBIENT_MIX
        fun mix(from: Int, to: Int) = (from + (to - from) * k).toInt().coerceIn(0, 255)
        return android.graphics.Color.argb(
            a,
            mix(android.graphics.Color.red(base), android.graphics.Color.red(ambient)),
            mix(android.graphics.Color.green(base), android.graphics.Color.green(ambient)),
            mix(android.graphics.Color.blue(base), android.graphics.Color.blue(ambient))
        )
    }

    // ================= 视觉 =================

    /**
     * 把卡片换成连续圆角（squircle）背景。
     *
     * 布局里只打 `android:tag="card"`，真正的 Path 在这里生成 —— 这样不用改布局结构，
     * 也不会因为自定义 View 的构造签名问题增加风险。
     * 导航条不用 tag 标记：它由 [bindNavGlass] 按实际方向单独处理（横条胶囊 / 竖条 rail）。
     */
    private fun applyCardBackgrounds() {
        val cardRadius = resources.getDimension(R.dimen.card_radius)
        val cardColor = getColor(R.color.glass_card)
        val strokeColor = getColor(R.color.glass_stroke)
        val strokeWidth = resources.displayMetrics.density * 1f

        for (root in listOf(pageHome, pageSettings, pageAbout)) {
            walk(root) { view ->
                if (view.tag == "card") {
                    view.background = SquircleDrawable(cardColor, cardRadius, strokeWidth, strokeColor)
                }
            }
        }
    }

    private fun walk(view: View, action: (View) -> Unit) {
        action(view)
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) walk(view.getChildAt(i), action)
        }
    }

    /** 120Hz：只影响本窗口；系统仍可按功耗策略覆盖 */
    private fun applyRefreshRate() {
        runCatching {
            if (!Prefs.sp(this).getBoolean("high_refresh", true)) return
            val attrs = window.attributes
            attrs.preferredRefreshRate = UiMetrics.PREFERRED_REFRESH_HZ
            window.attributes = attrs
        }
    }

    /**
     * 玻璃层绑定"身后内容"作为采样源，并在滚动/切页后重拍。
     *
     * 导航条按实际方向自适应：
     *   - 横向（手机底部导航）→ 圆角胶囊
     *   - 纵向（大屏 Navigation rail）→ 直角贴边
     */
    private fun bindNavGlass() {
        val density = resources.displayMetrics.density
        val source = findViewById<View>(R.id.pageContainer)

        // 能力档位：BASIC 只留模糊，不做内容分析（省掉每次 capture 的采样计算）
        val ambient = glassLevel != GlassCapability.Level.BASIC
        for (bar in listOf(navBar, topBar)) {
            bar.ambientEnabled = ambient
            bar.adaptiveEnabled = ambient
        }

        // 导航：横向为悬浮胶囊，纵向为贴边 rail —— 按实际高度判断，不硬编码布局分支
        val isVerticalRail = navBar.layoutParams.height == ViewGroup.LayoutParams.MATCH_PARENT
        navBar.cornerRadius = if (isVerticalRail) 0f else resources.getDimension(R.dimen.nav_radius)
        navBar.setGlassColors(
            getColor(R.color.glass_nav_tint),
            getColor(R.color.glass_nav_stroke),
            density * 1f
        )
        navBar.bindSource(source)

        // 顶栏：直角玻璃，上实下虚，向下淡出到底色
        topBar.cornerRadius = 0f
        topBar.maskMode = GlassSurfaceLayout.Mask.TOP_SOLID
        topBar.fadeColor = getColor(R.color.hx_bg)
        topBar.setGlassColors(getColor(R.color.glass_nav_tint), 0, 0f)
        topBar.bindSource(source)

        for (root in listOf(pageHome, pageSettings, pageAbout)) {
            walk(root) { view ->
                if (view is ScrollView) {
                    view.setOnScrollChangeListener { _, _, _, _, _ -> navBar.scheduleCapture() }
                }
            }
        }
    }

    /**
     * 切页：可见性 + 导航高亮胶囊 + 标题联动。
     *
     * 当前栏目用「强调色淡底胶囊 + 强调色文字 + 加粗」三重标识，
     * 顶部标题同时变成 "MiSoundX · 日志"，避免只靠颜色区分。
     */
    private fun showTab(tab: Int) {
        currentTab = tab
        pageHome.visibility = if (tab == TAB_HOME) View.VISIBLE else View.GONE
        pageSettings.visibility = if (tab == TAB_SETTINGS) View.VISIBLE else View.GONE
        pageAbout.visibility = if (tab == TAB_ABOUT) View.VISIBLE else View.GONE
        // 设备列表由 Hook 侧实时上报，切回设置页时刷新以反映新设备与当前锁定值
        if (tab == TAB_SETTINGS && ::settings.isInitialized) settings.renderDeviceLocks()

        val items = listOf(
            tabHome to R.string.nav_home,
            tabSettings to R.string.nav_settings,
            tabAbout to R.string.nav_about
        )
        // 选中态：淡底胶囊 + 主色系文字 + Medium 字重（不是 Bold）——
        // 与 HyperOS 的 MiSans Medium 层级一致；图标同样取该色。
        val activeColor = getColor(R.color.hx_accent_text)
        val inactiveColor = getColor(R.color.hx_text_actions)
        val mediumTypeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        val regularTypeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)

        items.forEachIndexed { index, (view, _) ->
            val selected = index == tab
            view.setTextColor(if (selected) activeColor else inactiveColor)
            view.typeface = if (selected) mediumTypeface else regularTypeface
            view.setBackgroundResource(if (selected) R.drawable.bg_nav_active else 0)
        }

        val section = when (tab) {
            TAB_SETTINGS -> getString(R.string.nav_settings)
            TAB_ABOUT -> getString(R.string.nav_about)
            else -> getString(R.string.nav_home)
        }
        tvTitle.text = "${getString(R.string.app_name)} · $section"

        // 图标为实心 + evenOdd 镂空风格，主体色固定（nav_icon_solid），
        // 不再用 compoundDrawableTintList 统一染色 —— 否则镂空会被一并染色、
        // 破坏「实心圆里的白色 i」等造型。选中态靠胶囊背景 + 文字颜色区分。
        navBar.scheduleCapture()
    }

    // ================= 状态（业务逻辑不变） =================

    /**
     * 计算状态快照并渲染。
     *
     * 状态计算（[buildStatusState]）与视图渲染（`home.renderStatus`）分开：
     * 前者只依赖数据源，后者只依赖 View —— 改动渲染方式不会碰到业务判断。
     */
    private fun refreshStatus() {
        val state = buildStatusState()
        home.renderStatus(state)
        tvTopStatus.text = state.topStatusText

        // 档位高亮跟随真实档位（Hook 侧上报）
        applyEffectSelection()
        // 沉浸声高亮跟随真实开关（Hook 侧上报），与实际设置状态一致
        home.renderSpatial(SpatialUiState(LogRepo.spatialOn()))
    }

    /** 从数据源算出状态快照 —— 不触碰任何 View */
    private fun buildStatusState(): StatusUiState {
        val age = LogRepo.heartbeatAge()
        val enabled = Prefs.isEnabled(this)

        val statusText = when {
            age < 0 -> getString(R.string.status_never)
            age <= UiMetrics.FRESH_MS -> getString(R.string.status_alive, humanAge(age))
            else -> getString(R.string.status_standby, humanAge(age))
        }
        val topStatusText = when {
            age < 0 -> getString(R.string.status_never)
            age <= UiMetrics.FRESH_MS -> "运行中"
            else -> "待命"
        }
        val dotColorRes = when {
            !enabled -> R.color.hx_dot_warn
            age < 0 -> R.color.hx_dot_err
            age <= UiMetrics.FRESH_MS -> R.color.hx_dot_ok
            else -> R.color.hx_dot_warn
        }

        val payload = LogRepo.heartbeatPayload()
        val proc = LogRepo.heartbeatProcess()
        val beatText = when {
            age < 0 || payload.isEmpty() -> getString(R.string.beat_none)
            proc.isEmpty() -> payload
            else -> "$payload · $proc"
        }
        val rulesText = when {
            payload.startsWith("loaded:") -> payload.removePrefix("loaded:").ifBlank { "-" }
            payload.isEmpty() -> getString(R.string.beat_none)
            else -> "等待首次自检"
        }

        val lastCal = LogRepo.snapshot().lastOrNull { it.tag == "Cal" }
        val lastWriteText = lastCal?.msg ?: getString(R.string.last_write_none)

        return StatusUiState(
            statusText = statusText,
            topStatusText = topStatusText,
            dotColorRes = dotColorRes,
            beatText = beatText,
            rulesText = rulesText,
            lastWriteText = lastWriteText,
            enabled = enabled
        )
    }

    private fun humanAge(ms: Long): String = when {
        ms < 5_000L -> getString(R.string.age_just_now)
        ms < 60_000L -> getString(R.string.age_seconds, (ms / 1_000L).toInt())
        ms < 3_600_000L -> getString(R.string.age_minutes, (ms / 60_000L).toInt())
        else -> getString(R.string.age_hours, (ms / 3_600_000L).toInt())
    }

    private fun refreshTarget() {
        val pkg = Config.TARGET_PACKAGES.first()
        val info = runCatching { packageManager.getPackageInfo(pkg, 0) }.getOrNull()
        home.renderTarget(
            if (info == null) getString(R.string.target_missing, pkg)
            else getString(R.string.target_ok, pkg, info.versionName ?: "-")
        )
    }

    /**
     * 档位高亮同步。
     *
     * 档位的真实状态存在目标应用自己的 SharedPreferences 里（不同 uid，模块进程读不到），
     * 由 Hook 侧在档位变化时通过 provider 主动上报。
     * 这里只负责把上报结果画到按钮上 —— **显示永远跟随真实档位**。
     */
    private fun applyEffectSelection() {
        home.applyEffectSelection(EffectSelectionState(LogRepo.currentEffect()))
    }

    // ================= 跨页服务（UiHost / 各页 Host 实现） =================

    /** 模块 UI 与目标进程不同进程：命令走偏好单向通信，目标侧 2 秒轮询 */
    override fun sendCommand(payload: String, label: String) {
        Prefs.setString(this, "cmd_effect", "$payload@${System.currentTimeMillis()}")
        note("$label（已下发）")
        toast(getString(R.string.toast_cmd))
    }

    /**
     * 加载态：按钮短暂禁用并显示「已下发」，避免连点造成命令风暴。
     * 不用转圈——命令是即时的，转圈反而让人以为要等。
     */
    override fun flashLoading(view: TextView) {
        if (!view.isEnabled) return
        val original = view.text
        view.isEnabled = false
        view.alpha = 0.6f
        view.text = "已下发"
        view.postDelayed({
            view.isEnabled = true
            view.alpha = 1f
            view.text = original
        }, UiMetrics.FLASH_LOADING_MS)
    }

    override fun onRefreshRateChanged() = applyRefreshRate()

    override fun note(line: String) {
        LogRepo.append(LogEntry(System.currentTimeMillis(), "I", "UI", line, "module"))
    }

    /**
     * 抓取运行日志：把仓库中的记录渲染为文本复制到剪贴板。
     *
     * 模块没有外部存储权限、也不应弹文件选择器，剪贴板是最稳妥的导出方式 ——
     * 用户粘贴到任意聊天/笔记即可反馈。空仓库时给出明确提示，不复制空串。
     */
    override fun captureLog() {
        val entries = LogRepo.snapshot()
        if (entries.isEmpty()) {
            toast(getString(R.string.toast_log_empty))
            return
        }
        val text = entries.joinToString("\n") { it.render() }
        runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("misoundx-log", text))
            toast(getString(R.string.toast_log_captured, entries.size))
        }.onFailure { toast("复制失败：${it.javaClass.simpleName}") }
    }

    /**
     * 打开项目 GitHub 仓库。系统没有可用浏览器时回退为复制地址，
     * 避免用户点了没反应。
     */
    override fun openGitHub() {
        val url = Config.REPO_URL
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            runCatching {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("misoundx-repo", url))
                toast("已复制仓库地址：$url")
            }.onFailure { toast("无法打开：${it.javaClass.simpleName}") }
        }
    }

    override fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    /** 一次点击一次 ContextClick 触感（无需 VIBRATE 权限）；统一走 [Haptics] */
    override fun clickHaptic(view: View?) {
        if (view != null) Haptics.click(view) else Haptics.click(this)
    }
}
