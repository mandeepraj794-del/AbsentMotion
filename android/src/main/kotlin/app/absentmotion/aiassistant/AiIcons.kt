package app.absentmotion.aiassistant

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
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

@Composable
fun MicVectorIcon(tint: Color, size: Dp = 20.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.095f
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.34f, h * 0.12f),
            size = Size(w * 0.32f, h * 0.46f),
            cornerRadius = CornerRadius(w * 0.16f, w * 0.16f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        drawArc(
            color = tint,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.21f, h * 0.28f),
            size = Size(w * 0.58f, h * 0.44f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        drawLine(tint, Offset(w * 0.5f, h * 0.72f), Offset(w * 0.5f, h * 0.88f), stroke, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.34f, h * 0.88f), Offset(w * 0.66f, h * 0.88f), stroke, StrokeCap.Round)
    }
}

@Composable
fun SendVectorIcon(tint: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.12f
        val path = Path().apply {
            moveTo(w * 0.5f, h * 0.82f)
            lineTo(w * 0.5f, h * 0.2f)
            moveTo(w * 0.24f, h * 0.46f)
            lineTo(w * 0.5f, h * 0.18f)
            lineTo(w * 0.76f, h * 0.46f)
        }
        drawPath(path, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun AttachVectorIcon(tint: Color, size: Dp = 19.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.095f
        val path = Path().apply {
            moveTo(w * 0.62f, h * 0.32f)
            lineTo(w * 0.34f, h * 0.6f)
            cubicTo(w * 0.24f, h * 0.7f, w * 0.39f, h * 0.85f, w * 0.49f, h * 0.75f)
            lineTo(w * 0.76f, h * 0.48f)
            cubicTo(w * 0.9f, h * 0.34f, w * 0.7f, h * 0.14f, w * 0.55f, h * 0.28f)
            lineTo(w * 0.26f, h * 0.57f)
            cubicTo(w * 0.08f, h * 0.75f, w * 0.34f, h * 1.0f, w * 0.52f, h * 0.82f)
            lineTo(w * 0.78f, h * 0.56f)
        }
        drawPath(path, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun VolumeVectorIcon(tint: Color, muted: Boolean, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.095f
        val speaker = Path().apply {
            moveTo(w * 0.18f, h * 0.4f)
            lineTo(w * 0.34f, h * 0.4f)
            lineTo(w * 0.54f, h * 0.22f)
            lineTo(w * 0.54f, h * 0.78f)
            lineTo(w * 0.34f, h * 0.6f)
            lineTo(w * 0.18f, h * 0.6f)
            close()
        }
        drawPath(speaker, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (muted) {
            drawLine(tint, Offset(w * 0.65f, h * 0.38f), Offset(w * 0.88f, h * 0.62f), stroke, StrokeCap.Round)
            drawLine(tint, Offset(w * 0.88f, h * 0.38f), Offset(w * 0.65f, h * 0.62f), stroke, StrokeCap.Round)
        } else {
            drawArc(tint, -45f, 90f, false, Offset(w * 0.55f, h * 0.34f), Size(w * 0.18f, h * 0.32f), style = Stroke(stroke, cap = StrokeCap.Round))
            drawArc(tint, -45f, 90f, false, Offset(w * 0.58f, h * 0.22f), Size(w * 0.29f, h * 0.56f), style = Stroke(stroke, cap = StrokeCap.Round))
        }
    }
}

@Composable
fun SettingsVectorIcon(tint: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.095f
        val c = Offset(w * 0.5f, h * 0.5f)
        drawCircle(tint, radius = w * 0.16f, center = c, style = Stroke(stroke))
        drawCircle(tint, radius = w * 0.34f, center = c, style = Stroke(stroke))
        drawLine(tint, Offset(w * 0.5f, h * 0.08f), Offset(w * 0.5f, h * 0.18f), stroke, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.5f, h * 0.82f), Offset(w * 0.5f, h * 0.92f), stroke, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.08f, h * 0.5f), Offset(w * 0.18f, h * 0.5f), stroke, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.82f, h * 0.5f), Offset(w * 0.92f, h * 0.5f), stroke, StrokeCap.Round)
    }
}

@Composable
fun CloseVectorIcon(tint: Color, size: Dp = 16.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.12f
        drawLine(tint, Offset(w * 0.24f, h * 0.24f), Offset(w * 0.76f, h * 0.76f), stroke, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.76f, h * 0.24f), Offset(w * 0.24f, h * 0.76f), stroke, StrokeCap.Round)
    }
}

@Composable
fun BackVectorIcon(tint: Color, size: Dp = 20.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.1f
        val path = Path().apply {
            moveTo(w * 0.62f, h * 0.22f)
            lineTo(w * 0.34f, h * 0.5f)
            lineTo(w * 0.62f, h * 0.78f)
        }
        drawPath(path, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun CheckVectorIcon(tint: Color, size: Dp = 16.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.13f
        val path = Path().apply {
            moveTo(w * 0.18f, h * 0.52f)
            lineTo(w * 0.42f, h * 0.76f)
            lineTo(w * 0.84f, h * 0.28f)
        }
        drawPath(path, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun SearchVectorIcon(tint: Color, size: Dp = 16.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.11f
        drawCircle(tint, radius = w * 0.27f, center = Offset(w * 0.43f, h * 0.43f), style = Stroke(stroke))
        drawLine(tint, Offset(w * 0.63f, h * 0.63f), Offset(w * 0.86f, h * 0.86f), stroke, StrokeCap.Round)
    }
}

@Composable
fun ChevronVectorIcon(tint: Color, size: Dp = 16.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = w * 0.11f
        val path = Path().apply {
            moveTo(w * 0.36f, h * 0.22f)
            lineTo(w * 0.66f, h * 0.5f)
            lineTo(w * 0.36f, h * 0.78f)
        }
        drawPath(path, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
