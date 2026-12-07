package com.hyperfix.misoundx.hook

import android.content.Context
import com.hyperfix.misoundx.core.HookEnv
import com.hyperfix.misoundx.core.HookLog
import com.hyperfix.misoundx.core.Ipc
import com.hyperfix.misoundx.core.PrefKeys
import com.hyperfix.misoundx.core.RemotePrefs

/**
 * 运行时配置快照（带 TTL 缓存）。
 *
 * 【v0.16.2 —— 找到并修掉了"开关屡次修不好"的真根因】
 *
 * 之前的修复都停在"读的地方"，没动**底层读取方式**：
 *
 *   `RemotePrefs` 走的是 XSharedPreferences，它是**构造时加载一次的快照**，
 *   之后不会自动感知文件变化。旧实现直接 `getBoolean` 拿到的是首次装载时的旧值。
 *
 *   而 HookEnv.context 为 null（目标应用 Context 尚未就绪、provider 不可达）
 *   或 provider 返回不可用时，这是**唯一回退路径** ——
 *   用户关掉详细日志后 Hook 侧永远读到 true，D 级日志照刷。
 *
 * 修复：
 *   1. `RemotePrefs.bool/string/contains` 每次读取前强制 `reload()`；
 *   2. 本类回退 XSharedPreferences 前先判断键是否真的存在
 *      （用 `contains`），避免"读不到 → 用默认 true"把用户的 false 吞掉；
 *   3. 读失败时**不推进 `at`**，下次调用立即重试；
 *   4. TTL 降为 0（每次判断都读实时值），拨动后**下一次日志事件立即生效**，
 *      不再有"半秒缓存导致关掉后还刷 D 级日志"的窗口；
 *   5. 开关实际状态变化时输出一条**不受开关约束**的日志（`HookLog.always`），
 *      用户能立刻看到"详细日志 → 开/关（Hook 侧已生效）"，
 *      不必再靠"日志有没有变多"猜。
 *
 * 【v0.17.1 —— 补上"读不到配置"的 fail-closed 分支】
 * 真机截图里开关已关、UI 还显示"Hook 侧：未连接"，但 D/ 级日志照刷。根因不在读取方式，
 * 而在**读失败后的状态**：`diagCache` 初值是 true，且 [refresh] 读不到快照时直接 return，
 * 于是缓存一直停在 true —— 每次 [detailAllowed] 都放行 D 级日志。
 * 现在：初值改为 false；读不到配置时明确落到 false（只影响详细日志，总开关仍保守按 true），
 * 并用一条 I 级日志告知"配置不可读，已按关闭处理"。
 */
object LiveConfig {

    private const val TTL_MS = 0L

    @Volatile
    private var at = 0L

    @Volatile
    private var enabledCache = true

    /** 详细日志默认**关闭**：读不到配置时也必须停在 false，宁可少输出也不误刷 D 级日志 */
    @Volatile
    private var diagCache = false

    /** 上一次**实际读到**的诊断值；用于检测变化并输出可见日志 */
    @Volatile
    private var lastKnownDiag: Boolean? = null

    /** 上次上报给模块进程的诊断值，避免重复上报 */
    @Volatile
    private var lastReportedDiag: Boolean? = null

    fun enabled(context: Context?): Boolean {
        refresh(context)
        return enabledCache
    }

    fun diagnostic(context: Context?): Boolean {
        refresh(context)
        return diagCache
    }

    /**
     * D 级日志的唯一闸门：一次刷新拿同一轮快照，避免连续两次 refresh。
     * 关闭详细日志后，下一次日志事件就会读到 false，不再输出任何 D 级行。
     */
    fun detailAllowed(context: Context?): Boolean {
        refresh(context)
        return enabledCache && diagCache
    }

    private fun refresh(context: Context?) {
        val now = System.currentTimeMillis()
        if (at != 0L && now - at < TTL_MS) return

        // 一次性读两个键，保证**同一轮**拿到一致快照
        // （分开读会出现"总开关已刷新、详细日志还是旧的"半新半旧状态）
        val snapshot = ConfigFlag.readAll(context, listOf(PrefKeys.ENABLED, PrefKeys.DIAGNOSTIC))
        if (snapshot == null) {
            // provider 不通 + XSharedPreferences 也读不到（真机截图里的"Hook 侧：未连接"）：
            // 不推进 at，下次立即重试；详细日志按关闭处理，避免沿用旧 true 继续刷 D 级行。
            if (diagCache) {
                HookLog.always("cfg", "详细日志配置不可读，已按关闭处理")
            }
            diagCache = false
            if (lastKnownDiag != false) {
                lastKnownDiag = false
                report(context, false)
            }
            return
        }

        val e = snapshot.getValue(PrefKeys.ENABLED)
        val d = snapshot.getValue(PrefKeys.DIAGNOSTIC)

        enabledCache = e
        diagCache = d
        at = now

        // 诊断开关发生实际变化 → 输出一条不受开关约束的日志，用户立即可见
        val prev = lastKnownDiag
        if (prev != null && prev != d) {
            HookLog.always("cfg", "详细日志 → ${if (d) "开" else "关"}（Hook 侧已生效）")
        }
        lastKnownDiag = d

        report(context, d)
    }

    /**
     * 把 Hook 侧实际读到的诊断开关值上报给模块进程，UI 据此回显
     */
    private fun report(context: Context?, diag: Boolean) {
        if (lastReportedDiag == diag) return
        lastReportedDiag = diag
        runCatching {
            Ipc.reportDiag(context ?: HookEnv.context(), diag)
        }
    }
}
