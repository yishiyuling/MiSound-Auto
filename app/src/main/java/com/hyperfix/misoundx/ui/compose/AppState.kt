package com.hyperfix.misoundx.ui.compose

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.hyperfix.misoundx.Config
import com.hyperfix.misoundx.R
import com.hyperfix.misoundx.core.LogEntry
import com.hyperfix.misoundx.core.LogRepo
import com.hyperfix.misoundx.core.PrefKeys
import com.hyperfix.misoundx.core.Prefs
import com.hyperfix.misoundx.ui.StatusUiState
import com.hyperfix.misoundx.ui.UiMetrics

/** 设置页「设备档位锁定」一行 */
data class DeviceRow(
    val id: String,
    val label: String,
    val current: Boolean,
    val locked: String
)

/**
 * Compose 层的状态持有者。
 *
 * 业务链路与 View 版完全一致：
 *  - 配置走 [Prefs] / [PrefKeys] / [Config]
 *  - 日志与档位走 [LogRepo]
 *  - 命令仍写 `cmd_effect` 偏好槽，由目标进程 2 秒轮询执行
 *
 * 只把「渲染」换成了 Compose 的可观察状态，不碰任何 hook / IPC 逻辑。
 */
class AppState(private val activity: ComponentActivity) {

    companion object {
        const val TAB_HOME = 0
        const val TAB_SETTINGS = 1
        const val TAB_ABOUT = 2
    }

    var tab by mutableStateOf(TAB_HOME)
        private set

    var status by mutableStateOf<StatusUiState?>(null)
        private set

    /** 顶栏胶囊文字：运行中 / 待命 / 未检测到注入 */
    var topStatus by mutableStateOf("")
        private set

    var target by mutableStateOf("")
        private set

    /** 当前实际档位（Hook 上报），空串表示未知 */
    var effect by mutableStateOf("")
        private set

    /** 沉浸声实际状态，null = 尚未上报 */
    var spatial by mutableStateOf<Boolean?>(null)
        private set

    var devices by mutableStateOf<List<DeviceRow>>(emptyList())
        private set

    /** 刚下发命令的按钮 key，用于短暂显示「已下发」 */
    var pending by mutableStateOf<String?>(null)
        private set

    // ---------- 设置开关（可观察）----------

    var switchEnabled by mutableStateOf(true)
        private set

    var switchAuto by mutableStateOf(true)
        private set

    var switchSpatial by mutableStateOf(true)
        private set

    var switchSpatialRestore by mutableStateOf(true)
        private set

    var switchDiagnostic by mutableStateOf(true)
        private set

    var switchHz by mutableStateOf(true)
        private set

    /** Hook 侧实际读到的详细日志开关；null = 未连接/未上报 */
    var hookDiag by mutableStateOf<Boolean?>(null)
        private set

    /** Hook 侧切换入口（pref/listener）是否就绪；null = 尚未上报 */
    var hookReady by mutableStateOf<Boolean?>(null)
        private set

    /** 距上次心跳的毫秒数；-1 表示从未收到 */
    var heartbeatAgeMs by mutableStateOf(-1L)
        private set

    /** 入口失效时是否允许自动拉起目标设置页（默认开） */
    var switchAutoWake by mutableStateOf(true)
        private set

    // ---------- 导航 ----------

    fun selectTab(index: Int) {
        tab = index
        if (index == TAB_SETTINGS) devices = buildDevices()
    }

    // ---------- 刷新 ----------

    /** 2 秒轮询：状态 + 目标应用 + 档位 + 沉浸声 */
    fun refresh() {
        // 先读设置（switchEnabled 供 buildStatus 使用），再刷新状态，避免重复计算
        loadSettings()
        target = buildTarget()
        refreshEffect()
        if (tab == TAB_SETTINGS) devices = buildDevices()
    }

