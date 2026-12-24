package com.hyperfix.misoundx.hook

import android.content.Context
import com.hyperfix.misoundx.core.HookLog
import java.lang.reflect.Field
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method

/**
 * B 方案：目标应用内部切档通道（不依赖 Preference 页面 / Fragment 回调）。
 *
 * 目标应用在 HyperOS 4（`ro.vendor.audio.fweffect=true`）下通过隐藏框架类
 * `android.media.audiofx.AudioEffectCenter` 切换主音效：
 *  - `AudioEffectCenter.getInstance(Context)` 获取单例
 *  - `setEffectActive(String, boolean)` 激活/关闭音效
 *  - `isEffectActive(String)` / `isEffectSupported(String)` / `isEffectAvailable(String)` 查询状态
 *  - 字段 `mPresenter` 的 `setEffectDeactivate()` 关闭全部主音效
 *  - 音效名：`dolby` / `misound` / `spatial` / `surround` / `none`
 *
 * 为什么它能解决"后台失活"：入口失效的本质是设置页里的 Preference 对象被销毁，
 * 而 AudioEffectCenter 是应用常驻进程里的框架单例，不随页面销毁；直接调用它
 * 与目标应用自己切档走的是同一条链路，不需要打开任何界面。
 *
 * 安全策略：所有反射调用均 runCatching 包裹；拿不到类 / 方法 / 实例或回读不一致时
 * 返回失败，由引擎自动降级到原 Preference 回调与 A（直写偏好 + 刷新广播）通道。
 * 本类只做能力调用，不修改目标应用自身状态机。
 */
class InternalEffectChannel {

    sealed class Result {
        /** 调用成功且 isEffectActive 回读与目标一致 */
        data class Ok(val value: String) : Result()

        /** 调用失败或回读不一致（actual 为 null 表示回读不可用/异常） */
        data class Mismatch(val actual: String?, val detail: String) : Result()

        /** 框架没有该通道（非 FW 模式 / 类或方法缺失） */
        object Unavailable : Result()
    }

    /** 沉浸声（框架音效名 spatial）的调用结果 */
    sealed class SpatialResult {
        data class Ok(val on: Boolean) : SpatialResult()
        data class Mismatch(val actual: Boolean?, val detail: String) : SpatialResult()
        object Unavailable : SpatialResult()
    }

    companion object {
        const val CENTER_CLASS = "android.media.audiofx.AudioEffectCenter"
        const val EFFECT_DOLBY = "dolby"
        const val EFFECT_MISOUND = "misound"
        const val EFFECT_SPATIAL = "spatial"
        const val EFFECT_NONE = "none"

        /** 框架侧认识的全部主/辅音效名（与 HyperCeiler 的 EffectItem 一致） */
        val EFFECT_NAMES = listOf(EFFECT_DOLBY, EFFECT_MISOUND, EFFECT_SPATIAL, "surround")

        /** 不可用后重试探测的冷却时间，避免每次切换都做一遍注定失败的反射 */
        private const val PROBE_RETRY_MS = 60_000L

        /** 调用后回读 isEffectActive 的等待窗口（框架 presenter 可能异步生效） */
        private const val VERIFY_TIMEOUT_MS = 400L
        private const val VERIFY_POLL_MS = 50L
    }

    @Volatile
    private var centerClass: Class<*>? = null

    @Volatile
    private var centerInstance: Any? = null

    @Volatile
    private var getInstanceMethod: Method? = null

    @Volatile
    private var setEffectActiveMethod: Method? = null

    @Volatile
    private var isEffectActiveMethod: Method? = null

    @Volatile
    private var isEffectSupportedMethod: Method? = null

    @Volatile
    private var isEffectAvailableMethod: Method? = null

    @Volatile
    private var presenterField: Field? = null

    @Volatile
    private var available = false

    @Volatile
    private var firstProbeDone = false

    @Volatile
    private var lastProbeAt = 0L

    @Volatile
    private var lastUnavailableReason = ""

