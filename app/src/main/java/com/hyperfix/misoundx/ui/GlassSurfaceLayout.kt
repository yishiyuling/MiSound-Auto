package com.hyperfix.misoundx.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.ViewOutlineProvider
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 柔光玻璃面板（顶栏 / 导航条共用）。
 *
 * 【官方依据】小米澎湃OS 4「柔光玻璃」材质，官方原文（mi.com/hyperos + 官方公众号）：
 *   「它不仅能感知环境颜色，呈现更细腻的视觉质感，同时能感知内容属性，自适应通透度，
 *     提供最佳可读性。同时，它还可以感知交互行为，用灵动的光效，生动响应你的操作。」
 *   英文页对应："Sense ambient colors and blend in seamlessly" /
 *             "Adapts transparency based on content, for clearer recognition and more refined layers"
 *
 * 本类实现其中两项（第三项「感知交互行为」由 LightGlowOverlay 承担）：
 *
 *  1. 感知环境颜色 —— 采样身后内容的平均色，按 [ambientStrength] 渗入玻璃底色，
 *     让玻璃随内容冷暖变化（"blend in seamlessly"）。
 *
 *  2. 内容自适应通透度 —— 同时算出背景的「偏离度」（与玻璃底色的亮度差）
 *     与「繁忙度」（亮度标准差）。两者越高，玻璃越不透明，保证文字可读；
 *     两者都低时略微更通透，让玻璃质感显出来。
 *
 * 模糊两条路径：
 *  - API 31+：RenderNode.setRenderEffect 真高斯，采样只需 1/4；
 *  - 更低版本：1/8 降采样后放大，FILTER_BITMAP 双线性天然产生模糊。
 *
 * 遮罩：顶栏用"上实下虚"（顶部不透明 surface → 底部透明），让内容从下方淡出。
 *
 * 采样时机：布局完成 / 切页 / 滚动停止 120ms。滚动中复用旧快照（1/8 缩放下残影不可见），
 * 这是"零掉帧"的代价，不是 bug。
 */
class GlassSurfaceLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0
) : FrameLayout(context, attrs, defStyle) {

    enum class Mask { NONE, TOP_SOLID }

    private var source: View? = null

    /** 采样比例：有 RenderEffect 时 4 足够，纯降采样时 8 更糊 */
    var blurScale: Int = 8
        set(value) {
            field = value.coerceIn(2, 24)
        }

    var cornerRadius: Float = 0f
    var tintColor: Int = 0x8CFFFFFF.toInt()
        set(value) {
            field = value
            baseTint = value
            recomputeTint()
        }
    var strokeColor: Int = 0x1A000000
    var strokeWidth: Float = 0f
    var maskMode: Mask = Mask.NONE

    /** 玻璃下方需要淡化到的底色（与 windowBackground 同色） */
    var fadeColor: Int = Color.WHITE

    // ---------- 官方 OS4：环境色感知 + 内容自适应通透度 ----------

    /** 感知环境颜色：把身后内容的平均色渗入玻璃底色 */
    var ambientEnabled: Boolean = true
        set(value) {
            field = value
            recomputeTint()
        }

    /** 环境色渗入比例（0 = 完全不渗，1 = 玻璃底色完全等于内容平均色） */
    var ambientStrength: Float = 0.18f
        set(value) {
            field = value.coerceIn(0f, 1f)
            recomputeTint()
        }

    /** 内容自适应通透度：按背景偏离度/繁忙度调整不透明度 */
    var adaptiveEnabled: Boolean = true
        set(value) {
            field = value
            recomputeTint()
        }

    /** 自适应强度：越大，内容复杂时玻璃越不透明 */
    var adaptiveStrength: Float = 0.55f
        set(value) {
            field = value.coerceIn(0f, 2f)
            recomputeTint()
        }

    /** 身后内容的平均色（感知结果，供光效等复用） */
    var ambientColor: Int = Color.TRANSPARENT
        private set

    /** 身后内容的平均亮度 0..1 */
    var contentLuminance: Float = 0.5f
        private set

    /** 身后内容的亮度标准差 0..1，越大代表内容越"花" */
    var contentContrast: Float = 0f
        private set

    /** 当前实际用于绘制的 tint（已叠加环境色与自适应） */
    private var effectiveTint: Int = tintColor
    private var baseTint: Int = tintColor

    private var snapshot: Bitmap? = null
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()
    private val tmp = IntArray(2)
    private val srcTmp = IntArray(2)
    private var fadeShader: Shader? = null

    val supportsRealBlur: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    fun bindSource(view: View) {
        source = view
        view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> scheduleCapture() }
    }

    fun scheduleCapture() {
        removeCallbacks(captureRunnable)
        postDelayed(captureRunnable, UiMetrics.GLASS_CAPTURE_DELAY_MS)
    }

    private val captureRunnable = Runnable { capture() }

    fun capture() {
        val src = source ?: return
        if (width <= 0 || height <= 0) return
        if (src.width <= 0 || src.height <= 0) return

        val scale = if (supportsRealBlur) minOf(blurScale, 4) else blurScale
        val bw = (src.width / scale).coerceAtLeast(1)
        val bh = (src.height / scale).coerceAtLeast(1)

        val bitmap = runCatching {
            Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        }.getOrNull() ?: return

        val canvas = Canvas(bitmap)
        canvas.scale(1f / scale, 1f / scale)

        getLocationOnScreen(tmp)
        src.getLocationOnScreen(srcTmp)
        canvas.translate((srcTmp[0] - tmp[0]).toFloat(), (srcTmp[1] - tmp[1]).toFloat())

        runCatching { src.draw(canvas) }

        snapshot?.recycle()
        snapshot = bitmap
        nodeDirty = true
        analyze(bitmap)
        invalidate()
    }

    /**
     * 感知环境颜色 + 内容属性。
     *
     * 稀疏网格采样（16×8）即可代表整体：位图本身已是 1/4~1/8 降采样，
     * 再做全量遍历纯属浪费。分析在 capture() 里做一次，不在 onDraw 里做。
     */
    private fun analyze(bitmap: Bitmap) {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return

        val stepX = max(1, w / UiMetrics.ANALYZE_GRID_X)
        val stepY = max(1, h / UiMetrics.ANALYZE_GRID_Y)

        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var sumL = 0.0
        var sumL2 = 0.0
        var n = 0

        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val p = bitmap.getPixel(x, y)
                val r = Color.red(p)
                val g = Color.green(p)
                val b = Color.blue(p)
                val lum = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0
                sumR += r
                sumG += g
                sumB += b
                sumL += lum
                sumL2 += lum * lum
                n++
                x += stepX
            }
            y += stepY
        }
        if (n == 0) return

        ambientColor = Color.rgb((sumR / n).toInt(), (sumG / n).toInt(), (sumB / n).toInt())
        val mean = sumL / n
        contentLuminance = mean.toFloat()
        val variance = (sumL2 / n) - mean * mean
        contentContrast = sqrt(abs(variance)).toFloat().coerceIn(0f, 1f)

        recomputeTint()
    }

    /**
     * 由「环境色」与「内容属性」推导实际 tint。
     *
     * 信号 = 0.6×偏离度 + 0.4×繁忙度
     *   偏离度 = |玻璃底色亮度 − 背景亮度|：背景与玻璃底色差得越远，越要靠不透明把它拉回来；
     *   繁忙度 = 背景亮度标准差：内容越花，文字越容易被干扰，越要不透明。
     * 系数 f = 0.85 + adaptiveStrength × 信号：平坦且同色时略更通透（0.85），
     * 复杂或异色时更不透明。
     */
    private fun recomputeTint() {
        val base = baseTint
        val baseA = Color.alpha(base)
        var r = Color.red(base)
        var g = Color.green(base)
        var b = Color.blue(base)
        var a = baseA

        if (ambientEnabled && ambientColor != Color.TRANSPARENT) {
            r = mix(r, Color.red(ambientColor), ambientStrength)
            g = mix(g, Color.green(ambientColor), ambientStrength)
            b = mix(b, Color.blue(ambientColor), ambientStrength)
        }

        if (adaptiveEnabled) {
            val tintLum = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0
            val diverge = abs(tintLum - contentLuminance).toFloat()
            val busy = (contentContrast * UiMetrics.ADAPTIVE_BUSY_SCALE).coerceIn(0f, 1f)
            val signal = (UiMetrics.ADAPTIVE_WEIGHT_DIVERGE * diverge +
                UiMetrics.ADAPTIVE_WEIGHT_BUSY * busy).coerceIn(0f, 1f)
            val factor = UiMetrics.ADAPTIVE_BASE + adaptiveStrength * signal
            a = (baseA * factor).roundToInt()
                .coerceIn((baseA * UiMetrics.ADAPTIVE_MIN_RATIO).roundToInt(), 255)
        }

        effectiveTint = Color.argb(a, r, g, b)
        tintPaint.color = effectiveTint
        invalidate()
    }

    private fun mix(from: Int, to: Int, t: Float): Int =
        (from + (to - from) * t).roundToInt().coerceIn(0, 255)

    /**
     * 与 SquircleDrawable 同构的连续圆角路径（超椭圆角 + 直边）。
     * 玻璃面板自身画形状，外面不要再加 clip，否则贴边描边会被削掉。
     */
    private fun squirclePath(rect: RectF, radius: Float): android.graphics.Path {
        val path = android.graphics.Path()
        val r = radius.coerceIn(0f, minOf(rect.width(), rect.height()) / 2f)
        if (r <= 0f) {
            path.addRect(rect, android.graphics.Path.Direction.CW)
            return path
        }
        val power = 2.0 / 4.6
        fun signedPow(v: Double): Float =
            if (v == 0.0) 0f else (Math.signum(v) * Math.pow(Math.abs(v), power)).toFloat()
        fun corner(cx: Float, cy: Float, startDeg: Double, endDeg: Double) {
            val steps = 18
            for (i in 0..steps) {
                val rad = Math.toRadians(startDeg + (endDeg - startDeg) * i / steps)
                path.lineTo(cx + r * signedPow(cos(rad)), cy + r * signedPow(sin(rad)))
            }
        }
        path.moveTo(rect.left + r, rect.top)
        path.lineTo(rect.right - r, rect.top)
        corner(rect.right - r, rect.top + r, -90.0, 0.0)
        path.lineTo(rect.right, rect.bottom - r)
        corner(rect.right - r, rect.bottom - r, 0.0, 90.0)
        path.lineTo(rect.left + r, rect.bottom)
        corner(rect.left + r, rect.bottom - r, 90.0, 180.0)
        path.lineTo(rect.left, rect.top + r)
        corner(rect.left + r, rect.top + r, 180.0, 270.0)
        path.close()
        return path
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fadeShader = null
        scheduleCapture()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        rect.set(0f, 0f, w, h)

        // 连续圆角（squircle），与普通四分之一圆弧区分：角部曲率不突变
        val clipPath = squirclePath(rect, cornerRadius)

        val save = canvas.save()
        canvas.clipPath(clipPath)

        val bmp = snapshot
        if (bmp != null) {
            drawBackdrop(canvas, bmp)
        } else {
            canvas.drawColor(effectiveTint)
        }

        canvas.drawRect(rect, tintPaint)

        // 上实下虚：用底色渐变把玻璃"淡出"，文字（子 View）不受影响
        if (maskMode == Mask.TOP_SOLID) {
            val shader = fadeShader ?: LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(fadeColor, fadeColor and 0x00FFFFFF),
                null,
                Shader.TileMode.CLAMP
            ).also { fadeShader = it }
            paint.shader = shader
            canvas.drawRect(rect, paint)
            paint.shader = null
        }

        canvas.restoreToCount(save)

        if (strokeWidth > 0f) {
            strokePaint.strokeWidth = strokeWidth
            strokePaint.color = strokeColor
            canvas.drawPath(clipPath, strokePaint)
        }

        super.onDraw(canvas)
    }

    private var blurApplied = false
    private var renderNode: RenderNode? = null
    private var nodeDirty = true

    /**
     * 真模糊只有一条路：RenderNode.setRenderEffect（API 31+）。
     * Paint 上没有 setRenderEffect，所以必须把位图录进 RenderNode 再 drawRenderNode。
     * API 29 以下没有 RenderNode，直接靠降采样上采样。
     */
    private fun drawBackdrop(canvas: Canvas, bitmap: Bitmap) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            canvas.drawBitmap(bitmap, null, rect, paint)
            return
        }
        val ok = runCatching {
            val node = renderNode ?: RenderNode("glassSurface").also { renderNode = it }
            if (!blurApplied && supportsRealBlur) {
                node.setRenderEffect(
                    RenderEffect.createBlurEffect(blurRadiusDp, blurRadiusDp, Shader.TileMode.CLAMP)
                )
                blurApplied = true
            }
            if (nodeDirty || node.width != width || node.height != height) {
                node.setPosition(0, 0, width, height)
                val recording = node.beginRecording(width, height)
                recording.drawBitmap(bitmap, null, rect, paint)
                node.endRecording()
                nodeDirty = false
            }
            canvas.drawRenderNode(node)
            true
        }.getOrDefault(false)

        if (!ok) canvas.drawBitmap(bitmap, null, rect, paint)
    }

    private val blurRadiusDp: Float
        get() = UiMetrics.GLASS_BLUR_RADIUS_DP * resources.displayMetrics.density

    override fun onDetachedFromWindow() {
        removeCallbacks(captureRunnable)
        snapshot?.recycle()
        snapshot = null
        renderNode = null
        super.onDetachedFromWindow()
    }

    fun setGlassColors(tint: Int, stroke: Int, strokeW: Float) {
        strokeColor = stroke
        strokeWidth = strokeW
        strokePaint.color = stroke
        tintColor = tint
    }

    init {
        baseTint = tintColor
        effectiveTint = tintColor
        tintPaint.color = effectiveTint
        strokePaint.color = strokeColor
        setWillNotDraw(false)
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                val r = if (cornerRadius > 0f) cornerRadius else 0f
                if (r > 0f) outline.setRoundRect(0, 0, view.width, view.height, r)
                else outline.setRect(0, 0, view.width, view.height)
            }
        }
        clipToOutline = true
    }
}
