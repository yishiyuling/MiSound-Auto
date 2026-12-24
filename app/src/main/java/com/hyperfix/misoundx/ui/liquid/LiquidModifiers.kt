/*
 * Liquid Glass modifiers (drawBackdrop, layerBackdrop, specular Highlight, Shadow, InnerShadow)
 * adapted from Kyant0/AndroidLiquidGlass (Apache License 2.0) for Compose 1.9.0.
 */
package com.hyperfix.misoundx.ui.liquid

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy as GraphicsCompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.node.requireDensity
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceAtMost
import kotlin.math.PI
import kotlin.math.ceil

@Immutable
interface HighlightStyle {
    val color: Color
    val blendMode: BlendMode

    fun DrawScope.createShader(
        shape: Shape,
        shaderCache: LiquidShaderCache
    ): LiquidRuntimeShader?

    @Immutable
    data class Plain(
        override val color: Color = Color.White.copy(alpha = 0.38f),
        override val blendMode: BlendMode = BlendMode.Plus
    ) : HighlightStyle {
        override fun DrawScope.createShader(
            shape: Shape,
            shaderCache: LiquidShaderCache
        ): LiquidRuntimeShader? = null
    }

    @Immutable
    data class Default(
        override val color: Color = Color.White.copy(alpha = 0.52f),
        override val blendMode: BlendMode = BlendMode.Plus,
        val angle: Float = 45f,
        val falloff: Float = 1f
    ) : HighlightStyle {
        override fun DrawScope.createShader(
            shape: Shape,
            shaderCache: LiquidShaderCache
        ): LiquidRuntimeShader? {
            if (!isRuntimeShaderSupported()) return null
            val radii = extractCornerRadii(shape, size, layoutDirection, this)
                ?: FloatArray(4) { size.minDimension / 2f }
            return shaderCache.obtain("DefaultHighlight", DefaultHighlightShader).apply {
                setFloatUniform("size", size.width, size.height)
                setFloatUniform("cornerRadii", radii)
                setColorUniform("color", color.copy(alpha = 1f))
                setFloatUniform("angle", angle * (PI / 180f).toFloat())
                setFloatUniform("falloff", falloff)
            }
        }
    }

    @Immutable
    data class Ambient(
        val intensity: Float = 0.38f
    ) : HighlightStyle {
        override val color: Color = Color.White.copy(alpha = intensity)
        override val blendMode: BlendMode = DrawScope.DefaultBlendMode

        override fun DrawScope.createShader(
            shape: Shape,
            shaderCache: LiquidShaderCache
        ): LiquidRuntimeShader? {
            if (!isRuntimeShaderSupported()) return null
            val radii = extractCornerRadii(shape, size, layoutDirection, this)
                ?: FloatArray(4) { size.minDimension / 2f }
            return shaderCache.obtain("AmbientHighlight", AmbientHighlightShader).apply {
                setFloatUniform("size", size.width, size.height)
                setFloatUniform("cornerRadii", radii)
                setFloatUniform("angle", 45f * (PI / 180f).toFloat())
                setFloatUniform("falloff", 1f)
            }
        }
    }

    companion object {
        @Stable
        val Default: Default = Default()

        @Stable
        val Ambient: Ambient = Ambient()

        @Stable
        val Plain: Plain = Plain()
    }
}

@Immutable
data class Highlight(
    val width: Dp = 0.75.dp,
    val blurRadius: Dp = width / 2f,
    val alpha: Float = 1f,
    val style: HighlightStyle = HighlightStyle.Default
) {
    companion object {
        @Stable
        val Default: Highlight = Highlight()

        @Stable
        val Ambient: Highlight = Highlight(style = HighlightStyle.Ambient)

        @Stable
        val Plain: Highlight = Highlight(style = HighlightStyle.Plain)
    }
}