    @Volatile
    private var lastLoggedReason = ""

    @Volatile
    private var loggedAvailable = false

    /** 最近一次探测得到的框架支持音效集合（仅 isEffectSupported 至少一项有明确返回时非 null） */
    @Volatile
    private var supportedEffects: Set<String>? = null

    /** 供引擎快速判断（不触发反射） */
    val isAvailableCached: Boolean get() = available

    /** 框架明确支持且可用的档位集合；未探测/查询不可用时返回 null（不做限制） */
    fun supportedEffectValues(): Set<String>? = supportedEffects

    /**
     * 是否值得尝试内部通道。
     * 不可用后冷却 60 秒再试；探测到可用后一直返回 true（实例失效会在 applyAndVerify 内重置）。
     */
    fun shouldTry(): Boolean {
        if (available) return true
        if (!firstProbeDone) return true
        return System.currentTimeMillis() - lastProbeAt >= PROBE_RETRY_MS
    }

    /**
     * 探测并缓存 AudioEffectCenter 能力。必须在工作线程调用（可能触发 getInstance binder）。
     * 可用时输出一次能力日志（support/active 探测结果），不可用时按原因节流输出。
     */
    fun probe(context: Context): Boolean {
        val now = System.currentTimeMillis()
        if (available && centerInstance != null && now - lastProbeAt < PROBE_RETRY_MS) return true

        val ctx = context.applicationContext ?: context
        val ok = runCatching { doProbe(ctx) }.getOrElse { t ->
            markUnavailable("probe-ex:${shortEx(t)}")
            false
        }
        firstProbeDone = true
        lastProbeAt = now
        if (ok) {
            available = true
            val supportPairs = EFFECT_NAMES.associateWith { callBool(isEffectSupportedMethod, it) }
            if (supportPairs.values.any { it != null }) {
                val availablePairs = EFFECT_NAMES.associateWith {
                    callBool(isEffectAvailableMethod, it)
                }
                supportedEffects = supportPairs
                    .filter { (effect, supported) ->
                        supported == true && availablePairs[effect] != false
                    }
                    .keys
            } else {
                supportedEffects = null
            }
            if (!loggedAvailable) {
                loggedAvailable = true
                val support = EFFECT_NAMES.joinToString(" ") { "$it=${supportPairs[it]}" }
                val avail = EFFECT_NAMES.joinToString(" ") { "$it=${callBool(isEffectAvailableMethod, it)}" }
                val active = EFFECT_NAMES.joinToString(" ") { "$it=${callBool(isEffectActiveMethod, it)}" }
                HookLog.i("B", "内部切档通道就绪：$CENTER_CLASS（supported: $support；available: $avail；active: $active）")
            }
        } else {
            available = false
            supportedEffects = null
            if (lastUnavailableReason != lastLoggedReason) {
                lastLoggedReason = lastUnavailableReason
                HookLog.i("B", "内部切档通道不可用（$lastUnavailableReason），降级偏好/直写偏好通道")
            }
        }
        return ok
    }