    /** 从偏好读出开关的当前值（同一份 SharedPreferences 一次取齐） */
    fun loadSettings() {
        val sp = Prefs.sp(activity)
        switchEnabled = sp.getBoolean(PrefKeys.ENABLED, true)
        switchAuto = sp.getBoolean(PrefKeys.RULE_AUTO, true)
        switchSpatial = sp.getBoolean(Config.PREF_SPATIAL_WITH_DOLBY, true)
        switchSpatialRestore = sp.getBoolean(Config.PREF_SPATIAL_RESTORE, true)
        switchDiagnostic = sp.getBoolean(PrefKeys.DIAGNOSTIC, false)
        switchHz = sp.getBoolean(PrefKeys.HIGH_REFRESH, true)
        switchAutoWake = sp.getBoolean(PrefKeys.AUTO_WAKE_ENTRY, true)
        hookDiag = LogRepo.hookDiag()
    }

    /** 开关写入 + 日志的统一实现（各 updateSwitchX 只保留状态赋值与个别副作用） */
    private fun persistSwitch(key: String, value: Boolean, title: String) {
        Prefs.setBoolean(activity, key, value)
        note("$title → ${onOff(value)}")
    }

    fun updateSwitchEnabled(value: Boolean) {
        switchEnabled = value
        persistSwitch(PrefKeys.ENABLED, value, activity.getString(R.string.switch_master))
    }

    fun updateSwitchAuto(value: Boolean) {
        switchAuto = value
        persistSwitch(PrefKeys.RULE_AUTO, value, activity.getString(R.string.switch_auto))
    }

    fun updateSwitchSpatial(value: Boolean) {
        switchSpatial = value
        persistSwitch(
            Config.PREF_SPATIAL_WITH_DOLBY, value, activity.getString(R.string.switch_spatial)
        )
    }

    fun updateSwitchSpatialRestore(value: Boolean) {
        switchSpatialRestore = value
        persistSwitch(
            Config.PREF_SPATIAL_RESTORE, value, activity.getString(R.string.switch_spatial_restore)
        )
    }

    fun updateSwitchDiagnostic(value: Boolean) {
        switchDiagnostic = value
        persistSwitch(PrefKeys.DIAGNOSTIC, value, activity.getString(R.string.switch_diagnostic))
    }

    fun updateSwitchHz(value: Boolean) {
        switchHz = value
        persistSwitch(PrefKeys.HIGH_REFRESH, value, activity.getString(R.string.switch_hz))
        if (value) applyRefreshRate()
    }

    fun updateSwitchAutoWake(value: Boolean) {
        switchAutoWake = value
        persistSwitch(PrefKeys.AUTO_WAKE_ENTRY, value, activity.getString(R.string.switch_auto_wake))
    }

    private fun onOff(value: Boolean): String =
        activity.getString(if (value) R.string.state_on else R.string.state_off)

    /** Hook 上报触发的快速刷新：只更新档位、沉浸声与入口状态 */
    fun refreshEffect() {
        effect = LogRepo.currentEffect()
        spatial = LogRepo.spatialOn()
        hookReady = LogRepo.hookReady()
        heartbeatAgeMs = LogRepo.heartbeatAge()
        status = buildStatus()
    }

    private fun buildStatus(): StatusUiState {
        val age = heartbeatAgeMs
        val enabled = switchEnabled

        val statusText = when {
            age < 0 -> activity.getString(R.string.status_never)
            age <= UiMetrics.FRESH_MS -> activity.getString(R.string.status_alive, humanAge(age))
            else -> activity.getString(R.string.status_standby, humanAge(age))
        }
        topStatus = when {
            age < 0 -> activity.getString(R.string.status_never)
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
            age < 0 || payload.isEmpty() -> activity.getString(R.string.beat_none)
            proc.isEmpty() -> payload
            else -> "$payload · $proc"
        }
        val rulesText = when {
            payload.startsWith("loaded:") -> payload.removePrefix("loaded:").ifBlank { "-" }
            payload.isEmpty() -> activity.getString(R.string.beat_none)
            else -> "等待首次自检"
        }

        val lastCal = LogRepo.snapshot().lastOrNull { it.tag == "Cal" }
        val lastWriteText = lastCal?.msg ?: activity.getString(R.string.last_write_none)

        return StatusUiState(
            statusText = statusText,
            dotColorRes = dotColorRes,
            beatText = beatText,
            rulesText = rulesText,
            lastWriteText = lastWriteText
        )
    }