@Immutable
data class Shadow(
    val radius: Dp = 20.dp,
    val offset: DpOffset = DpOffset(0.dp, radius / 5f),
    val color: Color = Color.Black.copy(alpha = 0.12f),
    val alpha: Float = 1f,
    val blendMode: BlendMode = DrawScope.DefaultBlendMode
) {
    companion object {
        @Stable
        val Default: Shadow = Shadow()
    }
}

@Immutable
data class InnerShadow(
    val radius: Dp = 18.dp,
    val offset: DpOffset = DpOffset(0.dp, radius * 0.6f),
    val color: Color = Color.Black.copy(alpha = 0.14f),
    val alpha: Float = 1f,
    val blendMode: BlendMode = DrawScope.DefaultBlendMode
) {
    companion object {
        @Stable
        val Default: InnerShadow = InnerShadow()
    }
}

fun Modifier.layerBackdrop(backdrop: LayerBackdrop): Modifier =
    this then LayerBackdropElement(backdrop)

private class LayerBackdropElement(
    val backdrop: LayerBackdrop
) : ModifierNodeElement<LayerBackdropNode>() {
    override fun create() = LayerBackdropNode(backdrop)

    override fun update(node: LayerBackdropNode) {
        if (node.backdrop != backdrop) {
            node.backdrop.layerCoordinates = null
            node.backdrop = backdrop
        }
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "layerBackdrop"
        properties["backdrop"] = backdrop
    }

    override fun equals(other: Any?): Boolean =
        this === other || (other is LayerBackdropElement && other.backdrop == backdrop)

    override fun hashCode(): Int = backdrop.hashCode()
}

private class LayerBackdropNode(
    var backdrop: LayerBackdrop
) : DrawModifierNode, GlobalPositionAwareModifierNode, Modifier.Node() {
    private var recording = false

    override fun ContentDrawScope.draw() {
        drawContent()
        if (recording) return
        recording = true
        try {
            recordIntoLayer(backdrop.graphicsLayer, requireDensity()) {
                backdrop.onDraw(this@draw)
            }
        } finally {
            recording = false
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            backdrop.layerCoordinates = coordinates
        }
    }

    override fun onDetach() {
        backdrop.layerCoordinates = null
    }
}

private val DefaultHighlightProvider = { Highlight.Default }
private val DefaultShadowProvider = { Shadow.Default }
private val DefaultOnDrawBackdrop: DrawScope.(DrawScope.() -> Unit) -> Unit = { it() }

fun Modifier.drawBackdrop(
    backdrop: Backdrop,
    shape: () -> Shape,
    effects: BackdropEffectScope.() -> Unit,
    highlight: (() -> Highlight?)? = DefaultHighlightProvider,
    shadow: (() -> Shadow?)? = DefaultShadowProvider,
    innerShadow: (() -> InnerShadow?)? = null,
    layerBlock: (GraphicsLayerScope.() -> Unit)? = null,
    exportedBackdrop: LayerBackdrop? = null,
    onDrawBehind: (DrawScope.() -> Unit)? = null,
    onDrawBackdrop: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit = DefaultOnDrawBackdrop,
    onDrawSurface: (DrawScope.() -> Unit)? = null,
    onDrawFront: (DrawScope.() -> Unit)? = null
): Modifier {
    val shapeProvider = ShapeProvider(shape)
    return this
        .then(if (layerBlock != null) Modifier.graphicsLayer(layerBlock) else Modifier)
        .then(if (innerShadow != null) InnerShadowElement(shapeProvider, innerShadow) else Modifier)
        .then(if (shadow != null) ShadowElement(shapeProvider, shadow) else Modifier)
        .then(if (highlight != null) HighlightElement(shapeProvider, highlight) else Modifier)
        .then(
            DrawBackdropElement(
                backdrop = backdrop,
                shapeProvider = shapeProvider,
                effects = effects,
                layerBlock = layerBlock,
                exportedBackdrop = exportedBackdrop,
                onDrawBehind = onDrawBehind,
                onDrawBackdrop = onDrawBackdrop,
                onDrawSurface = onDrawSurface,
                onDrawFront = onDrawFront
            )
        )
}

