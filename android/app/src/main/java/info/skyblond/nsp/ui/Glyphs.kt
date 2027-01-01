package info.skyblond.nsp.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Lightweight outline glyphs for concepts that material-icons-core does not ship.
 * They draw from the current tint and scale with the given modifier, so they stay
 * crisp at badge, tile and status sizes without pulling in the extended icon pack.
 */

@Composable
fun CameraGlyph(
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    strokeWidth: Dp = 1.8.dp
) {
    Canvas(modifier.size(20.dp)) {
        val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.05f, h * 0.28f),
            size = Size(w * 0.90f, h * 0.60f),
            cornerRadius = CornerRadius(w * 0.18f, w * 0.18f),
            style = stroke
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.30f, h * 0.10f),
            size = Size(w * 0.40f, h * 0.18f),
            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
            style = stroke
        )
        drawCircle(
            color = tint,
            radius = w * 0.16f,
            center = Offset(w * 0.5f, h * 0.58f),
            style = stroke
        )
    }
}

@Composable
fun ClockGlyph(
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    strokeWidth: Dp = 1.8.dp
) {
    Canvas(modifier.size(20.dp)) {
        val width = strokeWidth.toPx()
        val radius = size.minDimension * 0.42f
        val center = Offset(size.width / 2f, size.height / 2f)
        drawCircle(color = tint, radius = radius, center = center, style = Stroke(width = width))
        drawLine(
            color = tint,
            start = center,
            end = Offset(center.x, center.y - radius * 0.56f),
            strokeWidth = width,
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint,
            start = center,
            end = Offset(center.x + radius * 0.44f, center.y),
            strokeWidth = width,
            cap = StrokeCap.Round
        )
    }
}

/** Outline battery whose inner fill reflects [level] (0..1), or an empty shell when null. */
@Composable
fun BatteryGlyph(
    level: Float?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    strokeWidth: Dp = 1.6.dp
) {
    Canvas(modifier.size(20.dp)) {
        val width = strokeWidth.toPx()
        val w = size.width
        val h = size.height
        val bodyW = w * 0.84f
        val bodyH = h * 0.74f
        val top = (h - bodyH) / 2f
        val stroke = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
            color = tint,
            topLeft = Offset(0f, top),
            size = Size(bodyW, bodyH),
            cornerRadius = CornerRadius(bodyH * 0.28f, bodyH * 0.28f),
            style = stroke
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(bodyW + w * 0.02f, top + bodyH * 0.28f),
            size = Size(w * 0.10f, bodyH * 0.44f),
            cornerRadius = CornerRadius(w * 0.05f, w * 0.05f)
        )
        if (level != null) {
            val inset = width * 1.3f
            val innerW = (bodyW - inset * 2).coerceAtLeast(0f)
            val innerH = (bodyH - inset * 2).coerceAtLeast(0f)
            val fillW = innerW * level.coerceIn(0f, 1f)
            if (fillW > 0f) {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(inset, top + inset),
                    size = Size(fillW, innerH),
                    cornerRadius = CornerRadius(innerH * 0.3f, innerH * 0.3f)
                )
            }
        }
    }
}

/** Wireless signal with a diagonal slash, used for the offline map chip. */
@Composable
fun OfflineGlyph(
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    strokeWidth: Dp = 1.8.dp
) {
    Canvas(modifier.size(20.dp)) {
        val width = strokeWidth.toPx()
        val stroke = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.70f
        drawCircle(color = tint, radius = w * 0.07f, center = Offset(cx, cy))
        drawArc(
            color = tint,
            startAngle = 225f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(cx - w * 0.22f, cy - h * 0.22f),
            size = Size(w * 0.44f, h * 0.44f),
            style = stroke
        )
        drawArc(
            color = tint,
            startAngle = 225f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(cx - w * 0.38f, cy - h * 0.38f),
            size = Size(w * 0.76f, h * 0.76f),
            style = stroke
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.16f, h * 0.16f),
            end = Offset(w * 0.84f, h * 0.84f),
            strokeWidth = width,
            cap = StrokeCap.Round
        )
    }
}

/** Four outward corner brackets, used for the "expand map" action. */
@Composable
fun ExpandGlyph(
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    strokeWidth: Dp = 1.8.dp
) {
    Canvas(modifier.size(20.dp)) {
        val width = strokeWidth.toPx()
        val w = size.width
        val h = size.height
        val inset = w * 0.14f
        val arm = w * 0.24f
        val corners = listOf(
            Offset(inset, inset) to Offset(inset + arm, inset),
            Offset(inset, inset) to Offset(inset, inset + arm),
            Offset(w - inset, inset) to Offset(w - inset - arm, inset),
            Offset(w - inset, inset) to Offset(w - inset, inset + arm),
            Offset(inset, h - inset) to Offset(inset + arm, h - inset),
            Offset(inset, h - inset) to Offset(inset, h - inset - arm),
            Offset(w - inset, h - inset) to Offset(w - inset - arm, h - inset),
            Offset(w - inset, h - inset) to Offset(w - inset, h - inset - arm)
        )
        corners.forEach { (start, end) -> drawLine(color = tint, start = start, end = end, strokeWidth = width, cap = StrokeCap.Round) }
    }
}

/** Open eye, used when the privacy mask is on and the map can be revealed again. */
@Composable
fun EyeGlyph(
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    strokeWidth: Dp = 1.8.dp
) {
    Canvas(modifier.size(20.dp)) {
        val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val path = Path().apply {
            moveTo(w * 0.06f, cy)
            quadraticTo(cx, h * 0.10f, w * 0.94f, cy)
            quadraticTo(cx, h * 0.90f, w * 0.06f, cy)
        }
        drawPath(path, color = tint, style = stroke)
        drawCircle(color = tint, radius = w * 0.13f, center = Offset(cx, cy), style = stroke)
    }
}

/** Eye with a diagonal slash, used to turn the map privacy mask on. */
@Composable
fun PrivacyGlyph(
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    strokeWidth: Dp = 1.8.dp
) {
    Canvas(modifier.size(20.dp)) {
        val width = strokeWidth.toPx()
        val stroke = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val path = Path().apply {
            moveTo(w * 0.06f, cy)
            quadraticTo(cx, h * 0.10f, w * 0.94f, cy)
            quadraticTo(cx, h * 0.90f, w * 0.06f, cy)
        }
        drawPath(path, color = tint, style = stroke)
        drawCircle(color = tint, radius = w * 0.13f, center = Offset(cx, cy), style = stroke)
        drawLine(
            color = tint,
            start = Offset(w * 0.16f, h * 0.14f),
            end = Offset(w * 0.84f, h * 0.86f),
            strokeWidth = width,
            cap = StrokeCap.Round
        )
    }
}

/** Bluetooth rune: the vertical stem with two angular loops. */
@Composable
fun BluetoothGlyph(
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    strokeWidth: Dp = 1.8.dp
) {
    Canvas(modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val path = Path().apply {
            moveTo(cx - w * 0.26f, h * 0.30f)
            lineTo(cx + w * 0.26f, h * 0.70f)
            lineTo(cx, h * 0.92f)
            lineTo(cx, h * 0.08f)
            lineTo(cx + w * 0.26f, h * 0.30f)
            lineTo(cx - w * 0.26f, h * 0.70f)
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(
                width = strokeWidth.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}
