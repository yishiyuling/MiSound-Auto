package com.hyperfix.misoundx.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * 连续圆角（squircle）背景。
 *
 * XML 的 `<shape>` 只能画标准圆弧，画不出 MIUI / 澎湃那种"方中带圆"的连续曲率。
 *
 * 【实现】圆角矩形 + 四角超椭圆弧 + 中间直线：
 *   四角各用超椭圆弧 |x/r|^n + |y/r|^n = 1（n≈4~5），
 *   四条边用直线连接 —— 这样无论卡片宽高比多大，形状都是"圆角矩形"而不是椭圆。
 *
 * 【历史 bug】早期实现把整块矩形当成一个超椭圆（a=w/2, b=h/2），
 *   结果任何非正方形容器都被画成椭圆，文字随之外溢。
 *   现在只在四角做超椭圆，整体轮廓始终是矩形。
 */
class SquircleDrawable(
    private val fillColor: Int,
    radius: Float,
    private val strokeWidth: Float = 0f,
    private val strokeColor: Int = Color.TRANSPARENT,
    private val exponent: Float = 4.6f
) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = fillColor
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = this@SquircleDrawable.strokeWidth
        color = strokeColor
        strokeJoin = Paint.Join.ROUND
    }

    private val path = Path()
    private val boundsRect = Rect()
    private var radiusPx: Float = radius

    /** 每个角的采样段数：24 段足够平滑，且只在尺寸变化时重算 */
    private val cornerSteps = 24

    init {
        paint.color = fillColor
        strokePaint.color = strokeColor
    }

    override fun draw(canvas: Canvas) {
        if (path.isEmpty) return
        canvas.drawPath(path, paint)
        if (strokeWidth > 0f) canvas.drawPath(path, strokePaint)
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        boundsRect.set(bounds)
        rebuild()
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        strokePaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        strokePaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun getOutline(outline: Outline) {
        val r = min(radiusPx, min(boundsRect.width(), boundsRect.height()) / 2f)
        outline.setRoundRect(boundsRect, r)
    }

    fun updateRadius(radius: Float) {
        radiusPx = radius
        rebuild()
        invalidateSelf()
    }

    /** 实际生效的圆角半径（不超过短边一半） */
    private fun effectiveRadius(): Float =
        radiusPx.coerceIn(0f, min(boundsRect.width(), boundsRect.height()) / 2f)

    private fun rebuild() {
        val w = boundsRect.width().toFloat()
        val h = boundsRect.height().toFloat()
        if (w <= 0f || h <= 0f) return

        val l = boundsRect.left.toFloat()
        val t = boundsRect.top.toFloat()
        val r = effectiveRadius()

        path.reset()
        if (r <= 0f) {
            path.addRect(RectF(l, t, l + w, t + h), Path.Direction.CW)
            return
        }

        val n = exponent.coerceIn(2f, 8f)

        // 从上边左侧出发，顺时针一圈
        path.moveTo(l + r, t)
        // 上边 → 右上角
        path.lineTo(l + w - r, t)
        appendCorner(l + w - r, t + r, r, n, -90.0, 0.0)
        // 右边 → 右下角
        path.lineTo(l + w, t + h - r)
        appendCorner(l + w - r, t + h - r, r, n, 0.0, 90.0)
        // 下边 → 左下角
        path.lineTo(l + r, t + h)
        appendCorner(l + r, t + h - r, r, n, 90.0, 180.0)
        // 左边 → 左上角
        path.lineTo(l, t + r)
        appendCorner(l + r, t + r, r, n, 180.0, 270.0)
        path.close()
    }

    /**
     * 追加一段超椭圆弧。
     *
     * 圆心 (cx, cy)，半径 r，角度从 [startDeg] 到 [endDeg]（0° = 正右方，顺时针）。
     * 参数方程：x = cx + r·sgn(cosθ)·|cosθ|^(2/n)，y = cy + r·sgn(sinθ)·|sinθ|^(2/n)
     * n=2 退化为普通圆弧，n 越大越接近直角（连续曲率感越强）。
     */
    private fun appendCorner(cx: Float, cy: Float, r: Float, n: Float, startDeg: Double, endDeg: Double) {
        val p = 2.0 / n
        for (i in 0..cornerSteps) {
            val deg = startDeg + (endDeg - startDeg) * i / cornerSteps
            val rad = Math.toRadians(deg)
            val c = cos(rad)
            val s = sin(rad)
            val x = cx + r * signedPow(c, p)
            val y = cy + r * signedPow(s, p)
            path.lineTo(x, y)
        }
    }

    private fun signedPow(v: Double, p: Double): Float =
        if (v == 0.0) 0f else (Math.signum(v) * abs(v).pow(p)).toFloat()

    private fun abs(v: Double): Double = if (v < 0) -v else v
}