    private fun humanAge(ms: Long): String = when {
        ms < 5_000L -> activity.getString(R.string.age_just_now)
        ms < 60_000L -> activity.getString(R.string.age_seconds, (ms / 1_000L).toInt())
        ms < 3_600_000L -> activity.getString(R.string.age_minutes, (ms / 60_000L).toInt())
        else -> activity.getString(R.string.age_hours, (ms / 3_600_000L).toInt())
    }

    private fun buildTarget(): String {
        val pkg = Config.TARGET_PACKAGES.first()
        val info = runCatching { activity.packageManager.getPackageInfo(pkg, 0) }.getOrNull()
        return if (info == null) {
            activity.getString(R.string.target_missing, pkg)
        } else {
            activity.getString(R.string.target_ok, pkg, info.versionName ?: "-")
        }
    }

    private fun buildDevices(): List<DeviceRow> {
        val sp = Prefs.sp(activity)
        val current = sp.getString(PrefKeys.CURRENT_DEVICE, "").orEmpty()
        val rows = mutableListOf<DeviceRow>()
        rows.add(
            DeviceRow(
                id = Config.DEVICE_SPEAKER,
                label = activity.getString(R.string.device_lock_speaker),
                current = current == Config.DEVICE_SPEAKER,
                locked = lockOf(sp, Config.DEVICE_SPEAKER)
            )
        )
        sp.getString(PrefKeys.KNOWN_DEVICES, "").orEmpty()
            .split(',')
            .filter { it.isNotBlank() && it.contains('|') }   // 跳过历史脏数据/残缺条目
            .forEach { entry ->
                val id = entry.substringBefore('|')
                val label = entry.substringAfter('|', id)
                if (id != Config.DEVICE_SPEAKER) {
                    rows.add(DeviceRow(id, label, id == current, lockOf(sp, id)))
                }
            }
        return rows
    }

    private fun lockOf(sp: SharedPreferences, id: String): String =
        sp.getString(PrefKeys.DEVICE_LOCK_PREFIX + id, "").orEmpty()

    // ---------- 操作 ----------

    /** 命令走偏好单向通信，目标侧 2 秒轮询。与 View 版行为一致。 */
    fun sendCommand(payload: String, label: String) {
        Prefs.setString(activity, PrefKeys.CMD_SLOT, "$payload@${System.currentTimeMillis()}")
        note("$label（已下发）")
        toast(activity.getString(R.string.toast_cmd))
        // 不做乐观高亮：档位/沉浸声高亮只跟随 Hook 上报的真实值，
        // 避免"界面先显示已切换、实际未生效"；回执期按钮显示「已下发」并禁用。
        pending = payload
    }

    fun clearPending() {
        pending = null
    }

    fun setLock(deviceId: String, value: String) {
        if (value !in Config.EFFECT_VALUES) return
        Prefs.setString(activity, PrefKeys.DEVICE_LOCK_PREFIX + deviceId, value)
        devices = buildDevices()
        note("$deviceId 锁定 → ${effectLabel(value)}")
    }

    /** 解除设备锁定：删除 `device_lock_<id>`，该设备恢复走自动规则（蓝牙/上次档位） */
    fun clearLock(deviceId: String) {
        Prefs.remove(activity, PrefKeys.DEVICE_LOCK_PREFIX + deviceId)
        devices = buildDevices()
        note("$deviceId 解锁 → 跟随自动规则")
    }

