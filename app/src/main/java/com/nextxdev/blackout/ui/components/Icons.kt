package com.nextxdev.blackout.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Minimal hand-authored vector icons avoiding the heavy material-icons-extended artifact
 * so the release APK stays comfortably under 3 MB.
 */
object BlackoutIcons {

    val ShieldCheck: ImageVector by lazy {
        ImageVector.Builder(
            name = "ShieldCheck",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 2.8f)
                lineTo(19.5f, 5.8f)
                verticalLineTo(11.6f)
                curveTo(19.5f, 16.2f, 16.3f, 19.8f, 12f, 21.2f)
                curveTo(7.7f, 19.8f, 4.5f, 16.2f, 4.5f, 11.6f)
                verticalLineTo(5.8f)
                close()
            }
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(8.8f, 12.1f)
                lineTo(11.0f, 14.3f)
                lineTo(15.4f, 9.8f)
            }
        }.build()
    }

    val Check: ImageVector by lazy {
        ImageVector.Builder(
            name = "Check",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.4f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 12.5f)
                lineTo(9.8f, 17.2f)
                lineTo(19f, 7.5f)
            }
        }.build()
    }

    val MoonLock: ImageVector by lazy {
        ImageVector.Builder(
            name = "MoonLock",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(8.5f, 10f)
                verticalLineTo(7.2f)
                curveTo(8.5f, 5.2f, 10.1f, 3.7f, 12f, 3.7f)
                curveTo(13.9f, 3.7f, 15.5f, 5.2f, 15.5f, 7.2f)
                verticalLineTo(10f)
            }
            path(
                fill = SolidColor(Color.White),
                pathFillType = PathFillType.EvenOdd
            ) {
                moveTo(7f, 10f)
                horizontalLineTo(17f)
                curveTo(18.1f, 10f, 19f, 10.9f, 19f, 12f)
                verticalLineTo(19f)
                curveTo(19f, 20.1f, 18.1f, 21f, 17f, 21f)
                horizontalLineTo(7f)
                curveTo(5.9f, 21f, 5f, 20.1f, 5f, 19f)
                verticalLineTo(12f)
                curveTo(5f, 10.9f, 5.9f, 10f, 7f, 10f)
                close()
                // Crescent cutout
                moveTo(13.4f, 12.2f)
                curveTo(11.6f, 12.2f, 10.2f, 13.6f, 10.2f, 15.4f)
                curveTo(10.2f, 17.2f, 11.6f, 18.6f, 13.4f, 18.6f)
                curveTo(14.3f, 18.6f, 15.1f, 18.2f, 15.7f, 17.5f)
                curveTo(14.0f, 17.7f, 12.6f, 16.4f, 12.6f, 14.7f)
                curveTo(12.6f, 13.7f, 13.0f, 12.8f, 13.4f, 12.2f)
                close()
            }
        }.build()
    }

    val Power: ImageVector by lazy {
        ImageVector.Builder(
            name = "Power",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(12f, 3.5f)
                verticalLineTo(11.5f)
                moveTo(16.9f, 6.6f)
                curveTo(18.8f, 8.0f, 20f, 10.2f, 20f, 12.7f)
                curveTo(20f, 17.0f, 16.4f, 20.5f, 12f, 20.5f)
                curveTo(7.6f, 20.5f, 4f, 17.0f, 4f, 12.7f)
                curveTo(4f, 10.2f, 5.2f, 8.0f, 7.1f, 6.6f)
            }
        }.build()
    }

    val TileGrid: ImageVector by lazy {
        ImageVector.Builder(
            name = "TileGrid",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.9f,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Top-left square
                moveTo(4f, 5.5f); curveTo(4f, 4.7f, 4.7f, 4f, 5.5f, 4f); horizontalLineTo(9.5f)
                curveTo(10.3f, 4f, 11f, 4.7f, 11f, 5.5f); verticalLineTo(9.5f)
                curveTo(11f, 10.3f, 10.3f, 11f, 9.5f, 11f); horizontalLineTo(5.5f)
                curveTo(4.7f, 11f, 4f, 10.3f, 4f, 9.5f); close()
                // Top-right square
                moveTo(13f, 5.5f); curveTo(13f, 4.7f, 13.7f, 4f, 14.5f, 4f); horizontalLineTo(18.5f)
                curveTo(19.3f, 4f, 20f, 4.7f, 20f, 5.5f); verticalLineTo(9.5f)
                curveTo(20f, 10.3f, 19.3f, 11f, 18.5f, 11f); horizontalLineTo(14.5f)
                curveTo(13.7f, 11f, 13f, 10.3f, 13f, 9.5f); close()
                // Bottom-left square
                moveTo(4f, 14.5f); curveTo(4f, 13.7f, 4.7f, 13f, 5.5f, 13f); horizontalLineTo(9.5f)
                curveTo(10.3f, 13f, 11f, 13.7f, 11f, 14.5f); verticalLineTo(18.5f)
                curveTo(11f, 19.3f, 10.3f, 20f, 9.5f, 20f); horizontalLineTo(5.5f)
                curveTo(4.7f, 20f, 4f, 19.3f, 4f, 18.5f); close()
                // Bottom-right square
                moveTo(13f, 14.5f); curveTo(13f, 13.7f, 13.7f, 13f, 14.5f, 13f); horizontalLineTo(18.5f)
                curveTo(19.3f, 13f, 20f, 13.7f, 20f, 14.5f); verticalLineTo(18.5f)
                curveTo(20f, 19.3f, 19.3f, 20f, 18.5f, 20f); horizontalLineTo(14.5f)
                curveTo(13.7f, 20f, 13f, 19.3f, 13f, 18.5f); close()
            }
        }.build()
    }
}