private class DrawBackdropElement(
    val backdrop: Backdrop,
    val shapeProvider: ShapeProvider,
    val effects: BackdropEffectScope.() -> Unit,
    val layerBlock: (GraphicsLayerScope.() -> Unit)?,
    val exportedBackdrop: LayerBackdrop?,
    val onDrawBehind: (DrawScope.() -> Unit)?,
    val onDrawBackdrop: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit,
    val onDrawSurface: (DrawScope.() -> Unit)?,
    val onDrawFront: (DrawScope.() -> Unit)?
) : ModifierNodeElement<DrawBackdropNode>() {
    override fun create() = DrawBackdropNode(
        backdrop, shapeProvider, effects, layerBlock, exportedBackdrop,
        onDrawBehind, onDrawBackdrop, onDrawSurface, onDrawFront
    )

    override fun update(node: DrawBackdropNode) {
        node.backdrop = backdrop
        node.shapeProvider = shapeProvider
        node.effects = effects
        node.layerBlock = layerBlock
        if (node.exportedBackdrop != exportedBackdrop) {
            node.exportedBackdrop?.layerCoordinates = null
            node.exportedBackdrop = exportedBackdrop
        }
        node.onDrawBehind = onDrawBehind
        node.onDrawBackdrop = onDrawBackdrop
        node.onDrawSurface = onDrawSurface
        node.onDrawFront = onDrawFront
        node.invalidateDrawCache()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "drawBackdrop"
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DrawBackdropElement) return false
        return backdrop == other.backdrop &&
            shapeProvider == other.shapeProvider &&
            effects == other.effects &&
            layerBlock == other.layerBlock &&
            exportedBackdrop == other.exportedBackdrop &&
            onDrawBehind == other.onDrawBehind &&
            onDrawBackdrop == other.onDrawBackdrop &&
            onDrawSurface == other.onDrawSurface &&
            onDrawFront == other.onDrawFront
    }

    override fun hashCode(): Int {
        var r = backdrop.hashCode()
        r = 31 * r + shapeProvider.hashCode()
        r = 31 * r + effects.hashCode()
        r = 31 * r + (layerBlock?.hashCode() ?: 0)
        r = 31 * r + (exportedBackdrop?.hashCode() ?: 0)
        r = 31 * r + (onDrawBehind?.hashCode() ?: 0)
        r = 31 * r + onDrawBackdrop.hashCode()
        r = 31 * r + (onDrawSurface?.hashCode() ?: 0)
        r = 31 * r + (onDrawFront?.hashCode() ?: 0)
        return r
    }
}

