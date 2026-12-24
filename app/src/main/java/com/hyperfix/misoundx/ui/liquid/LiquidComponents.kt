/*
 * High-level Liquid Glass UI components inspired by Kyant0/AndroidLiquidGlass.
 *
 * Includes:
 *  - LiquidPalette: Light/Dark adaptive optical palette
 *  - LiquidMeshBackground: Luminous fluid mesh providing rich refraction depth
 *  - LiquidGlassCard: Translucent refractive glass surface with specular rim
 *  - LiquidGlassButton: Elastic capsule button with lens refraction & touch glow
 *  - LiquidGlassToggle: Draggable liquid droplet switch with spring physics
 *  - LiquidFloatingBottomTabs: Floating capsule tab bar with magnifying lens pill
 *  - LiquidFloatingSideRail: Matching floating capsule rail for wide screens
 *  - LiquidTopBar: Floating translucent header with glowing status capsule
 */
package com.hyperfix.misoundx.ui.liquid

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastCoerceAtMost
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.tanh

/** Optical color tokens tuned to match Kyant0/AndroidLiquidGlass aesthetics. */
@Immutable
data class LiquidPalette(
    val isLight: Boolean,
    val accent: Color,
    val accentSecondary: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val cardSurface: Color,
    val cardBorderTop: Color,
    val cardBorderBottom: Color,
    val divider: Color,
    val buttonIdleSurface: Color,
    val navSurface: Color,
    val navIndicatorIdle: Color,
    val toggleTrackOff: Color
) {
    companion object {
        val Light = LiquidPalette(
            isLight = true,
            accent = Color(0xFF0088FF),
            accentSecondary = Color(0xFF34C7D9),
            success = Color(0xFF34C759),
            warning = Color(0xFFFF9500),
            danger = Color(0xFFFF3B30),
            textPrimary = Color(0xFF0A1424),
            textSecondary = Color(0xFF42546C),
            textTertiary = Color(0xFF6B7F99),
            cardSurface = Color(0xFFFFFFFF).copy(alpha = if (isRuntimeShaderSupported()) 0.44f else 0.72f),
            cardBorderTop = Color.White.copy(alpha = 0.85f),
            cardBorderBottom = Color.White.copy(alpha = 0.25f),
            divider = Color(0xFF0A1424).copy(alpha = 0.08f),
            buttonIdleSurface = Color.White.copy(alpha = if (isRuntimeShaderSupported()) 0.36f else 0.62f),
            navSurface = Color(0xFFFAFAFA).copy(alpha = if (isRuntimeShaderSupported()) 0.46f else 0.78f),
            navIndicatorIdle = Color.Black.copy(alpha = 0.09f),
            toggleTrackOff = Color(0xFF787878).copy(alpha = 0.22f)
        )

        val Dark = LiquidPalette(
            isLight = false,
            accent = Color(0xFF0A91FF),
            accentSecondary = Color(0xFF32D7E5),
            success = Color(0xFF30D158),
            warning = Color(0xFFFF9F0A),
            danger = Color(0xFFFF453A),
            textPrimary = Color(0xFFF3F7FF),
            textSecondary = Color(0xFFA9B8CE),
            textTertiary = Color(0xFF71839D),
            cardSurface = Color(0xFF131C2D).copy(alpha = if (isRuntimeShaderSupported()) 0.44f else 0.72f),
            cardBorderTop = Color.White.copy(alpha = 0.28f),
            cardBorderBottom = Color.White.copy(alpha = 0.06f),
            divider = Color.White.copy(alpha = 0.10f),
            buttonIdleSurface = Color.White.copy(alpha = if (isRuntimeShaderSupported()) 0.10f else 0.16f),
            navSurface = Color(0xFF121A28).copy(alpha = if (isRuntimeShaderSupported()) 0.48f else 0.80f),
            navIndicatorIdle = Color.White.copy(alpha = 0.14f),
            toggleTrackOff = Color(0xFF787880).copy(alpha = 0.38f)
        )
    }
}

val LocalLiquidBackdrop = staticCompositionLocalOf<Backdrop> {
    error("LocalLiquidBackdrop not provided")
}

val LocalLiquidPalette = compositionLocalOf { LiquidPalette.Light }

private val LocalLiquidTabScale = staticCompositionLocalOf { { 1f } }

/**
 * Luminous fluid mesh canvas behind all Liquid Glass surfaces.
 * Provides crisp cyan / azure / teal light gradients inspired by the
 * AndroidLiquidGlass catalog demo so glass refraction & dispersion visibly pop.
 */