    private fun doProbe(ctx: Context): Boolean {
        val cls = centerClass ?: runCatching { Class.forName(CENTER_CLASS) }.getOrNull()
        if (cls == null) {
            markUnavailable("ClassNotFoundException")
            return false
        }
        centerClass = cls

        val getInst = getInstanceMethod ?: findMethod(cls, "getInstance", Context::class.java)
        if (getInst == null) {
            markUnavailable("NoSuchMethod:getInstance")
            return false
        }
        getInstanceMethod = getInst

        val setActive = setEffectActiveMethod
            ?: findMethod(cls, "setEffectActive", String::class.java, Boolean::class.javaPrimitiveType!!)
        if (setActive == null) {
            markUnavailable("NoSuchMethod:setEffectActive")
            return false
        }
        setEffectActiveMethod = setActive

        val isActive = isEffectActiveMethod ?: findMethod(cls, "isEffectActive", String::class.java)
        if (isActive == null) {
            markUnavailable("NoSuchMethod:isEffectActive")
            return false
        }
        isEffectActiveMethod = isActive

        if (isEffectSupportedMethod == null) {
            isEffectSupportedMethod = findMethod(cls, "isEffectSupported", String::class.java)
        }
        if (isEffectAvailableMethod == null) {
            isEffectAvailableMethod = findMethod(cls, "isEffectAvailable", String::class.java)
        }
        if (presenterField == null) {
            presenterField = runCatching {
                cls.getDeclaredField("mPresenter").also { it.isAccessible = true }
            }.getOrNull()
        }

        if (centerInstance == null) {
            val inst = runCatching { getInst.invoke(null, ctx) }.getOrElse { t ->
                markUnavailable("getInstance-ex:${shortEx(t)}")
                return false
            }
            if (inst == null) {
                markUnavailable("getInstance-null")
                return false
            }
            centerInstance = inst
        }
        return true
    }

    /**
     * 读取当前主音效（dolby > misound > none）。回读失败返回 null（不代表 none）。
     */
    fun readActiveEffect(context: Context? = null): String? {
        if (context != null && (centerInstance == null || !available)) {
            if (!probe(context)) return null
        }
        val dolby = callBool(isEffectActiveMethod, EFFECT_DOLBY) ?: return null
        val misound = callBool(isEffectActiveMethod, EFFECT_MISOUND) ?: return null
        return when {
            dolby -> EFFECT_DOLBY
            misound -> EFFECT_MISOUND
            else -> EFFECT_NONE
        }
    }

    /**
     * 执行切换并回读确认。成功返回 [Result.Ok]；失败/不一致返回 [Result.Mismatch]；
     * 通道缺失返回 [Result.Unavailable]。必须在工作线程调用。
     */
    fun applyAndVerify(context: Context, value: String): Result {
        if (value !in listOf(EFFECT_DOLBY, EFFECT_MISOUND, EFFECT_NONE)) {
            return Result.Mismatch(null, "unsupported-value:$value")
        }
        val ctx = context.applicationContext ?: context
        if (!probe(ctx)) return Result.Unavailable

        val invoked = runCatching { invokeApply(value) }.getOrElse { t ->
            resetInstance()
            return Result.Mismatch(null, "call-ex:${shortEx(t)}")
        }
        if (!invoked) {
            return Result.Mismatch(readActiveEffect(), "call-failed")
        }

        // 回读确认：不把"调用没抛异常"当作成功，避免假成功
        val deadline = System.currentTimeMillis() + VERIFY_TIMEOUT_MS
        var actual = readActiveEffect()
        while (actual != value && actual != null && System.currentTimeMillis() < deadline) {
            runCatching { Thread.sleep(VERIFY_POLL_MS) }
            actual = readActiveEffect()
        }
        return if (actual == value) {
            Result.Ok(value)
        } else {
            Result.Mismatch(actual, "readback-mismatch")
        }
    }

    /**
     * 读取沉浸声（框架 spatial 效果）当前状态。回读失败返回 null（不代表关闭）。
     */
    fun readSpatialActive(context: Context? = null): Boolean? {
        if (context != null && (centerInstance == null || !available)) {
            if (!probe(context)) return null
        }
        return callBool(isEffectActiveMethod, EFFECT_SPATIAL)
    }

