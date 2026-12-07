package com.hyperfix.misoundx.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot

/**
 * 交互光效层（官方 OS4「柔光玻璃」的第三项能力）。
 *
 * 【官方依据】小米澎湃OS 4 官方原文：
 *   中文：「它还可以感知交互行为，用灵动的光效，生动响应你的操作。」
 *   英文页："Tap to see light glow, responses shine naturally" /
 *          "Drag to see light flow, transitions feel vibrant" /
 *          "Light effects follow your drag path naturally, making every move connected and alive"
 *
 * 两类光效：
 *   点击光晕（tap glow）—— 按下处生成径向光斑，向外扩散并淡出；
 *   拖拽光流（drag flow）—— 光斑沿手指轨迹连续跟随，轨迹保留渐隐拖尾。
 *
 * 设计要点：
 *   - 本层是纯绘制覆盖层，自身不拦截触摸（onTouchEvent 返回 false），
 *     触摸由 [bind] 绑定的目标 View 通过 [onTouch] 转发进来。
 *   - 不持 bitmap、不做模糊，只画渐变圆 —— 掉帧风险低。
 *   - 系统关闭动画（ANIMATOR_DURATION_SCALE=0）或低端设备时 [glowEnabled] 置 false。
 */
class LightGlowOverlay @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : View(context, attrs, defStyle) {

    /** 一颗光斑：位置、起始时间、寿命、峰值半径、是否拖拽轨迹 */
    private class Glow(
        var x: Float,
        var y: Float,
        var start: Long,
        var life: Long,
        var radius: Float,
        var color: Int,
        var trailing: Boolean
    )

    private val glows = ArrayList<Glow>(24)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** 光效总开关（系统关闭动画 / 低端设备时为 false）；不能叫 enabled，会与 View.setEnabled 冲突 */
    var glowEnabled: Boolean = true

    /** 点击光晕颜色（默认跟随强调色，运行时可换成玻璃感知到的环境色） */
    var tapColor: Int = 0x593482FF

    /** 拖拽光流颜色 */
    var dragColor: Int = 0x333482FF

    private var dragging = false
    private var lastX = 0f
    private var lastY = 0f
    private var lastTrailAt = 0L

    init {
        setWillNotDraw(false)
        isClickable = false
        isFocusable = false
    }

    /** 覆盖层不拦截触摸：只画，不吃事件 */
    override fun onTouchEvent(event: MotionEvent): Boolean = false

    /**
     * 把目标 View 的触摸转发进来。
     * 返回 false 让目标 View 自己的点击/按压逻辑照常工作。
     */
    fun bind(target: View) {
        target.setOnTouchListener { v, event ->
            if (glowEnabled) onTouch(v, event)
            false
        }
    }

    /** 由目标 View 的触摸回调调用；坐标换算到本层坐标系 */
    fun onTouch(target: View, event: MotionEvent) {
        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val tLoc = IntArray(2)
        target.getLocationOnScreen(tLoc)

        val x = event.rawX - loc[0]
        val y = event.rawY - loc[1]
        val now = SystemClock.uptimeMillis()

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = true
                lastX = x
                lastY = y
                lastTrailAt = now
                addGlow(x, y, now, TAP_LIFE, tapRadius, tapColor, trailing = false)
            }

            MotionEvent.ACTION_MOVE -> {
                if (!dragging) return
                // 光流：按时间间隔而不是按事件补点，避免高采样率设备堆叠过多光斑
                if (now - lastTrailAt >= TRAIL_INTERVAL_MS) {
                    val dist = hypot(x - lastX, y - lastY)
                    if (dist >= MIN_TRAIL_DIST) {
                        addGlow(x, y, now, TRAIL_LIFE, trailRadius, dragColor, trailing = true)
                        lastX = x
                        lastY = y
                        lastTrailAt = now
                    }
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false
            }
        }
        invalidate()
    }

    private fun addGlow(x: Float, y: Float, start: Long, life: Long, radius: Float, color: Int, trailing: Boolean) {
        if (glows.size >= MAX_GLOWS) glows.removeAt(0)
        glows.add(Glow(x, y, start, life, radius, color, trailing))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!glowEnabled || glows.isEmpty()) return

        val now = SystemClock.uptimeMillis()
        val density = resources.displayMetrics.density

        // 倒序遍历：过期的顺手删掉
        for (i in glows.size - 1 downTo 0) {
            val g = glows[i]
            val t = (now - g.start).toFloat() / g.life
            if (t >= 1f) {
                glows.removeAt(i)
                continue
            }
            // 点击光晕：半径外扩 + 淡出；拖拽光流：半径基本不变、只淡出
            val radius = if (g.trailing) {
                g.radius * density
            } else {
                g.radius * density * (0.45f + 0.55f * easeOut(t))
            }
            val alpha = (1f - t) * (if (g.trailing) 0.8f else 1f)

            val baseAlpha = Color.alpha(g.color)
            val a = (baseAlpha * alpha).toInt().coerceIn(0, 255)
            val rgb = g.color and 0x00FFFFFF
            val center = (a shl 24) or rgb
            val edge = rgb  // 透明

            paint.shader = RadialGradient(
                g.x, g.y, radius.coerceAtLeast(1f),
                intArrayOf(center, edge),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(g.x, g.y, radius, paint)
        }
        paint.shader = null

        if (glows.isNotEmpty()) postInvalidateOnAnimation()
    }

    private fun easeOut(t: Float): Float = 1f - (1f - t) * (1f - t) * (1f - t)

    private companion object {
        const val MAX_GLOWS = 24
        const val TAP_LIFE = UiMetrics.GLOW_TAP_LIFE_MS
        const val TRAIL_LIFE = UiMetrics.GLOW_TRAIL_LIFE_MS
        const val TRAIL_INTERVAL_MS = 16L
        const val MIN_TRAIL_DIST = 6f
        const val tapRadius = UiMetrics.GLOW_TAP_RADIUS_DP
        const val trailRadius = UiMetrics.GLOW_TRAIL_RADIUS_DP
    }
}