@Composable
fun LiquidMeshBackground(
    modifier: Modifier = Modifier,
    dark: Boolean = isSystemInDarkTheme()
) {
    val transition = rememberInfiniteTransition(label = "liquidMesh")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 22_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "meshPhase"
    )
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9_000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "meshPulse"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        // Base atmospheric gradient
        if (dark) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF040914),
                        Color(0xFF071326),
                        Color(0xFF061B2B),
                        Color(0xFF040812)
                    )
                )
            )
        } else {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFE7F2FC),
                        Color(0xFFD5EEFA),
                        Color(0xFFC2ECEA),
                        Color(0xFFEAF3FD)
                    )
                )
            )
        }

        // Top-right deep sapphire orb (strong edge contrast for glass refraction)
        val orb1Center = Offset(
            x = w * (0.86f + 0.06f * cos(phase)),
            y = h * (0.14f + 0.04f * sin(phase))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = if (dark) {
                    listOf(
                        Color(0xFF0E68F5).copy(alpha = 0.72f),
                        Color(0xFF0945B5).copy(alpha = 0.36f),
                        Color.Transparent
                    )
                } else {
                    listOf(
                        Color(0xFF0A6CE8).copy(alpha = 0.85f),
                        Color(0xFF2196F3).copy(alpha = 0.42f),
                        Color.Transparent
                    )
                },
                center = orb1Center,
                radius = w * (0.72f + 0.06f * pulse)
            ),
            radius = w * (0.72f + 0.06f * pulse),
            center = orb1Center
        )

        // Mid-left turquoise / aqua wave orb
        val orb2Center = Offset(
            x = w * (0.12f + 0.05f * sin(phase + 1.2f)),
            y = h * (0.56f + 0.05f * cos(phase + 0.7f))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = if (dark) {
                    listOf(
                        Color(0xFF089E9B).copy(alpha = 0.56f),
                        Color(0xFF0B5F7A).copy(alpha = 0.28f),
                        Color.Transparent
                    )
                } else {
                    listOf(
                        Color(0xFF42D3C5).copy(alpha = 0.76f),
                        Color(0xFF7DE2E0).copy(alpha = 0.36f),
                        Color.Transparent
                    )
                },
                center = orb2Center,
                radius = w * 0.76f
            ),
            radius = w * 0.76f,
            center = orb2Center
        )

        // Bottom-right luminous indigo / azure ribbon orb
        val orb3Center = Offset(
            x = w * (0.82f + 0.05f * cos(phase + 2.4f)),
            y = h * (0.84f + 0.04f * sin(phase + 1.9f))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = if (dark) {
                    listOf(
                        Color(0xFF3E4CFF).copy(alpha = 0.55f),
                        Color(0xFF1935A8).copy(alpha = 0.26f),
                        Color.Transparent
                    )
                } else {
                    listOf(
                        Color(0xFF1477FF).copy(alpha = 0.62f),
                        Color(0xFF60B2FF).copy(alpha = 0.30f),
                        Color.Transparent
                    )
                },
                center = orb3Center,
                radius = w * 0.68f
            ),
            radius = w * 0.68f,
            center = orb3Center
        )

        // Soft pearl / cyan specular highlight arc across upper-left
        val orb4Center = Offset(
            x = w * (0.24f + 0.04f * cos(phase * 0.8f + 3.1f)),
            y = h * (0.24f + 0.03f * sin(phase * 0.8f + 2.2f))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = if (dark) {
                    listOf(
                        Color(0xFF38BDF8).copy(alpha = 0.24f),
                        Color.Transparent
                    )
                } else {
                    listOf(
                        Color.White.copy(alpha = 0.86f),
                        Color(0xFFE0F7FA).copy(alpha = 0.34f),
                        Color.Transparent
                    )
                },
                center = orb4Center,
                radius = w * 0.58f
            ),
            radius = w * 0.58f,
            center = orb4Center
        )

        // Subtle sweeping liquid wave band to heighten lens refraction clarity
        val waveCenter = Offset(
            x = w * (0.52f + 0.06f * sin(phase + 0.5f)),
            y = h * (0.38f + 0.04f * cos(phase + 1.4f))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = if (dark) {
                    listOf(
                        Color(0xFF00C2FF).copy(alpha = 0.16f),
                        Color.Transparent
                    )
                } else {
                    listOf(
                        Color(0xFF00B4D8).copy(alpha = 0.28f),
                        Color.Transparent
                    )
                },
                center = waveCenter,
                radius = w * 0.52f
            ),
            radius = w * 0.52f,
            center = waveCenter
        )
    }
}

/**
 * Translucent refractive Liquid Glass card.
 * Uses real AGSL SDF refraction on API 33+, RenderEffect blur on API 31-32,
 * and specular hairline rim lighting across all API levels.
 */