private class DrawBackdropNode(
    var backdrop: Backdrop,
    var shapeProvider: ShapeProvider,
    var effects: BackdropEffectScope.() -> Unit,
    var layerBlock: (GraphicsLayerScope.() -> Unit)?,
    var exportedBackdrop: LayerBackdrop?,
    var onDrawBehind: (DrawScope.() -> Unit)?,
    var onDrawBackdrop: DrawScope.(drawBackdrop: DrawScope.() -> Unit) -> Unit,
    var onDrawSurface: (DrawScope.() -> Unit)?,
    var onDrawFront: (DrawScope.() -> Unit)?
) : LayoutModifierNode, DrawModifierNode, GlobalPositionAwareModifierNode,
    ObserverModifierNode, Modifier.Node() {

    private val effectScope = object : BackdropEffectScopeImpl() {
        override val shape: Shape get() = shapeProvider.innerShape
    }

    private var graphicsLayer: GraphicsLayer? = null

    private val layoutLayerBlock: GraphicsLayerScope.() -> Unit = {
        clip = true
        shape = shapeProvider.shape
        compositingStrategy = GraphicsCompositingStrategy.Offscreen
    }

    private var layoutCoordinates: LayoutCoordinates? by mutableStateOf(null, neverEqualPolicy())
    private var padding by mutableFloatStateOf(0f)

    private val recordBackdropBlock: DrawScope.() -> Unit = {
        val canvas = drawContext.canvas
        val pad = padding
        if (pad != 0f) canvas.translate(pad, pad)
        onDrawBackdrop {
            with(backdrop) {
                drawBackdrop(effectScope, layoutCoordinates, layerBlock)
            }
        }
        if (pad != 0f) canvas.translate(-pad, -pad)
    }

    private val drawBackdropLayer: DrawScope.() -> Unit = {
        val layer = graphicsLayer
        if (layer != null && size.width > 0f && size.height > 0f) {
            val pad = padding
            val padInt = pad.toInt()
            recordIntoLayer(
                layer = layer,
                density = requireDensity(),
                size = IntSize(
                    size.width.toInt().coerceAtLeast(1) + padInt * 2,
                    size.height.toInt().coerceAtLeast(1) + padInt * 2
                ),
                block = recordBackdropBlock
            )
            layer.topLeft = if (padInt != 0) IntOffset(-padInt, -padInt) else IntOffset.Zero
            drawLayer(layer)
        }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(IntOffset.Zero, layerBlock = layoutLayerBlock)
        }
    }

    override fun ContentDrawScope.draw() {
        if (effectScope.update(this)) {
            updateEffects()
        }
        onDrawBehind?.invoke(this)
        drawBackdropLayer()
        onDrawSurface?.invoke(this)
        drawContent()
        onDrawFront?.invoke(this)

        exportedBackdrop?.graphicsLayer?.let { exported ->
            recordIntoLayer(exported, requireDensity()) {
                onDrawBehind?.invoke(this)
                drawBackdropLayer()
                onDrawSurface?.invoke(this)
                onDrawFront?.invoke(this)
            }
        }
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            layoutCoordinates = if (backdrop.isCoordinatesDependent) coordinates else null
            exportedBackdrop?.layerCoordinates = coordinates
        }
    }

    override fun onObservedReadsChanged() {
        invalidateDrawCache()
    }

    fun invalidateDrawCache() {
        observeReads { updateEffects() }
    }

    private fun updateEffects() {
        if (!isRenderEffectSupported()) return
        effectScope.apply(effects)
        graphicsLayer?.renderEffect = effectScope.renderEffect
        padding = effectScope.padding
    }

    override fun onAttach() {
        graphicsLayer = requireGraphicsContext().createGraphicsLayer()
        observeReads { updateEffects() }
    }

    override fun onDetach() {
        graphicsLayer?.let {
            requireGraphicsContext().releaseGraphicsLayer(it)
            graphicsLayer = null
        }
        effectScope.reset()
        layoutCoordinates = null
        exportedBackdrop?.layerCoordinates = null
    }
}

private class HighlightElement(
    val shapeProvider: ShapeProvider,
    val highlight: () -> Highlight?
) : ModifierNodeElement<HighlightNode>() {
    override fun create() = HighlightNode(shapeProvider, highlight)
    override fun update(node: HighlightNode) {
        node.shapeProvider = shapeProvider
        node.highlight = highlight
        node.invalidateDraw()
    }
    override fun InspectorInfo.inspectableProperties() { name = "liquidHighlight" }
    override fun equals(other: Any?) =
        this === other || (other is HighlightElement && shapeProvider == other.shapeProvider && highlight == other.highlight)
    override fun hashCode() = 31 * shapeProvider.hashCode() + highlight.hashCode()
}