    fun effectLabel(value: String): String = when (value) {
        Config.EFFECT_MISOUND -> activity.getString(R.string.btn_misound)
        Config.EFFECT_DOLBY -> activity.getString(R.string.btn_dolby)
        Config.EFFECT_NONE -> activity.getString(R.string.btn_none)
        else -> value
    }

    /** 抓取运行日志到剪贴板 */
    fun captureLog() {
        val entries: List<LogEntry> = LogRepo.snapshot()
        if (entries.isEmpty()) {
            toast(activity.getString(R.string.toast_log_empty))
            return
        }
        copyText(
            "misoundx-log",
            entries.joinToString("\n") { it.render() },
            activity.getString(R.string.toast_log_captured, entries.size)
        )
    }

    /**
     * 复制诊断快照：版本 / 目标 / 档位 / 开关 / 设备列表 / 运行日志。
     *
     * 与 [captureLog] 的区别：不只是日志，还带当前状态，反馈偶发问题时不用再口头描述界面。
     */
    fun captureDiagnostics() {
        val sb = StringBuilder()
        sb.appendLine("MiSound Auto 诊断快照")
        sb.appendLine("version: v${Config.VERSION}")
        sb.appendLine("target: ${target.ifEmpty { "-" }}")
        sb.appendLine("effect: ${effect.ifEmpty { "-" }}  spatial=${spatial ?: "-"}")
        sb.appendLine("entryReady: ${hookReady ?: "-"}  autoWake=$switchAutoWake")
        sb.appendLine(
            "switches: enabled=$switchEnabled auto=$switchAuto " +
                "spatialLink=$switchSpatial restore=$switchSpatialRestore"
        )
        sb.appendLine("devices:")
        if (devices.isEmpty()) {
            sb.appendLine("  (none)")
        } else {
            devices.forEach { d ->
                sb.appendLine(
                    "  ${d.label} | id=${d.id} | lock=${d.locked.ifEmpty { "-" }}" +
                        (if (d.current) " | current" else "")
                )
            }
        }
        val entries = LogRepo.snapshot()
        sb.appendLine("logs: ${entries.size}")
        sb.appendLine("---")
        entries.forEach { sb.appendLine(it.render()) }

        copyText("misoundx-diag", sb.toString(), activity.getString(R.string.toast_diag_captured))
    }

    /** 写剪贴板并 toast；失败时提示异常类型 */
    private fun copyText(label: String, text: String, toastMessage: String) {
        runCatching {
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText(label, text))
            toast(toastMessage)
        }.onFailure { toast("复制失败：${it.javaClass.simpleName}") }
    }

    /** 打开目标应用的「音质音效」设置页：由前台用户点击触发，捕获入口后自动补执行队列 */
    fun openTargetSettings() {
        val intent = Intent()
            .setClassName(Config.TARGET_PACKAGES.first(), Config.TARGET_MAIN_ACTIVITY)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { activity.startActivity(intent) }
            .onFailure {
                toast(activity.getString(R.string.toast_open_failed, it.javaClass.simpleName))
            }
    }

    fun openGitHub() {
        val url = Config.REPO_URL
        runCatching {
            activity.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure {
            runCatching {
                val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("misoundx-repo", url))
                toast("已复制仓库地址：$url")
            }.onFailure { toast("无法打开：${it.javaClass.simpleName}") }
        }
    }

    fun note(line: String) {
        LogRepo.append(LogEntry(System.currentTimeMillis(), "I", "UI", line, "module"))
    }

    fun toast(message: String) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
    }

    /** 120Hz：只影响本窗口，系统仍可按功耗策略覆盖 */
    fun applyRefreshRate() {
        runCatching {
            if (!Prefs.sp(activity).getBoolean(PrefKeys.HIGH_REFRESH, true)) return
            val attrs = activity.window.attributes
            attrs.preferredRefreshRate = UiMetrics.PREFERRED_REFRESH_HZ
            activity.window.attributes = attrs
        }
    }
}
