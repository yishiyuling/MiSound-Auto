package com.hyperfix.misoundx.ui.liquid

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Crisp SF-style custom vector glyphs (zero extra icon dependencies). */
object LiquidIcons {

    val Home: ImageVector by lazy {
        ImageVector.Builder("LiquidHome", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.EvenOdd
            ) {
                moveTo(11.3f, 2.55f)
                curveTo(11.7f, 2.22f, 12.3f, 2.22f, 12.7f, 2.55f)
                lineTo(20.7f, 9.22f)
                curveTo(20.9f, 9.39f, 21f, 9.63f, 21f, 9.88f)
                verticalLineTo(19.2f)
                curveTo(21f, 20.19f, 20.19f, 21f, 19.2f, 21f)
                horizontalLineTo(14.5f)
                verticalLineTo(15.2f)
                curveTo(14.5f, 14.26f, 13.74f, 13.5f, 12.8f, 13.5f)
                horizontalLineTo(11.2f)
                curveTo(10.26f, 13.5f, 9.5f, 14.26f, 9.5f, 15.2f)
                verticalLineTo(21f)
                horizontalLineTo(4.8f)
                curveTo(3.81f, 21f, 3f, 20.19f, 3f, 19.2f)
                verticalLineTo(9.88f)
                curveTo(3f, 9.63f, 3.1f, 9.39f, 3.3f, 9.22f)
                close()
            }
        }.build()
    }

    val Settings: ImageVector by lazy {
        ImageVector.Builder("LiquidSettings", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(4f, 7f)
                horizontalLineTo(9f)
                moveTo(15f, 7f)
                horizontalLineTo(20f)
                moveTo(4f, 12f)
                horizontalLineTo(13f)
                moveTo(19f, 12f)
                horizontalLineTo(20f)
                moveTo(4f, 17f)
                horizontalLineTo(6f)
                moveTo(12f, 17f)
                horizontalLineTo(20f)
            }
            path(
                fill = SolidColor(Color.Black)
            ) {
                // Top knob at (12, 7)
                moveTo(12f, 4.5f)
                arcToRelative(2.5f, 2.5f, 0f, true, true, 0f, 5f)
                arcToRelative(2.5f, 2.5f, 0f, true, true, 0f, -5f)
                close()
                // Middle knob at (16, 12)
                moveTo(16f, 9.5f)
                arcToRelative(2.5f, 2.5f, 0f, true, true, 0f, 5f)
                arcToRelative(2.5f, 2.5f, 0f, true, true, 0f, -5f)
                close()
                // Bottom knob at (9, 17)
                moveTo(9f, 14.5f)
                arcToRelative(2.5f, 2.5f, 0f, true, true, 0f, 5f)
                arcToRelative(2.5f, 2.5f, 0f, true, true, 0f, -5f)
                close()
            }
        }.build()
    }

    val About: ImageVector by lazy {
        ImageVector.Builder("LiquidAbout", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f
            ) {
                moveTo(12f, 3f)
                arcToRelative(9f, 9f, 0f, true, true, 0f, 18f)
                arcToRelative(9f, 9f, 0f, true, true, 0f, -18f)
                close()
            }
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(12f, 11f)
                verticalLineTo(16.2f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 6.9f)
                arcToRelative(1.2f, 1.2f, 0f, true, true, 0f, 2.4f)
                arcToRelative(1.2f, 1.2f, 0f, true, true, 0f, -2.4f)
                close()
            }
        }.build()
    }

    val SoundWave: ImageVector by lazy {
        ImageVector.Builder("LiquidSoundWave", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(4f, 10f)
                verticalLineTo(14f)
                moveTo(8f, 6f)
                verticalLineTo(18f)
                moveTo(12f, 3.5f)
                verticalLineTo(20.5f)
                moveTo(16f, 7.5f)
                verticalLineTo(16.5f)
                moveTo(20f, 10.5f)
                verticalLineTo(13.5f)
            }
        }.build()
    }

    val SpatialOrbit: ImageVector by lazy {
        ImageVector.Builder("LiquidSpatial", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3.5f)
                arcToRelative(8.5f, 8.5f, 0f, true, true, 0f, 17f)
                arcToRelative(8.5f, 8.5f, 0f, true, true, 0f, -17f)
                close()
                moveTo(3.8f, 12f)
                curveTo(6.2f, 9f, 17.8f, 9f, 20.2f, 12f)
                curveTo(17.8f, 15f, 6.2f, 15f, 3.8f, 12f)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 10.2f)
                arcToRelative(1.8f, 1.8f, 0f, true, true, 0f, 3.6f)
                arcToRelative(1.8f, 1.8f, 0f, true, true, 0f, -3.6f)
                close()
            }
        }.build()
    }

    val ExportDoc: ImageVector by lazy {
        ImageVector.Builder("LiquidExport", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 4f)
                verticalLineTo(14.5f)
                moveTo(8f, 8f)
                lineTo(12f, 4f)
                lineTo(16f, 8f)
                moveTo(5f, 14f)
                verticalLineTo(18f)
                curveTo(5f, 19.1f, 5.9f, 20f, 7f, 20f)
                horizontalLineTo(17f)
                curveTo(18.1f, 20f, 19f, 19.1f, 19f, 18f)
                verticalLineTo(14f)
            }
        }.build()
    }

    val ExternalLink: ImageVector by lazy {
        ImageVector.Builder("LiquidExternal", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(14f, 5f)
                horizontalLineTo(19f)
                verticalLineTo(10f)
                moveTo(10f, 14f)
                lineTo(19f, 5f)
                moveTo(19f, 14f)
                verticalLineTo(17.5f)
                curveTo(19f, 18.6f, 18.1f, 19.5f, 17f, 19.5f)
                horizontalLineTo(6.5f)
                curveTo(5.4f, 19.5f, 4.5f, 18.6f, 4.5f, 17.5f)
                verticalLineTo(7f)
                curveTo(4.5f, 5.9f, 5.4f, 5f, 6.5f, 5f)
                horizontalLineTo(10f)
            }
        }.build()
    }

    val AlertBolt: ImageVector by lazy {
        ImageVector.Builder("LiquidAlert", 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 4f)
                lineTo(20.5f, 19f)
                horizontalLineTo(3.5f)
                close()
                moveTo(12f, 9.5f)
                verticalLineTo(13.5f)
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 15.6f)
                arcToRelative(1.1f, 1.1f, 0f, true, true, 0f, 2.2f)
                arcToRelative(1.1f, 1.1f, 0f, true, true, 0f, -2.2f)
                close()
            }
        }.build()
    }
}
