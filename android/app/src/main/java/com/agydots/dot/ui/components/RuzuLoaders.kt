package com.agydots.dot.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.agydots.dot.ui.theme.DotEmerald
import com.agydots.dot.ui.theme.DotSurfaceVariant
import com.agydots.dot.ui.theme.LocalRuzuReduceMotion
import com.agydots.dot.ui.theme.RuzuAccent
import com.agydots.dot.ui.theme.RuzuMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Tier 2 Material 3 Expressive morphing organic polygon loader.
 * Smoothly morphs between a soft squircle, 6-lobe clover, rounded diamond, and 8-lobe blossom
 * while rotating gently. Defers animation reads to draw phase (zero per-frame recompositions)
 * and degrades to a calm static scalloped emblem under Reduce Motion.
 */
@Composable
fun RuzuMorphingLoader(
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    color: Color = DotEmerald,
    trackColor: Color? = null
) {
    val reduceMotion = LocalRuzuReduceMotion.current

    val morphPhaseState: State<Float>?
    val rotationRadState: State<Float>?
    if (reduceMotion) {
        morphPhaseState = null
        rotationRadState = null
    } else {
        val transition = rememberInfiniteTransition(label = "ruzuMorphLoader")
        morphPhaseState = transition.animateFloat(
            initialValue = 0f,
            targetValue = 4f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "morphPhase"
        )
        rotationRadState = transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "morphRot"
        )
    }

    Canvas(modifier = modifier.size(size)) {
        val morphPhase = morphPhaseState?.value ?: 1f
        val rotationRad = rotationRadState?.value ?: 0f

        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val maxR = minOf(cx, cy)

        if (trackColor != null) {
            drawCircle(color = trackColor, radius = maxR, center = Offset(cx, cy))
        }

        // Keyframe harmonic coefficients: (a4, a6, a8)
        val k0 = floatArrayOf(0.08f, 0f, 0f)      // Soft squircle
        val k1 = floatArrayOf(0f, 0.14f, 0f)      // 6-lobe washi clover
        val k2 = floatArrayOf(-0.12f, 0f, 0.03f)  // Soft rounded diamond
        val k3 = floatArrayOf(0f, 0f, 0.12f)      // 8-lobe blossom
        val frames = arrayOf(k0, k1, k2, k3)

        val idx = morphPhase.toInt().coerceIn(0, 3)
        val nextIdx = (idx + 1) % 4
        val rawT = (morphPhase - idx).coerceIn(0f, 1f)
        val t = rawT * rawT * (3f - 2f * rawT)

        val a4 = frames[idx][0] + (frames[nextIdx][0] - frames[idx][0]) * t
        val a6 = frames[idx][1] + (frames[nextIdx][1] - frames[idx][1]) * t
        val a8 = frames[idx][2] + (frames[nextIdx][2] - frames[idx][2]) * t

        val baseR = maxR * 0.78f
        val steps = 64
        val path = Path()
        for (i in 0..steps) {
            val theta = (i.toDouble() / steps.toDouble()) * 2.0 * PI
            val r = baseR * (1.0 + a4 * cos(4.0 * theta) + a6 * cos(6.0 * theta) + a8 * cos(8.0 * theta))
            val angle = theta + rotationRad
            val x = cx + (r * cos(angle)).toFloat()
            val y = cy + (r * sin(angle)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()

        drawPath(
            path = path,
            color = if (reduceMotion) color.copy(alpha = 0.85f) else color
        )
    }
}

/**
 * Tier 3 compact inline/button loader: 3 rhythmic breathing/bouncing ink dots with zero layout jump.
 * Defaults to [LocalContentColor.current] so disabled/submitting Material3 buttons automatically
 * preserve crisp Light and Dark contrast.
 */
@Composable
fun RuzuInlineSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    color: Color = LocalContentColor.current
) {
    val reduceMotion = LocalRuzuReduceMotion.current
    val phaseState: State<Float>? = if (reduceMotion) {
        null
    } else {
        val transition = rememberInfiniteTransition(label = "ruzuInlineDots")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 960, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "dotPhase"
        )
    }

    Canvas(modifier = modifier.size(width = size * 1.45f, height = size)) {
        val phase = phaseState?.value ?: 0f
        val w = this.size.width
        val h = this.size.height
        val baseDotR = (h * 0.145f).coerceAtLeast(1.8f)
        val spacing = w / 3.4f
        val startX = (w - spacing * 2f) / 2f
        val midY = h / 2f

        for (i in 0..2) {
            val cx = startX + i * spacing
            if (reduceMotion) {
                val staticAlpha = when (i) {
                    0 -> 0.45f
                    1 -> 0.75f
                    else -> 1f
                }
                drawCircle(
                    color = color.copy(alpha = staticAlpha),
                    radius = baseDotR,
                    center = Offset(cx, midY)
                )
            } else {
                val localPhase = ((phase - i * 0.16f) + 1f) % 1f
                val wave = sin(localPhase * 2.0 * PI).toFloat()
                val lift = (wave.coerceAtLeast(0f)) * (h * 0.19f)
                val dotScale = 0.80f + 0.34f * wave.coerceAtLeast(0f)
                val dotAlpha = 0.45f + 0.55f * ((wave + 1f) * 0.5f)
                drawCircle(
                    color = color.copy(alpha = dotAlpha),
                    radius = baseDotR * dotScale,
                    center = Offset(cx, midY - lift)
                )
            }
        }
    }
}

