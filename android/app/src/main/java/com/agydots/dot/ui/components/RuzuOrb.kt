package com.agydots.dot.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.agydots.dot.ui.theme.RuzuSeal

private val MascotPaper = Color(0xFFF5F2E9)

/**
 * Official vectorized Ruzu mascot stamped on its Japanese hanko vermilion seal (#B83A24).
 * Gently bobs and blinks when `thinking = true`.
 */
@Composable
fun RuzuMascot(
    size: Dp = 56.dp,
    thinking: Boolean = false,
    showSealBackground: Boolean = true,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "ruzuMascot")
    val bob by transition.animateFloat(
        initialValue = 0f,
        targetValue = if (thinking) -1f else -0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (thinking) 700 else 1900,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ruzuBob"
    )
    val blinkPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (thinking) 2400 else 4200),
            repeatMode = RepeatMode.Restart
        ),
        label = "ruzuBlink"
    )
    val eyeScaleY = if (blinkPhase > 0.93f && blinkPhase < 0.98f) 0.14f else 1f

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val s = minOf(w, h) / 1000f
        val yShift = bob * 26f * s

        if (showSealBackground) {
            val radius = 224f * s
            drawRoundRect(
                color = RuzuSeal,
                topLeft = Offset.Zero,
                size = Size(w, h),
                cornerRadius = CornerRadius(radius, radius)
            )
        }

        val bodyPath = Path().apply {
            moveTo(474f * s, 250f * s + yShift)
            cubicTo(492f * s, 234f * s + yShift, 508f * s, 234f * s + yShift, 526f * s, 250f * s + yShift)
            cubicTo(580f * s, 292f * s + yShift, 688f * s, 374f * s + yShift, 742f * s, 434f * s + yShift)
            cubicTo(765f * s, 460f * s + yShift, 776f * s, 485f * s + yShift, 776f * s, 518f * s + yShift)
            cubicTo(776f * s, 628f * s + yShift, 672f * s, 738f * s + yShift, 500f * s, 738f * s + yShift)
            cubicTo(328f * s, 738f * s + yShift, 224f * s, 628f * s + yShift, 224f * s, 518f * s + yShift)
            cubicTo(224f * s, 485f * s + yShift, 235f * s, 460f * s + yShift, 258f * s, 434f * s + yShift)
            cubicTo(312f * s, 374f * s + yShift, 420f * s, 292f * s + yShift, 474f * s, 250f * s + yShift)
            close()
        }
        drawPath(path = bodyPath, color = MascotPaper)

        val faceColor = RuzuSeal
        val eyeRx = 36f * s
        val eyeRy = 40f * s * eyeScaleY
        val eyeCy = 477f * s + yShift

        // Left & right eyes
        drawOval(
            color = faceColor,
            topLeft = Offset(379f * s - eyeRx, eyeCy - eyeRy),
            size = Size(eyeRx * 2f, eyeRy * 2f)
        )
        drawOval(
            color = faceColor,
            topLeft = Offset(621f * s - eyeRx, eyeCy - eyeRy),
            size = Size(eyeRx * 2f, eyeRy * 2f)
        )

        if (eyeScaleY > 0.5f) {
            drawCircle(
                color = MascotPaper,
                radius = 11.5f * s,
                center = Offset(371f * s, 458f * s + yShift)
            )
            drawCircle(
                color = MascotPaper,
                radius = 11.5f * s,
                center = Offset(613f * s, 458f * s + yShift)
            )
        }

        // Smile
        val smilePath = Path().apply {
            moveTo(454f * s, 522f * s + yShift)
            cubicTo(472f * s, 547f * s + yShift, 528f * s, 547f * s + yShift, 546f * s, 522f * s + yShift)
        }
        drawPath(
            path = smilePath,
            color = faceColor,
            style = Stroke(width = 20f * s, cap = StrokeCap.Round)
        )
    }
}

@Composable
fun RuzuOrb(
    size: Dp = 44.dp,
    thinking: Boolean = false,
    modifier: Modifier = Modifier
) {
    RuzuMascot(size = size, thinking = thinking, showSealBackground = true, modifier = modifier)
}