@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    backdrop: Backdrop = LocalLiquidBackdrop.current,
    cornerRadius: Dp = 26.dp,
    tint: Color = Color.Unspecified,
    contentPadding: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalLiquidPalette.current
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val surfaceColor = if (tint.isSpecified) tint else palette.cardSurface
    val rimBrush = remember(palette.cardBorderTop, palette.cardBorderBottom) {
        Brush.linearGradient(
            colors = listOf(palette.cardBorderTop, palette.cardBorderBottom, palette.cardBorderTop.copy(alpha = 0.45f))
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    vibrancy()
                    blur(16.dp.toPx())
                    lens(14.dp.toPx(), 24.dp.toPx(), depthEffect = false)
                },
                highlight = {
                    Highlight(
                        width = 0.75.dp,
                        blurRadius = 0.5.dp,
                        alpha = if (palette.isLight) 0.9f else 0.55f,
                        style = HighlightStyle.Default
                    )
                },
                shadow = {
                    Shadow(
                        radius = 22.dp,
                        color = Color.Black.copy(alpha = if (palette.isLight) 0.09f else 0.30f)
                    )
                },
                onDrawSurface = { drawRect(surfaceColor) }
            )
            .border(0.75.dp, rimBrush, shape)
            .padding(contentPadding),
        content = content
    )
}

/**
 * Interactive pressable Liquid Glass card (used on About action cards).
 */
