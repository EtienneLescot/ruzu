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
import com.agydots.dot.ui.theme.LocalRuzuColors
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
    val isDark = LocalRuzuColors.current.isDark
    val bodyColor = if (showSealBackground || isDark) MascotPaper else RuzuSeal
    val faceColor = if (showSealBackground || isDark) RuzuSeal else MascotPaper

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val baseS = minOf(w, h) / 1000f

        if (showSealBackground) {
            val radius = 224f * baseS
            drawRoundRect(
                color = RuzuSeal,
                topLeft = Offset.Zero,
                size = Size(w, h),
                cornerRadius = CornerRadius(radius, radius)
            )
        }

        // When rendered without the square vermilion seal, zoom & center the house
        // silhouette so it fills its bounds cleanly without dead outer margin.
        val scale = if (showSealBackground) baseS else minOf(w, h) / 620f
        val ox = if (showSealBackground) 0f else (w - 1000f * scale) / 2f
        val oy = if (showSealBackground) 0f else (h - 976f * scale) / 2f
        val yShift = bob * 26f * scale

        fun sx(x: Float) = ox + x * scale
        fun sy(y: Float) = oy + y * scale + yShift

        val bodyPath = Path().apply {
            moveTo(sx(474f), sy(250f))
            cubicTo(sx(492f), sy(234f), sx(508f), sy(234f), sx(526f), sy(250f))
            cubicTo(sx(580f), sy(292f), sx(688f), sy(374f), sx(742f), sy(434f))
            cubicTo(sx(765f), sy(460f), sx(776f), sy(485f), sx(776f), sy(518f))
            cubicTo(sx(776f), sy(628f), sx(672f), sy(738f), sx(500f), sy(738f))
            cubicTo(sx(328f), sy(738f), sx(224f), sy(628f), sx(224f), sy(518f))
            cubicTo(sx(224f), sy(485f), sx(235f), sy(460f), sx(258f), sy(434f))
            cubicTo(sx(312f), sy(374f), sx(420f), sy(292f), sx(474f), sy(250f))
            close()
        }
        drawPath(path = bodyPath, color = bodyColor)

        val eyeRx = 36f * scale
        val eyeRy = 40f * scale * eyeScaleY
        val eyeCy = sy(477f)

        // Left & right eyes
        drawOval(
            color = faceColor,
            topLeft = Offset(sx(379f) - eyeRx, eyeCy - eyeRy),
            size = Size(eyeRx * 2f, eyeRy * 2f)
        )
        drawOval(
            color = faceColor,
            topLeft = Offset(sx(621f) - eyeRx, eyeCy - eyeRy),
            size = Size(eyeRx * 2f, eyeRy * 2f)
        )

        if (eyeScaleY > 0.5f) {
            drawCircle(
                color = bodyColor,
                radius = 11.5f * scale,
                center = Offset(sx(371f), sy(458f))
            )
            drawCircle(
                color = bodyColor,
                radius = 11.5f * scale,
                center = Offset(sx(613f), sy(458f))
            )
        }

        // Smile
        val smilePath = Path().apply {
            moveTo(sx(454f), sy(522f))
            cubicTo(sx(472f), sy(547f), sx(528f), sy(547f), sx(546f), sy(522f))
        }
        drawPath(
            path = smilePath,
            color = faceColor,
            style = Stroke(width = 20f * scale, cap = StrokeCap.Round)
        )
    }
}

@Composable
fun RuzuOrb(
    size: Dp = 44.dp,
    thinking: Boolean = false,
    showSealBackground: Boolean = true,
    modifier: Modifier = Modifier
) {
    RuzuMascot(
        size = size,
        thinking = thinking,
        showSealBackground = showSealBackground,
        modifier = modifier
    )
}