private class HighlightNode(
    var shapeProvider: ShapeProvider,
    var highlight: () -> Highlight?
) : DrawModifierNode, Modifier.Node() {
    override val shouldAutoInvalidate: Boolean = false
    private var highlightLayer: GraphicsLayer? = null
    private val paint = Paint().apply { style = PaintingStyle.Stroke }
    private var clipPath: Path? = null
    private val shaderCache = LiquidShaderCache()

    override fun ContentDrawScope.draw() {
        val h = highlight()
        if (h == null || h.width.value <= 0f || size.width <= 0f || size.height <= 0f) {
            return drawContent()
        }
        drawContent()
        val layer = highlightLayer ?: return
        val density: Density = this
        val safeSize = IntSize(ceil(size.width).toInt().coerceAtLeast(1) + 2, ceil(size.height).toInt().coerceAtLeast(1) + 2)
        val outline = shapeProvider.shape.createOutline(size, layoutDirection, density)
        val path = if (outline is Outline.Rounded) clipPath ?: Path().also { clipPath = it } else null

        paint.color = h.style.color
        paint.strokeWidth = ceil(h.width.toPx().fastCoerceAtMost(size.minDimension / 2f)) * 2f
        paint.setBlurMask(h.blurRadius.toPx())
        if (isRuntimeShaderSupported()) {
            val shader = with(h.style) { createShader(shapeProvider.shape, shaderCache) }
            paint.setRuntimeShader(shader)
        }

        layer.alpha = h.alpha
        layer.blendMode = h.style.blendMode
        recordIntoLayer(layer, density, safeSize) {
            translate(1f, 1f) {
                val canvas = drawContext.canvas
                canvas.save()
                canvas.clipShapeOutline(outline, path)
                canvas.drawOutline(outline, paint)
                canvas.restore()
            }
        }
        translate(-1f, -1f) { drawLayer(layer) }
    }

    override fun onAttach() {
        highlightLayer = requireGraphicsContext().createGraphicsLayer()
    }

    override fun onDetach() {
        highlightLayer?.let {
            requireGraphicsContext().releaseGraphicsLayer(it)
            highlightLayer = null
        }
        clipPath = null
        shaderCache.clear()
    }
}

private val ClearMaskPaint = Paint().apply { blendMode = BlendMode.Clear }

private class ShadowElement(
    val shapeProvider: ShapeProvider,
    val shadow: () -> Shadow?
) : ModifierNodeElement<ShadowNode>() {
    override fun create() = ShadowNode(shapeProvider, shadow)
    override fun update(node: ShadowNode) {
        node.shapeProvider = shapeProvider
        node.shadow = shadow
        node.invalidateDraw()
    }
    override fun InspectorInfo.inspectableProperties() { name = "liquidShadow" }
    override fun equals(other: Any?) =
        this === other || (other is ShadowElement && shapeProvider == other.shapeProvider && shadow == other.shadow)
    override fun hashCode() = 31 * shapeProvider.hashCode() + shadow.hashCode()
}

private class ShadowNode(
    var shapeProvider: ShapeProvider,
    var shadow: () -> Shadow?
) : DrawModifierNode, Modifier.Node() {
    override val shouldAutoInvalidate: Boolean = false
    private var shadowLayer: GraphicsLayer? = null
    private val paint = Paint()

    override fun ContentDrawScope.draw() {
        val s = shadow()
        if (s == null || size.width <= 0f || size.height <= 0f) return drawContent()
        val layer = shadowLayer
        if (layer != null) {
            val density: Density = this
            val radius = s.radius.toPx()
            val offsetX = s.offset.x.toPx()
            val offsetY = s.offset.y.toPx()
            val shadowSize = IntSize(
                ceil(size.width + radius * 4f + kotlin.math.abs(offsetX)).toInt().coerceAtLeast(1),
                ceil(size.height + radius * 4f + kotlin.math.abs(offsetY)).toInt().coerceAtLeast(1)
            )
            val outline = shapeProvider.shape.createOutline(size, layoutDirection, density)
            paint.color = s.color
            paint.setBlurMask(radius)

            layer.alpha = s.alpha
            layer.blendMode = s.blendMode
            recordIntoLayer(layer, density, shadowSize) {
                translate(radius * 2f + offsetX, radius * 2f + offsetY) {
                    val canvas = drawContext.canvas
                    canvas.drawOutline(outline, paint)
                    canvas.translate(-offsetX, -offsetY)
                    canvas.drawOutline(outline, ClearMaskPaint)
                    canvas.translate(offsetX, offsetY)
                }
            }
            translate(-radius * 2f, -radius * 2f) { drawLayer(layer) }
        }
        drawContent()
    }

    override fun onAttach() {
        shadowLayer = requireGraphicsContext().createGraphicsLayer().apply {
            compositingStrategy = CompositingStrategy.Offscreen
        }
    }

    override fun onDetach() {
        shadowLayer?.let {
            requireGraphicsContext().releaseGraphicsLayer(it)
            shadowLayer = null
        }
    }
}