/**
 * Tier 4 Vault / 2FA push verification calm concentric radar pulse.
 * Defers animation reads to draw phase (zero per-frame recompositions).
 */
@Composable
fun RuzuSentinelPulse(
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
    color: Color = DotEmerald,
    accentColor: Color = RuzuAccent
) {
    val reduceMotion = LocalRuzuReduceMotion.current
    val phaseState: State<Float>? = if (reduceMotion) {
        null
    } else {
        val transition = rememberInfiniteTransition(label = "ruzuSentinelPulse")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "sentinelWave"
        )
    }

    Canvas(modifier = modifier.size(size)) {
        val phase = phaseState?.value ?: 0f
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val maxR = minOf(center.x, center.y)
        val strokeW = (maxR * 0.14f).coerceAtLeast(1.5f)

        if (reduceMotion) {
            drawCircle(
                color = accentColor.copy(alpha = 0.32f),
                radius = maxR * 0.90f,
                center = center,
                style = Stroke(width = strokeW)
            )
            drawCircle(
                color = color.copy(alpha = 0.45f),
                radius = maxR * 0.58f,
                center = center,
                style = Stroke(width = strokeW)
            )
        } else {
            for (ring in 0..1) {
                val p = (phase + ring * 0.5f) % 1f
                val r = maxR * (0.35f + 0.62f * p)
                val ringColor = if (ring == 0) color else accentColor
                drawCircle(
                    color = ringColor.copy(alpha = 0.65f * (1f - p)),
                    radius = r,
                    center = center,
                    style = Stroke(width = strokeW)
                )
            }
        }
        drawCircle(
            color = color,
            radius = maxR * 0.28f,
            center = center
        )
    }
}

/**
 * Tier 4 Material 3 Expressive wavy determinate linear progress indicator for WebViews.
 * Defers animation reads to draw phase (zero per-frame recompositions) and flattens
 * gracefully to a crisp straight bar under Reduce Motion or near completion.
 */
@Composable
fun RuzuWavyProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = DotEmerald,
    trackColor: Color = DotSurfaceVariant
) {
    val reduceMotion = LocalRuzuReduceMotion.current
    val clamped = progress.coerceIn(0f, 1f)
    val smoothProgressState = animateFloatAsState(
        targetValue = clamped,
        animationSpec = RuzuMotion.effectsDefault(reduceMotion),
        label = "wavyProgress"
    )

    val waveShiftState: State<Float>? = if (reduceMotion) {
        null
    } else {
        val transition = rememberInfiniteTransition(label = "wavyLinear")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "waveShift"
        )
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
    ) {
        val smoothProgress = smoothProgressState.value
        val waveShift = waveShiftState?.value ?: 0f
        val w = this.size.width
        val midY = this.size.height / 2f
        val strokePx = 2.8.dp.toPx()

        // Track
        drawLine(
            color = trackColor,
            start = Offset(0f, midY),
            end = Offset(w, midY),
            strokeWidth = strokePx,
            cap = StrokeCap.Round
        )

        val activeW = (w * smoothProgress).coerceIn(0f, w)
        if (activeW <= 1f) return@Canvas

        val amp = if (reduceMotion || smoothProgress >= 0.98f) 0f else 1.5.dp.toPx()
        if (amp <= 0.1f) {
            drawLine(
                color = color,
                start = Offset(0f, midY),
                end = Offset(activeW, midY),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
        } else {
            val wavelength = 18.dp.toPx().coerceAtLeast(12f)
            val path = Path()
            val step = 4f
            var x = 0f
            var first = true
            while (x <= activeW) {
                val y = midY + amp * sin((x / wavelength) * 2.0 * PI - waveShift).toFloat()
                if (first) {
                    path.moveTo(x, y)
                    first = false
                } else {
                    path.lineTo(x, y)
                }
                x += step
            }
            val endY = midY + amp * sin((activeW / wavelength) * 2.0 * PI - waveShift).toFloat()
            path.lineTo(activeW, endY)
            drawPath(
                path = path,
                color = color,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
    }
}