    /**
     * 开/关沉浸声并回读确认。
     *
     * 走 `setEffectActive("spatial", on)`（与主音效同一通道），不触碰主音效。
     * 先检查 supported / available；明确不支持时返回 [SpatialResult.Unavailable]。
     * 必须在工作线程调用。
     */
    fun applySpatialAndVerify(context: Context, on: Boolean): SpatialResult {
        val ctx = context.applicationContext ?: context
        if (!probe(ctx)) return SpatialResult.Unavailable

        val supported = callBool(isEffectSupportedMethod, EFFECT_SPATIAL)
        val availableEffect = callBool(isEffectAvailableMethod, EFFECT_SPATIAL)
        if (supported == false || availableEffect == false) {
            return SpatialResult.Unavailable
        }

        val invoked = runCatching { invokeSetActive(EFFECT_SPATIAL, on) }.getOrElse { t ->
            resetInstance()
            return SpatialResult.Mismatch(readSpatialActive(), "call-ex:${shortEx(t)}")
        }
        if (!invoked) return SpatialResult.Mismatch(readSpatialActive(), "call-failed")

        // 回读确认：不把"调用没抛异常"当作成功
        val deadline = System.currentTimeMillis() + VERIFY_TIMEOUT_MS
        var actual = readSpatialActive()
        while (actual != on && actual != null && System.currentTimeMillis() < deadline) {
            runCatching { Thread.sleep(VERIFY_POLL_MS) }
            actual = readSpatialActive()
        }
        return if (actual == on) {
            SpatialResult.Ok(on)
        } else {
            SpatialResult.Mismatch(actual, "readback-mismatch")
        }
    }

    private fun invokeApply(value: String): Boolean = when (value) {
        EFFECT_DOLBY -> activateMain(EFFECT_DOLBY)
        EFFECT_MISOUND -> activateMain(EFFECT_MISOUND)
        EFFECT_NONE -> deactivateMain()
        else -> false
    }

    private fun activateMain(name: String): Boolean {
        // 先关闭当前主音效，避免两个主音效同时 active（presenter 不可用时静默忽略）
        deactivateMain()
        return invokeSetActive(name, true)
    }

    /** 关闭全部主音效：优先 presenter.setEffectDeactivate()，失败则逐个 setEffectActive(name,false) */
    private fun deactivateMain(): Boolean {
        if (invokePresenterDeactivate()) return true
        invokeSetActive(EFFECT_DOLBY, false)
        invokeSetActive(EFFECT_MISOUND, false)
        return readActiveEffect() == EFFECT_NONE
    }

    private fun invokePresenterDeactivate(): Boolean {
        val inst = centerInstance ?: return false
        val field = presenterField ?: return false
        val presenter = runCatching { field.get(inst) }.getOrNull() ?: return false
        val method = runCatching { presenter.javaClass.getMethod("setEffectDeactivate") }.getOrNull()
            ?: runCatching {
                presenter.javaClass.getDeclaredMethod("setEffectDeactivate").also { it.isAccessible = true }
            }.getOrNull()
            ?: return false
        return runCatching { method.invoke(presenter); true }.getOrElse { t ->
            HookLog.d("B", "presenter.setEffectDeactivate 失败：${shortEx(t)}")
            false
        }
    }

    private fun invokeSetActive(name: String, active: Boolean): Boolean {
        val inst = centerInstance ?: return false
        val method = setEffectActiveMethod ?: return false
        return runCatching { method.invoke(inst, name, active); true }.getOrElse { t ->
            HookLog.d("B", "setEffectActive($name,$active) 失败：${shortEx(t)}")
            false
        }
    }

    private fun callBool(method: Method?, effect: String): Boolean? {
        val inst = centerInstance ?: return null
        val m = method ?: return null
        return runCatching { m.invoke(inst, effect) as? Boolean }.getOrNull()
    }

    private fun markUnavailable(reason: String) {
        lastUnavailableReason = reason
        available = false
    }

    private fun resetInstance() {
        centerInstance = null
        lastProbeAt = 0L
    }

    private fun findMethod(cls: Class<*>, name: String, vararg params: Class<*>): Method? {
        return runCatching { cls.getMethod(name, *params) }.getOrNull()
            ?: runCatching {
                cls.getDeclaredMethod(name, *params).also { it.isAccessible = true }
            }.getOrNull()
    }

    private fun shortEx(t: Throwable): String {
        val cause = if (t is InvocationTargetException) t.cause ?: t else t.cause ?: t
        return "${cause.javaClass.simpleName}:${cause.message.orEmpty().take(80)}"
    }
}