@Composable
fun LiquidGlassActionCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop = LocalLiquidBackdrop.current,
    cornerRadius: Dp = 24.dp,
    content: @Composable RowScope.() -> Unit
) {
    val palette = LocalLiquidPalette.current
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val animationScope = rememberCoroutineScope()
    val interactiveHighlight = remember(animationScope) { InteractiveHighlight(animationScope) }
    val rimBrush = remember(palette.cardBorderTop, palette.cardBorderBottom) {
        Brush.linearGradient(
            colors = listOf(palette.cardBorderTop, palette.cardBorderBottom, palette.cardBorderTop.copy(alpha = 0.45f))
        )
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    vibrancy()
                    blur(14.dp.toPx())
                    lens(12.dp.toPx(), 22.dp.toPx())
                },
                highlight = {
                    Highlight(
                        width = 0.75.dp,
                        alpha = if (palette.isLight) 0.9f else 0.55f,
                        style = HighlightStyle.Default
                    )
                },
                shadow = {
                    Shadow(
                        radius = 18.dp,
                        color = Color.Black.copy(alpha = if (palette.isLight) 0.08f else 0.28f)
                    )
                },
                layerBlock = {
                    val progress = interactiveHighlight.pressProgress
                    val s = lerp(1f, 1.025f, progress)
                    scaleX = s
                    scaleY = s
                },
                onDrawSurface = { drawRect(palette.cardSurface) }
            )
            .border(0.75.dp, rimBrush, shape)
            .clickable(
                interactionSource = null,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .then(interactiveHighlight.modifier)
            .then(interactiveHighlight.gestureModifier)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/**
 * Glossy Liquid Glass capsule button replicating Kyant0/AndroidLiquidGlass LiquidButton:
 * vibrancy + lens refraction + touch-following radial glow + elastic press/drag physics.
 */
@Composable
fun LiquidGlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop = LocalLiquidBackdrop.current,
    enabled: Boolean = true,
    isInteractive: Boolean = true,
    height: Dp = 48.dp,
    horizontalPadding: Dp = 14.dp,
    tint: Color = Color.Unspecified,
    surfaceColor: Color = Color.Unspecified,
    content: @Composable RowScope.() -> Unit
) {
    val palette = LocalLiquidPalette.current
    val animationScope = rememberCoroutineScope()
    val interactive = isInteractive && enabled
    val interactiveHighlight = remember(animationScope) { InteractiveHighlight(animationScope) }
    val shape = remember { RoundedCornerShape(percent = 50) }

    val borderColor = if (tint.isSpecified) {
        Color.White.copy(alpha = if (palette.isLight) 0.48f else 0.34f)
    } else {
        Color.White.copy(alpha = if (palette.isLight) 0.68f else 0.22f)
    }

    Row(
        modifier = modifier
            .graphicsLayer { alpha = if (enabled) 1f else 0.46f }
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    vibrancy()
                    blur(2.dp.toPx())
                    lens(10.dp.toPx(), 20.dp.toPx())
                },
                highlight = {
                    Highlight(
                        width = 0.6.dp,
                        blurRadius = 0.4.dp,
                        alpha = if (tint.isSpecified) 0.72f else 0.55f,
                        style = HighlightStyle.Default
                    )
                },
                shadow = {
                    Shadow(
                        radius = if (tint.isSpecified) 14.dp else 10.dp,
                        color = if (tint.isSpecified) {
                            tint.copy(alpha = 0.32f)
                        } else {
                            Color.Black.copy(alpha = if (palette.isLight) 0.06f else 0.20f)
                        }
                    )
                },
                layerBlock = if (interactive) {
                    {
                        val width = size.width
                        val h = size.height.coerceAtLeast(1f)
                        val progress = interactiveHighlight.pressProgress
                        val scale = lerp(1f, 1f + 4.dp.toPx() / h, progress)
                        val maxOffset = size.minDimension.coerceAtLeast(1f)
                        val offset = interactiveHighlight.offset
                        translationX = maxOffset * tanh(0.05f * offset.x / maxOffset)
                        translationY = maxOffset * tanh(0.05f * offset.y / maxOffset)
                        val maxDragScale = 4.dp.toPx() / h
                        val offsetAngle = atan2(offset.y, offset.x)
                        scaleX = scale + maxDragScale *
                            abs(cos(offsetAngle) * offset.x / size.maxDimension.coerceAtLeast(1f)) *
                            (width / h).fastCoerceAtMost(1f)
                        scaleY = scale + maxDragScale *
                            abs(sin(offsetAngle) * offset.y / size.maxDimension.coerceAtLeast(1f)) *
                            (h / width.coerceAtLeast(1f)).fastCoerceAtMost(1f)
                    }
                } else {
                    null
                },
                onDrawSurface = {
                    if (tint.isSpecified) {
                        drawRect(tint, blendMode = BlendMode.Hue)
                        drawRect(tint.copy(alpha = 0.78f))
                    }
                    if (surfaceColor.isSpecified) {
                        drawRect(surfaceColor)
                    }
                }
            )
            .border(0.6.dp, borderColor, shape)
            .clickable(
                enabled = enabled,
                interactionSource = null,
                indication = if (interactive) null else LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
            .then(
                if (interactive) {
                    Modifier
                        .then(interactiveHighlight.modifier)
                        .then(interactiveHighlight.gestureModifier)
                } else {
                    Modifier
                }
            )
            .height(height)
            .padding(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/**
 * Authentic Liquid Glass draggable toggle switch with refractive liquid droplet thumb.
 * Faithfully reproduces Kyant0/AndroidLiquidGlass LiquidToggle physics.
 */
@Composable
fun LiquidGlassToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop = LocalLiquidBackdrop.current
) {
    val palette = LocalLiquidPalette.current
    val accentColor = palette.success
    val trackColor = palette.toggleTrackOff
    val capsule = remember { RoundedCornerShape(percent = 50) }

    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val dragWidth = with(density) { 20.dp.toPx() }
    val animationScope = rememberCoroutineScope()
    var didDrag by remember { mutableStateOf(false) }
    var fraction by remember { mutableFloatStateOf(if (checked) 1f else 0f) }

    val latestChecked by rememberUpdatedState(checked)
    val latestOnCheckedChange by rememberUpdatedState(onCheckedChange)
    val dampedDrag = remember(animationScope) {
        DampedDragAnimation(
            animationScope = animationScope,
            initialValue = fraction,
            valueRange = 0f..1f,
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 1.48f,
            onDragStarted = {},
            onDragStopped = {
                if (didDrag) {
                    val next = targetValue >= 0.5f
                    fraction = if (next) 1f else 0f
                    latestOnCheckedChange(next)
                    didDrag = false
                } else {
                    val next = !latestChecked
                    fraction = if (next) 1f else 0f
                    latestOnCheckedChange(next)
                }
            },
            onDrag = { _, dragAmount ->
                if (!didDrag) {
                    didDrag = dragAmount.x != 0f
                }
                val delta = dragAmount.x / dragWidth
                fraction = (if (isLtr) fraction + delta else fraction - delta).fastCoerceIn(0f, 1f)
            }
        )
    }

    LaunchedEffect(dampedDrag) {
        snapshotFlow { fraction }.collectLatest { dampedDrag.updateValue(it) }
    }
    LaunchedEffect(checked) {
        val target = if (checked) 1f else 0f
        if (abs(target - fraction) > 0.001f) {
            fraction = target
            dampedDrag.animateToValue(target)
        }
    }

    val trackBackdrop = rememberLayerBackdrop()

    Box(
        modifier = modifier.clickable(
            interactionSource = null,
            indication = null,
            role = Role.Switch
        ) {
            val next = !checked
            fraction = if (next) 1f else 0f
            dampedDrag.animateToValue(fraction)
            onCheckedChange(next)
        },
        contentAlignment = Alignment.CenterStart
    ) {
        // Track
        Box(
            Modifier
                .layerBackdrop(trackBackdrop)
                .clip(capsule)
                .drawBehind {
                    drawRect(lerp(trackColor, accentColor, dampedDrag.value))
                }
                .size(62.dp, 28.dp)
        )

        // Liquid lens thumb
        Box(
            Modifier
                .graphicsLayer {
                    val pad = 2.dp.toPx()
                    translationX = if (isLtr) {
                        lerp(pad, pad + dragWidth, dampedDrag.value)
                    } else {
                        lerp(-pad, -(pad + dragWidth), dampedDrag.value)
                    }
                }
                .semantics { role = Role.Switch }
                .then(dampedDrag.modifier)
                .drawBackdrop(
                    backdrop = rememberCombinedBackdrop(
                        backdrop,
                        rememberWrappedBackdrop(trackBackdrop) { draw ->
                            val progress = dampedDrag.pressProgress
                            scale(
                                scaleX = lerp(2f / 3f, 0.75f, progress),
                                scaleY = lerp(0f, 0.75f, progress)
                            ) {
                                draw()
                            }
                        }
                    ),
                    shape = { capsule },
                    effects = {
                        val progress = dampedDrag.pressProgress
                        blur(8.dp.toPx() * (1f - progress))
                        lens(
                            refractionHeight = 5.dp.toPx() * progress,
                            refractionAmount = 10.dp.toPx() * progress,
                            chromaticAberration = true
                        )
                    },
                    highlight = {
                        val progress = dampedDrag.pressProgress
                        Highlight.Ambient.copy(
                            width = Highlight.Ambient.width / 1.5f,
                            blurRadius = Highlight.Ambient.blurRadius / 1.5f,
                            alpha = progress
                        )
                    },
                    shadow = {
                        Shadow(
                            radius = 5.dp,
                            color = Color.Black.copy(alpha = 0.14f)
                        )
                    },
                    innerShadow = {
                        val progress = dampedDrag.pressProgress
                        InnerShadow(
                            radius = 4.dp * progress,
                            alpha = progress
                        )
                    },
                    layerBlock = {
                        scaleX = dampedDrag.scaleX
                        scaleY = dampedDrag.scaleY
                        val v = dampedDrag.velocity / 50f
                        scaleX /= 1f - (v * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                        scaleY *= 1f - (v * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                    },
                    onDrawSurface = {
                        val progress = dampedDrag.pressProgress
                        drawRect(Color.White.copy(alpha = 1f - progress * 0.92f))
                    }
                )
                .size(38.dp, 24.dp)
        )
    }
}

/**
 * Floating translucent capsule header with glowing live status pill.
 */
@Composable
fun LiquidTopBar(
    title: String,
    statusText: String,
    dotColor: Color,
    modifier: Modifier = Modifier,
    backdrop: Backdrop = LocalLiquidBackdrop.current
) {
    val palette = LocalLiquidPalette.current
    val pillShape = remember { RoundedCornerShape(percent = 50) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        AnimatedContent(
            targetState = title,
            transitionSpec = {
                (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 5 }) togetherWith
                    (fadeOut(tween(140)) + slideOutVertically(tween(140)) { -it / 5 })
            },
            modifier = Modifier.weight(1f, fill = false),
            label = "liquidTopBarTitle"
        ) { animatedTitle ->
            Text(
                text = animatedTitle,
                color = palette.textPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (statusText.isNotEmpty()) {
            Spacer(Modifier.width(10.dp))
            Row(
                modifier = Modifier
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { pillShape },
                        effects = {
                            vibrancy()
                            blur(10.dp.toPx())
                            lens(6.dp.toPx(), 12.dp.toPx())
                        },
                        highlight = {
                            Highlight(
                                width = 0.6.dp,
                                alpha = if (palette.isLight) 0.85f else 0.50f
                            )
                        },
                        shadow = {
                            Shadow(
                                radius = 12.dp,
                                color = Color.Black.copy(alpha = if (palette.isLight) 0.08f else 0.24f)
                            )
                        },
                        onDrawSurface = { drawRect(palette.cardSurface) }
                    )
                    .border(
                        0.6.dp,
                        Color.White.copy(alpha = if (palette.isLight) 0.72f else 0.22f),
                        pillShape
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Text(
                    text = statusText,
                    color = palette.textPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Floating draggable capsule bottom tab bar modeled after Kyant0/AndroidLiquidGlass LiquidBottomTabs.
 * Features a real magnifying glass lens pill that refracts the tinted icons underneath!
 */
@Composable
fun LiquidFloatingBottomTabs(
    selectedTabIndex: () -> Int,
    onTabSelected: (Int) -> Unit,
    labels: List<String>,
    icons: List<ImageVector>,
    modifier: Modifier = Modifier,
    backdrop: Backdrop = LocalLiquidBackdrop.current
) {
    val palette = LocalLiquidPalette.current
    val tabsCount = labels.size
    val capsule = remember { RoundedCornerShape(percent = 50) }
    val tabsBackdrop = rememberLayerBackdrop()

    val tabContent: @Composable RowScope.(Color) -> Unit = { contentTint ->
        val tabScale = LocalLiquidTabScale.current
        labels.forEachIndexed { index, label ->
            Column(
                modifier = Modifier
                    .clip(capsule)
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        role = Role.Tab
                    ) { onTabSelected(index) }
                    .fillMaxHeight()
                    .weight(1f)
                    .graphicsLayer {
                        val s = tabScale()
                        scaleX = s
                        scaleY = s
                    },
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = icons[index],
                    contentDescription = label,
                    tint = contentTint,
                    modifier = Modifier.size(21.dp)
                )
                Text(
                    text = label,
                    color = contentTint,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        val density = LocalDensity.current
        val maxWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val tabWidth = with(density) { (maxWidthPx - 8.dp.toPx()) / tabsCount }

        val offsetAnimation = remember { Animatable(0f) }
        val panelOffset by remember(density, maxWidthPx) {
            derivedStateOf {
                val frac = (offsetAnimation.value / maxWidthPx).fastCoerceIn(-1f, 1f)
                with(density) { 4.dp.toPx() * frac.sign * EaseOut.transform(abs(frac)) }
            }
        }

        val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
        val animationScope = rememberCoroutineScope()
        var currentIndex by remember { mutableIntStateOf(selectedTabIndex()) }

        val dampedDrag = remember(animationScope, tabWidth, tabsCount) {
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = selectedTabIndex().toFloat(),
                valueRange = 0f..(tabsCount - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 76f / 56f,
                onDragStarted = {},
                onDragStopped = {
                    val target = targetValue.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                    currentIndex = target
                    animateToValue(target.toFloat())
                    animationScope.launch {
                        offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f))
                    }
                },
                onDrag = { _, dragAmount ->
                    val delta = (dragAmount.x / tabWidth.coerceAtLeast(1f)) * if (isLtr) 1f else -1f
                    updateValue((targetValue + delta).fastCoerceIn(0f, (tabsCount - 1).toFloat()))
                    animationScope.launch {
                        offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                    }
                }
            )
        }

        LaunchedEffect(selectedTabIndex) {
            snapshotFlow { selectedTabIndex() }.collectLatest { currentIndex = it }
        }
        LaunchedEffect(dampedDrag) {
            snapshotFlow { currentIndex }.drop(1).collectLatest { index ->
                dampedDrag.animateToValue(index.toFloat())
                onTabSelected(index)
            }
        }

        val interactiveHighlight = remember(animationScope) {
            InteractiveHighlight(
                animationScope = animationScope,
                position = { s, _ ->
                    Offset(
                        x = if (isLtr) (dampedDrag.value + 0.5f) * tabWidth + panelOffset
                        else s.width - (dampedDrag.value + 0.5f) * tabWidth + panelOffset,
                        y = s.height / 2f
                    )
                }
            )
        }

        // Base glass capsule bar (unselected icons)
        Row(
            modifier = Modifier
                .graphicsLayer { translationX = panelOffset }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { capsule },
                    effects = {
                        vibrancy()
                        blur(10.dp.toPx())
                        lens(22.dp.toPx(), 24.dp.toPx())
                    },
                    highlight = {
                        Highlight(
                            width = 0.75.dp,
                            alpha = if (palette.isLight) 0.92f else 0.58f
                        )
                    },
                    shadow = {
                        Shadow(
                            radius = 24.dp,
                            color = Color.Black.copy(alpha = if (palette.isLight) 0.14f else 0.42f)
                        )
                    },
                    layerBlock = {
                        val p = dampedDrag.pressProgress
                        val s = lerp(1f, 1f + 12.dp.toPx() / size.width.coerceAtLeast(1f), p)
                        scaleX = s
                        scaleY = s
                    },
                    onDrawSurface = { drawRect(palette.navSurface) }
                )
                .border(
                    0.75.dp,
                    Color.White.copy(alpha = if (palette.isLight) 0.78f else 0.24f),
                    capsule
                )
                .then(interactiveHighlight.modifier)
                .height(64.dp)
                .fillMaxWidth()
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabContent(palette.textPrimary.copy(alpha = 0.80f))
        }

        // Hidden tinted layer captured into tabsBackdrop so the lens pill refracts accented icons
        CompositionLocalProvider(
            LocalLiquidTabScale provides { lerp(1f, 1.18f, dampedDrag.pressProgress) }
        ) {
            Row(
                modifier = Modifier
                    .clearAndSetSemantics {}
                    .alpha(0f)
                    .layerBackdrop(tabsBackdrop)
                    .graphicsLayer { translationX = panelOffset }
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { capsule },
                        effects = {
                            val p = dampedDrag.pressProgress
                            vibrancy()
                            blur(8.dp.toPx())
                            lens(22.dp.toPx() * p, 22.dp.toPx() * p)
                        },
                        highlight = { Highlight.Default.copy(alpha = dampedDrag.pressProgress) },
                        shadow = null,
                        onDrawSurface = { drawRect(palette.navSurface) }
                    )
                    .then(interactiveHighlight.modifier)
                    .height(56.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
                    .graphicsLayer(colorFilter = ColorFilter.tint(palette.accent)),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tabContent(palette.accent)
            }
        }

        // Draggable magnifying glass indicator pill
        Box(
            modifier = Modifier
                .padding(horizontal = 4.dp)
                .graphicsLayer {
                    translationX = if (isLtr) {
                        dampedDrag.value * tabWidth + panelOffset
                    } else {
                        size.width - (dampedDrag.value + 1f) * tabWidth + panelOffset
                    }
                }
                .then(interactiveHighlight.gestureModifier)
                .then(dampedDrag.modifier)
                .drawBackdrop(
                    backdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop),
                    shape = { capsule },
                    effects = {
                        val p = dampedDrag.pressProgress
                        lens(
                            refractionHeight = 10.dp.toPx() * p,
                            refractionAmount = 14.dp.toPx() * p,
                            chromaticAberration = true
                        )
                    },
                    highlight = { Highlight.Default.copy(alpha = dampedDrag.pressProgress) },
                    shadow = { Shadow(alpha = dampedDrag.pressProgress) },
                    innerShadow = {
                        val p = dampedDrag.pressProgress
                        InnerShadow(radius = 8.dp * p, alpha = p)
                    },
                    layerBlock = {
                        scaleX = dampedDrag.scaleX
                        scaleY = dampedDrag.scaleY
                        val v = dampedDrag.velocity / 10f
                        scaleX /= 1f - (v * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                        scaleY *= 1f - (v * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                    },
                    onDrawSurface = {
                        val p = dampedDrag.pressProgress
                        drawRect(palette.navIndicatorIdle, alpha = 1f - p)
                        drawRect(Color.Black.copy(alpha = 0.03f * p))
                    }
                )
                .height(56.dp)
                .fillMaxWidth(1f / tabsCount)
        )
    }
}

/**
 * Vertical floating capsule side rail for wide screens (>= 600dp).
 *
 * Uses the same liquid transition language as [LiquidFloatingBottomTabs]:
 *  - spring-damped indicator pill that can be dragged vertically and snaps to the nearest tab
 *  - press feedback (scale / lens refraction / highlight / shadow / inner shadow) driven by pressProgress
 *  - hidden accent-tinted layer captured into a backdrop so the lens pill refracts accented icons
 *  - InteractiveHighlight touch glow following the pointer
 */
@Composable
fun LiquidFloatingSideRail(
    selectedTabIndex: () -> Int,
    onTabSelected: (Int) -> Unit,
    labels: List<String>,
    icons: List<ImageVector>,
    modifier: Modifier = Modifier,
    backdrop: Backdrop = LocalLiquidBackdrop.current
) {
    val palette = LocalLiquidPalette.current
    val tabsCount = labels.size
    val railShape = remember { RoundedCornerShape(32.dp) }
    val pillShape = remember { RoundedCornerShape(percent = 50) }
    val tabsBackdrop = rememberLayerBackdrop()

    val itemHeight = 62.dp
    val itemSpacing = 6.dp
    val railPaddingH = 8.dp
    val railPaddingV = 10.dp
    val railWidth = 92.dp
    val density = LocalDensity.current
    val itemStepPx = with(density) { (itemHeight + itemSpacing).toPx() }
    val topPaddingPx = with(density) { railPaddingV.toPx() }

    val railContent: @Composable ColumnScope.(Color) -> Unit = { contentTint ->
        val tabScale = LocalLiquidTabScale.current
        labels.forEachIndexed { index, label ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(itemHeight)
                    .clip(pillShape)
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        role = Role.Tab
                    ) { onTabSelected(index) }
                    .graphicsLayer {
                        val s = tabScale()
                        scaleX = s
                        scaleY = s
                    },
                verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = icons[index],
                    contentDescription = label,
                    tint = contentTint,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = label,
                    color = contentTint,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }

    Box(modifier = modifier.width(railWidth)) {
        val animationScope = rememberCoroutineScope()
        var currentIndex by remember { mutableIntStateOf(selectedTabIndex()) }
        val offsetAnimation = remember { Animatable(0f) }
        val panelOffset by remember(density, itemStepPx) {
            derivedStateOf {
                val frac = (offsetAnimation.value / itemStepPx.coerceAtLeast(1f)).fastCoerceIn(-1f, 1f)
                with(density) { 4.dp.toPx() * frac.sign * EaseOut.transform(abs(frac)) }
            }
        }
        val dampedDrag = remember(animationScope, itemStepPx, tabsCount) {
            DampedDragAnimation(
                animationScope = animationScope,
                initialValue = selectedTabIndex().toFloat(),
                valueRange = 0f..(tabsCount - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = 76f / 56f,
                onDragStarted = {},
                onDragStopped = {
                    val target = targetValue.fastRoundToInt().fastCoerceIn(0, tabsCount - 1)
                    currentIndex = target
                    animateToValue(target.toFloat())
                    animationScope.launch {
                        offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f))
                    }
                },
                onDrag = { _, dragAmount ->
                    val delta = dragAmount.y / itemStepPx.coerceAtLeast(1f)
                    updateValue((targetValue + delta).fastCoerceIn(0f, (tabsCount - 1).toFloat()))
                    animationScope.launch {
                        offsetAnimation.snapTo(offsetAnimation.value + dragAmount.y)
                    }
                }
            )
        }
        LaunchedEffect(selectedTabIndex) {
            snapshotFlow { selectedTabIndex() }.collectLatest { currentIndex = it }
        }
        LaunchedEffect(dampedDrag) {
            snapshotFlow { currentIndex }.drop(1).collectLatest { index ->
                dampedDrag.animateToValue(index.toFloat())
                onTabSelected(index)
            }
        }

        val interactiveHighlight = remember(animationScope, itemStepPx) {
            InteractiveHighlight(
                animationScope = animationScope,
                position = { s, _ ->
                    Offset(
                        x = s.width / 2f,
                        y = topPaddingPx + (dampedDrag.value + 0.5f) * itemStepPx + panelOffset
                    )
                }
            )
        }

        // Base glass rail (unselected icons)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationY = panelOffset }
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = { railShape },
                    effects = {
                        vibrancy()
                        blur(12.dp.toPx())
                        lens(16.dp.toPx(), 20.dp.toPx())
                    },
                    highlight = {
                        Highlight(width = 0.75.dp, alpha = if (palette.isLight) 0.9f else 0.55f)
                    },
                    shadow = {
                        Shadow(
                            radius = 20.dp,
                            color = Color.Black.copy(alpha = if (palette.isLight) 0.12f else 0.36f)
                        )
                    },
                    layerBlock = {
                        val p = dampedDrag.pressProgress
                        val s = lerp(1f, 1f + 12.dp.toPx() / size.width.coerceAtLeast(1f), p)
                        scaleX = s
                        scaleY = s
                    },
                    onDrawSurface = { drawRect(palette.navSurface) }
                )
                .border(0.75.dp, Color.White.copy(alpha = if (palette.isLight) 0.72f else 0.22f), railShape)
                .then(interactiveHighlight.modifier)
                .padding(horizontal = railPaddingH, vertical = railPaddingV),
            verticalArrangement = Arrangement.spacedBy(itemSpacing),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            railContent(palette.textPrimary.copy(alpha = 0.72f))
        }

        // Hidden accent-tinted layer captured into tabsBackdrop so the lens pill refracts accented icons
        CompositionLocalProvider(
            LocalLiquidTabScale provides { lerp(1f, 1.18f, dampedDrag.pressProgress) }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics {}
                    .alpha(0f)
                    .layerBackdrop(tabsBackdrop)
                    .graphicsLayer { translationY = panelOffset }
                    .drawBackdrop(
                        backdrop = backdrop,
                        shape = { railShape },
                        effects = {
                            val p = dampedDrag.pressProgress
                            vibrancy()
                            blur(8.dp.toPx())
                            lens(16.dp.toPx() * p, 16.dp.toPx() * p)
                        },
                        highlight = { Highlight.Default.copy(alpha = dampedDrag.pressProgress) },
                        shadow = null,
                        onDrawSurface = { drawRect(palette.navSurface) }
                    )
                    .then(interactiveHighlight.modifier)
                    .padding(horizontal = railPaddingH, vertical = railPaddingV)
                    .graphicsLayer(colorFilter = ColorFilter.tint(palette.accent)),
                verticalArrangement = Arrangement.spacedBy(itemSpacing),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                railContent(palette.accent)
            }
        }

        // Draggable magnifying glass indicator pill (vertical)
        Box(
            modifier = Modifier
                .padding(horizontal = railPaddingH)
                .graphicsLayer {
                    translationY = topPaddingPx + dampedDrag.value * itemStepPx + panelOffset
                }
                .then(interactiveHighlight.gestureModifier)
                .then(dampedDrag.modifier)
                .drawBackdrop(
                    backdrop = rememberCombinedBackdrop(backdrop, tabsBackdrop),
                    shape = { pillShape },
                    effects = {
                        val p = dampedDrag.pressProgress
                        lens(
                            refractionHeight = 10.dp.toPx() * p,
                            refractionAmount = 14.dp.toPx() * p,
                            chromaticAberration = true
                        )
                    },
                    highlight = { Highlight.Default.copy(alpha = dampedDrag.pressProgress) },
                    shadow = { Shadow(alpha = dampedDrag.pressProgress) },
                    innerShadow = {
                        val p = dampedDrag.pressProgress
                        InnerShadow(radius = 8.dp * p, alpha = p)
                    },
                    layerBlock = {
                        scaleX = dampedDrag.scaleX
                        scaleY = dampedDrag.scaleY
                        val v = dampedDrag.velocity / 10f
                        scaleY /= 1f - (v * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                        scaleX *= 1f - (v * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                    },
                    onDrawSurface = {
                        val p = dampedDrag.pressProgress
                        drawRect(palette.navIndicatorIdle, alpha = 1f - p)
                        drawRect(Color.Black.copy(alpha = 0.03f * p))
                    }
                )
                .height(itemHeight)
                .fillMaxWidth()
        )
    }
}

/** Tiny frosted pill badge used for active/current device labels and version tags. */
@Composable
fun LiquidBadge(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(color.copy(alpha = 0.16f))
            .border(0.6.dp, color.copy(alpha = 0.35f), RoundedCornerShape(percent = 50))
            .padding(horizontal = 9.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}
