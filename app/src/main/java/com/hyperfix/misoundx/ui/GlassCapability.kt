package com.hyperfix.misoundx.ui

import android.os.Build
import java.io.File

/**
 * 柔光玻璃能力分级。
 *
 * 【官方依据】小米澎湃OS 4 官方原文（官方公众号「一气呵成看懂小米澎湃OS 4」）：
 *   「*因硬件性能限制，『柔光玻璃』材质、交互光效等，将适配：
 *     搭载骁龙8至尊版移动平台及以上的手机和平板产品
 *     搭载天玑9500旗舰移动平台及以上的手机产品
 *     搭载玄戒O1 3nm旗舰处理器及以上的手机产品」
 *
 * 官方把材质与交互光效绑定在旗舰 SoC 上。本模块无法读取 SoC 型号（无权限、
 * 且 Build.HARDWARE 在各家 ROM 上并不可靠），因此采用「按实际渲染能力与设备档位分级」：
 *
 *   FULL    —— 真模糊 + 环境色感知 + 自适应通透度 + 交互光效全开
 *   PARTIAL —— 保留模糊与环境色感知，关闭交互光效（实时性最强、最吃性能）
 *   BASIC   —— 只保留降采样模糊，不做内容分析与光效
 *
 * 判定顺序：低端设备（isLowRamDevice）→ BASIC；无 RenderNode（API<29）→ BASIC；
 * 无真模糊（API<31）→ PARTIAL；其余 → FULL。
 */
object GlassCapability {

    enum class Level { FULL, PARTIAL, BASIC }

    /** 是否具备 RenderNode（真模糊与光效的前提） */
    val hasRenderNode: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    /** 是否具备 RenderEffect 真高斯模糊 */
    val hasRealBlur: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    /**
     * 读取 SoC 型号用于日志展示（非判定依据）。
     * ro.board.platform / ro.soc.model 在澎湃OS 上通常可读，读不到返回 null。
     */
    fun socName(): String? = runCatching {
        val candidates = listOf("ro.soc.model", "ro.board.platform", "ro.hardware")
        for (key in candidates) {
            val v = getSystemProp(key)
            if (!v.isNullOrBlank()) return v.trim()
        }
        null
    }.getOrNull()

    private fun getSystemProp(key: String): String? = runCatching {
        val cls = Class.forName("android.os.SystemProperties")
        val m = cls.getMethod("get", String::class.java)
        m.invoke(null, key) as? String
    }.getOrNull()

    /** 供日志/关于页展示的档位描述 */
    fun describe(lowEnd: Boolean): String {
        val level = levelOf(lowEnd)
        val soc = socName()
        val base = when (level) {
            Level.FULL -> "完整（真模糊 + 环境色感知 + 自适应通透度 + 交互光效）"
            Level.PARTIAL -> "部分（真模糊 + 环境色感知 + 自适应通透度，交互光效关闭）"
            Level.BASIC -> "基础（仅降采样模糊）"
        }
        return if (soc == null) base else "$base · $soc"
    }

    fun levelOf(lowEnd: Boolean): Level = when {
        lowEnd || !hasRenderNode -> Level.BASIC
        !hasRealBlur -> Level.PARTIAL
        else -> Level.FULL
    }
}