private class InnerShadowElement(
    val shapeProvider: ShapeProvider,
    val shadow: () -> InnerShadow?
) : ModifierNodeElement<InnerShadowNode>() {
    override fun create() = InnerShadowNode(shapeProvider, shadow)
    override fun update(node: InnerShadowNode) {
        node.shapeProvider = shapeProvider
        node.shadow = shadow
        node.invalidateDraw()
    }
    override fun InspectorInfo.inspectableProperties() { name = "liquidInnerShadow" }
    override fun equals(other: Any?) =
        this === other || (other is InnerShadowElement && shapeProvider == other.shapeProvider && shadow == other.shadow)
    override fun hashCode() = 31 * shapeProvider.hashCode() + shadow.hashCode()
}

private class InnerShadowNode(
    var shapeProvider: ShapeProvider,
    var shadow: () -> InnerShadow?
) : DrawModifierNode, Modifier.Node() {
    override val shouldAutoInvalidate: Boolean = false
    private var shadowLayer: GraphicsLayer? = null
    private val paint = Paint()
    private var clipPath: Path? = null
    private var prevRadius = Float.NaN

    override fun ContentDrawScope.draw() {
        drawContent()
        if (!isRenderEffectSupported() || size.width <= 0f || size.height <= 0f) return
        val s = shadow() ?: return
        val layer = shadowLayer ?: return

        val density: Density = this
        val radius = s.radius.toPx()
        val offsetX = s.offset.x.toPx()
        val offsetY = s.offset.y.toPx()
        val outline = shapeProvider.shape.createOutline(size, layoutDirection, density)
        val path = if (outline is Outline.Rounded) clipPath ?: Path().also { clipPath = it } else null

        paint.color = s.color
        layer.alpha = s.alpha
        layer.blendMode = s.blendMode
        if (prevRadius != radius) {
            layer.renderEffect = if (radius > 0f) BlurEffect(radius, radius, TileMode.Decal) else null
            prevRadius = radius
        }
        recordIntoLayer(layer, density) {
            val canvas = drawContext.canvas
            canvas.save()
            canvas.clipShapeOutline(outline, path)
            canvas.drawOutline(outline, paint)
            canvas.translate(offsetX, offsetY)
            canvas.drawOutline(outline, ClearMaskPaint)
            canvas.translate(-offsetX, -offsetY)
            canvas.restore()
        }
        val canvas = drawContext.canvas
        canvas.save()
        canvas.clipShapeOutline(outline, path)
        drawLayer(layer)
        canvas.restore()
    }

    override fun onAttach() {
        shadowLayer = requireGraphicsContext().createGraphicsLayer().apply {
            compositingStrategy = CompositingStrategy.Offscreen
        }
    }

    override fun onDetach() {
        shadowLayer?.let {
            requireGraphicsContext().releaseGraphicsLayer(it)
            shadowLayer = null
        }
        clipPath = null
    }
}
