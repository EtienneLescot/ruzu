package com.agydots.dot.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.agydots.dot.ui.theme.DotBg
import com.agydots.dot.ui.theme.LocalRuzuColors
import com.agydots.dot.ui.theme.LocalRuzuReduceMotion
import com.agydots.dot.ui.theme.RuzuMotion
import com.agydots.dot.ui.theme.RuzuSeal
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private val MascotPaper = Color(0xFFF5F2E9)
private val MascotCoralLight = Color(0xFFD84E36)
private val MascotForestLight = Color(0xFF16442A)

/**
 * Unified 8-state expressive rig for the Ruzu house-keeper mascot.
 */
enum class RuzuMascotState {
    Idle,
    Launch,
    Thinking,
    Browsing,
    Listening,
    Speaking,
    Shield,
    Happy
}

/**
 * Official vectorized Ruzu mascot stamped on its Japanese hanko vermilion seal (#B83A24).
 * Supports 8 expressive states, organic randomized blinks/glances, optional playful tap-wiggle,
 * draw-phase deferred animations (zero per-frame recompositions), lightweight static micro-idle
 * avatars (`size <= 20.dp && Idle`), and strict [LocalRuzuReduceMotion] accessibility fallback.
 */
@Composable
fun RuzuMascot(
    size: Dp = 56.dp,
    state: RuzuMascotState = RuzuMascotState.Idle,
    showSealBackground: Boolean = false,
    interactiveTapWiggle: Boolean = false,
    onTap: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalRuzuReduceMotion.current
    val palette = LocalRuzuColors.current
    val haptics = rememberRuzuHaptics()

    val useDarkOrSealPolarity = showSealBackground || palette.isDark
    val bodyColor = if (useDarkOrSealPolarity) MascotPaper else MascotCoralLight
    val faceColor = if (useDarkOrSealPolarity) RuzuSeal else MascotForestLight
    val catchlightColor = if (useDarkOrSealPolarity) MascotPaper else Color.White
    val positiveColor = palette.positive
    val accentColor = palette.accent

    // Micro historical message avatars stay battery-friendly & static while Idle,
    // waking immediately when state transitions (e.g., to Speaking).
    val isMicroStaticIdle = size <= 20.dp && state == RuzuMascotState.Idle && !interactiveTapWiggle
    val freezeAnimations = reduceMotion || isMicroStaticIdle

    // Dynamic animatable rig channels (read ONLY in Canvas / graphicsLayer draw phase)
    val eyeScaleY = remember { Animatable(1f) }
    val leftEyeWink = remember { Animatable(1f) }
    val gazeX = remember { Animatable(0f) }
    val gazeY = remember { Animatable(0f) }
    val happyArc = remember { Animatable(0f) }
    val smileDepth = remember { Animatable(25f) }
    val stateOffsetY = remember { Animatable(0f) }
    val stateTilt = remember { Animatable(0f) }
    val stateScaleX = remember { Animatable(1f) }
    val stateScaleY = remember { Animatable(1f) }
    val sealScale = remember { Animatable(1f) }
    val bloomProgress = remember { Animatable(0f) }
    val sparkleProgress = remember { Animatable(0f) }

    // Tap wiggle easter egg
    val wiggleTilt = remember { Animatable(0f) }
    val wiggleSmileBoost = remember { Animatable(0f) }
    var tapCounter by remember { mutableIntStateOf(0) }

    LaunchedEffect(tapCounter, reduceMotion) {
        if (tapCounter == 0) return@LaunchedEffect
        if (reduceMotion) {
            wiggleSmileBoost.snapTo(12f)
            delay(360)
            wiggleSmileBoost.snapTo(0f)
            return@LaunchedEffect
        }
        launch {
            wiggleSmileBoost.animateTo(14f, tween(80))
            delay(260)
            wiggleSmileBoost.animateTo(0f, tween(160))
        }
        launch {
            leftEyeWink.animateTo(0.12f, tween(65))
            delay(160)
            leftEyeWink.animateTo(1f, tween(100))
        }
        wiggleTilt.animateTo(-8f, tween(75, easing = FastOutSlowInEasing))
        wiggleTilt.animateTo(7f, tween(105, easing = FastOutSlowInEasing))
        wiggleTilt.animateTo(-3f, tween(95, easing = FastOutSlowInEasing))
        wiggleTilt.animateTo(0f, RuzuMotion.playfulBounce(reduceMotion = false))
    }

    // State-driven organic choreography
    LaunchedEffect(state, freezeAnimations) {
        // Reset transient one-shot channels gracefully
        bloomProgress.snapTo(0f)
        sparkleProgress.snapTo(0f)
        leftEyeWink.snapTo(1f)
        sealScale.snapTo(1f)

        if (freezeAnimations) {
            stateOffsetY.snapTo(0f)
            stateTilt.snapTo(0f)
            stateScaleX.snapTo(1f)
            stateScaleY.snapTo(1f)
            when (state) {
                RuzuMascotState.Idle, RuzuMascotState.Launch -> {
                    eyeScaleY.snapTo(1f)
                    gazeX.snapTo(0f)
                    gazeY.snapTo(0f)
                    happyArc.snapTo(0f)
                    smileDepth.snapTo(25f)
                }
                RuzuMascotState.Thinking -> {
                    eyeScaleY.snapTo(1f)
                    gazeX.snapTo(16f)
                    gazeY.snapTo(-12f)
                    happyArc.snapTo(0f)
                    smileDepth.snapTo(10f)
                }
                RuzuMascotState.Browsing -> {
                    eyeScaleY.snapTo(1f)
                    gazeX.snapTo(-18f)
                    gazeY.snapTo(-4f)
                    happyArc.snapTo(0f)
                    smileDepth.snapTo(18f)
                }
                RuzuMascotState.Listening -> {
                    eyeScaleY.snapTo(1.06f)
                    gazeX.snapTo(0f)
                    gazeY.snapTo(-4f)
                    happyArc.snapTo(0f)
                    smileDepth.snapTo(22f)
                }
                RuzuMascotState.Speaking -> {
                    eyeScaleY.snapTo(0.95f)
                    gazeX.snapTo(0f)
                    gazeY.snapTo(0f)
                    happyArc.snapTo(0f)
                    smileDepth.snapTo(30f)
                }
                RuzuMascotState.Shield -> {
                    eyeScaleY.snapTo(1f)
                    gazeX.snapTo(0f)
                    gazeY.snapTo(0f)
                    happyArc.snapTo(0f)
                    smileDepth.snapTo(14f)
                }
                RuzuMascotState.Happy -> {
                    eyeScaleY.snapTo(1f)
                    gazeX.snapTo(0f)
                    gazeY.snapTo(0f)
                    happyArc.snapTo(1f)
                    smileDepth.snapTo(40f)
                    delay(600)
                    happyArc.animateTo(0f, tween(180))
                    smileDepth.animateTo(25f, tween(180))
                }
            }
            return@LaunchedEffect
        }

        // Explicitly reset all channels that the target state does not overwrite so interrupted
        // hops, tilts, scales, or gaze offsets never leak across state transitions.
        launch { happyArc.animateTo(if (state == RuzuMascotState.Happy) 1f else 0f, RuzuMotion.effectsFast()) }
        if (state != RuzuMascotState.Launch && state != RuzuMascotState.Happy) {
            launch { stateOffsetY.animateTo(0f, RuzuMotion.spatialDefault()) }
        }
        if (state != RuzuMascotState.Happy) {
            launch { stateScaleX.animateTo(1f, RuzuMotion.spatialDefault()) }
            launch { stateScaleY.animateTo(1f, RuzuMotion.spatialDefault()) }
        }
        if (state != RuzuMascotState.Browsing && state != RuzuMascotState.Listening) {
            launch { stateTilt.animateTo(0f, RuzuMotion.spatialDefault()) }
        }
        if (state != RuzuMascotState.Listening && state != RuzuMascotState.Speaking) {
            launch { eyeScaleY.animateTo(1f, RuzuMotion.effectsFast()) }
        }
        if (state != RuzuMascotState.Thinking && state != RuzuMascotState.Browsing) {
            launch { gazeX.animateTo(0f, RuzuMotion.spatialDefault()) }
            launch { gazeY.animateTo(0f, RuzuMotion.spatialDefault()) }
        }

        when (state) {
            RuzuMascotState.Idle -> {
                launch { smileDepth.animateTo(25f, RuzuMotion.effectsDefault()) }

                // Randomized organic blink
                launch {
                    while (isActive) {
                        delay(Random.nextLong(3200L, 5800L))
                        eyeScaleY.animateTo(0.10f, tween(65))
                        eyeScaleY.animateTo(1f, tween(95))
                        if (Random.nextFloat() < 0.15f) {
                            delay(110L)
                            eyeScaleY.animateTo(0.10f, tween(60))
                            eyeScaleY.animateTo(1f, tween(90))
                        }
                    }
                }
                // Subtle occasional micro-glance
                launch {
                    while (isActive) {
                        delay(Random.nextLong(8000L, 14000L))
                        val tx = if (Random.nextBoolean()) 12f else -12f
                        val ty = Random.nextInt(-5, 4).toFloat()
                        launch { gazeX.animateTo(tx, RuzuMotion.spatialDefault()) }
                        gazeY.animateTo(ty, RuzuMotion.spatialDefault())
                        delay(Random.nextLong(700L, 1100L))
                        launch { gazeX.animateTo(0f, RuzuMotion.spatialDefault()) }
                        gazeY.animateTo(0f, RuzuMotion.spatialDefault())
                    }
                }
            }

            RuzuMascotState.Launch -> {
                sealScale.snapTo(0.86f)
                stateOffsetY.snapTo(18f)
                smileDepth.snapTo(12f)
                launch {
                    sealScale.animateTo(1f, RuzuMotion.playfulBounce())
                }
                launch {
                    stateOffsetY.animateTo(-10f, tween(170, easing = FastOutSlowInEasing))
                    stateOffsetY.animateTo(0f, RuzuMotion.playfulBounce())
                }
                launch {
                    bloomProgress.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
                }
                launch {
                    delay(110L)
                    smileDepth.animateTo(32f, tween(160))
                    delay(180L)
                    smileDepth.animateTo(25f, tween(180))
                }
                delay(220L)
                leftEyeWink.animateTo(0.12f, tween(65))
                delay(90L)
                leftEyeWink.animateTo(1f, tween(100))
            }

            RuzuMascotState.Thinking -> {
                launch { smileDepth.animateTo(10f, RuzuMotion.effectsDefault()) }
                launch {
                    while (isActive) {
                        delay(Random.nextLong(2800L, 4400L))
                        eyeScaleY.animateTo(0.10f, tween(70))
                        eyeScaleY.animateTo(1f, tween(100))
                    }
                }
                // Soft upward-right thoughtful gaze drift
                launch {
                    while (isActive) {
                        launch { gazeX.animateTo(18f, tween(1200, easing = FastOutSlowInEasing)) }
                        gazeY.animateTo(-14f, tween(1200, easing = FastOutSlowInEasing))
                        delay(600L)
                        launch { gazeX.animateTo(10f, tween(1200, easing = FastOutSlowInEasing)) }
                        gazeY.animateTo(-16f, tween(1200, easing = FastOutSlowInEasing))
                        delay(500L)
                    }
                }
            }

            RuzuMascotState.Browsing -> {
                launch { smileDepth.animateTo(18f, RuzuMotion.effectsDefault()) }
                launch {
                    while (isActive) {
                        // Scan left
                        launch { gazeX.animateTo(-26f, RuzuMotion.spatialDefault()) }
                        launch { gazeY.animateTo(-4f, RuzuMotion.spatialDefault()) }
                        stateTilt.animateTo(-3f, RuzuMotion.spatialDefault())
                        delay(550L)
                        // Scan right
                        launch { gazeX.animateTo(26f, RuzuMotion.spatialDefault()) }
                        launch { gazeY.animateTo(-4f, RuzuMotion.spatialDefault()) }
                        stateTilt.animateTo(3f, RuzuMotion.spatialDefault())
                        delay(550L)
                        // Center + quick blink
                        launch { gazeX.animateTo(0f, RuzuMotion.spatialFast()) }
                        launch { gazeY.animateTo(0f, RuzuMotion.spatialFast()) }
                        stateTilt.animateTo(0f, RuzuMotion.spatialFast())
                        eyeScaleY.animateTo(0.10f, tween(60))
                        eyeScaleY.animateTo(1f, tween(85))
                        delay(420L)
                    }
                }
            }

            RuzuMascotState.Listening -> {
                launch { stateTilt.animateTo(-3f, RuzuMotion.spatialDefault()) }
                launch { gazeY.animateTo(-4f, RuzuMotion.spatialDefault()) }
                launch { smileDepth.animateTo(22f, RuzuMotion.effectsDefault()) }
                launch { eyeScaleY.animateTo(1.08f, RuzuMotion.spatialFast()) }
                launch {
                    while (isActive) {
                        delay(Random.nextLong(3500L, 5200L))
                        eyeScaleY.animateTo(0.12f, tween(65))
                        eyeScaleY.animateTo(1.08f, tween(95))
                    }
                }
            }

            RuzuMascotState.Speaking -> {
                launch { eyeScaleY.animateTo(0.94f, RuzuMotion.effectsDefault()) }
                // Speech cadence smile modulation
                launch {
                    while (isActive) {
                        smileDepth.animateTo(34f, tween(130, easing = FastOutSlowInEasing))
                        smileDepth.animateTo(16f, tween(130, easing = FastOutSlowInEasing))
                    }
                }
                launch {
                    while (isActive) {
                        delay(Random.nextLong(3400L, 5000L))
                        eyeScaleY.animateTo(0.12f, tween(65))
                        eyeScaleY.animateTo(0.94f, tween(90))
                    }
                }
            }

            RuzuMascotState.Shield -> {
                // Composed, rock-steady, reassuring — ZERO bounce or tilt
                launch { smileDepth.animateTo(14f, RuzuMotion.effectsDefault()) }
                launch {
                    while (isActive) {
                        delay(Random.nextLong(5000L, 7000L))
                        eyeScaleY.animateTo(0.12f, tween(90))
                        eyeScaleY.animateTo(1f, tween(120))
                    }
                }
            }

            RuzuMascotState.Happy -> {
                launch { smileDepth.animateTo(40f, tween(110)) }
                launch {
                    sparkleProgress.animateTo(1f, tween(640, easing = FastOutSlowInEasing))
                }
                // Anticipation squash
                launch { stateScaleX.animateTo(1.08f, tween(90)) }
                stateScaleY.animateTo(0.92f, tween(90))
                // Elastic hop + stretch
                launch { stateOffsetY.animateTo(-38f, tween(140, easing = FastOutSlowInEasing)) }
                launch { stateScaleX.animateTo(0.95f, tween(140)) }
                stateScaleY.animateTo(1.06f, tween(140))
                // Spring settle
                launch { stateOffsetY.animateTo(0f, RuzuMotion.playfulBounce()) }
                launch { stateScaleX.animateTo(1f, RuzuMotion.playfulBounce()) }
                launch { stateScaleY.animateTo(1f, RuzuMotion.playfulBounce()) }
                delay(320L)
                launch { happyArc.animateTo(0f, tween(180)) }
                smileDepth.animateTo(25f, tween(200))
            }
        }
    }

    // Continuous smooth ambient cycle stored as State<Float> handles and read ONLY inside Canvas
    // (zero per-frame recompositions; skipped entirely under Reduce Motion or micro static Idle)
    val bobState: State<Float>?
    val thinkingTiltState: State<Float>?
    val scaleState: State<Float>?
    val ambientPhaseState: State<Float>?

    if (freezeAnimations) {
        bobState = null
        thinkingTiltState = null
        scaleState = null
        ambientPhaseState = null
    } else {
        val transition = rememberInfiniteTransition(label = "ruzuMascotCycle")
        val bobDuration = when (state) {
            RuzuMascotState.Idle -> 2600
            RuzuMascotState.Thinking -> 900
            RuzuMascotState.Browsing -> 750
            RuzuMascotState.Listening -> 650
            RuzuMascotState.Speaking -> 520
            RuzuMascotState.Shield -> 3200
            RuzuMascotState.Launch, RuzuMascotState.Happy -> 2400
        }
        val bobAmp = when (state) {
            RuzuMascotState.Idle -> -14f
            RuzuMascotState.Thinking -> -22f
            RuzuMascotState.Browsing -> -18f
            RuzuMascotState.Listening -> -6f
            RuzuMascotState.Speaking -> -12f
            RuzuMascotState.Shield, RuzuMascotState.Launch, RuzuMascotState.Happy -> 0f
        }
        bobState = if (bobAmp != 0f) {
            transition.animateFloat(
                initialValue = 0f,
                targetValue = bobAmp,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = bobDuration, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "ruzuBob"
            )
        } else {
            null
        }
        thinkingTiltState = if (state == RuzuMascotState.Thinking) {
            transition.animateFloat(
                initialValue = -4.5f,
                targetValue = 4.5f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "ruzuThinkTilt"
            )
        } else {
            null
        }
        val rawScaleAmp = when (state) {
            RuzuMascotState.Idle -> 1.015f
            RuzuMascotState.Listening -> 1.04f
            RuzuMascotState.Speaking -> 1.02f
            RuzuMascotState.Shield -> 1.012f
            else -> 1f
        }
        scaleState = if (rawScaleAmp != 1f) {
            transition.animateFloat(
                initialValue = 1f,
                targetValue = rawScaleAmp,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = bobDuration, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "ruzuBreathScale"
            )
        } else {
            null
        }
        val needsAmbientPhase = size > 22.dp && (
            state == RuzuMascotState.Shield ||
                state == RuzuMascotState.Listening ||
                state == RuzuMascotState.Browsing ||
                (state == RuzuMascotState.Thinking && size >= 32.dp)
            )
        ambientPhaseState = if (needsAmbientPhase) {
            transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = when (state) {
                            RuzuMascotState.Shield -> 3600
                            RuzuMascotState.Listening -> 1500
                            RuzuMascotState.Browsing -> 2000
                            else -> 2400
                        },
                        easing = LinearEasing
                    ),
                    repeatMode = RepeatMode.Restart
                ),
                label = "ruzuAmbientPhase"
            )
        } else {
            null
        }
    }

    val clickableModifier = if (interactiveTapWiggle || onTap != null) {
        modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null
        ) {
            if (interactiveTapWiggle) {
                haptics.tap()
                tapCounter += 1
            }
            onTap?.invoke()
        }
    } else {
        modifier
    }

    val showAccessories = size > 22.dp
    val showOrbitDots = size >= 32.dp && !reduceMotion

    Canvas(
        modifier = clickableModifier
            .size(size)
            .graphicsLayer {
                scaleX = sealScale.value
                scaleY = sealScale.value
            }
    ) {
        val cycleBob = bobState?.value ?: 0f
        val cycleTilt = thinkingTiltState?.value ?: 0f
        val cycleScale = scaleState?.value ?: 1f
        val ambientPhase = ambientPhaseState?.value ?: 0f

        val w = this.size.width
        val h = this.size.height
        val baseS = minOf(w, h) / 1000f
        val center = Offset(w / 2f, h / 2f)

        // 1. Ambient Halo / State Accessories (behind seal/body, skipped at micro sizes)
        if (showAccessories) {
            when (state) {
                RuzuMascotState.Launch -> {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(accentColor.copy(alpha = 0.12f), Color.Transparent),
                            center = center,
                            radius = minOf(w, h) * 0.62f
                        ),
                        radius = minOf(w, h) * 0.62f,
                        center = center
                    )
                    val bp = bloomProgress.value
                    if (bp > 0.01f && bp < 0.99f) {
                        val ringRadius = (minOf(w, h) * 0.46f) * (0.85f + 0.48f * bp)
                        drawCircle(
                            color = accentColor.copy(alpha = 0.30f * (1f - bp)),
                            radius = ringRadius,
                            center = center,
                            style = Stroke(width = (w * 0.036f).coerceAtLeast(1.5f))
                        )
                    }
                }
                RuzuMascotState.Listening -> {
                    val strokeW = (w * 0.032f).coerceAtLeast(1.5f)
                    if (reduceMotion) {
                        drawCircle(
                            color = positiveColor.copy(alpha = 0.28f),
                            radius = minOf(w, h) * 0.55f,
                            center = center,
                            style = Stroke(width = strokeW)
                        )
                    } else {
                        for (ring in 0..1) {
                            val p = (ambientPhase + ring * 0.5f) % 1f
                            val radius = minOf(w, h) * (0.48f + 0.20f * p)
                            drawCircle(
                                color = positiveColor.copy(alpha = 0.40f * (1f - p)),
                                radius = radius,
                                center = center,
                                style = Stroke(width = strokeW)
                            )
                        }
                    }
                }
                RuzuMascotState.Shield -> {
                    val strokeW = (w * 0.038f).coerceAtLeast(1.8f)
                    val ringRadius = minOf(w, h) * 0.54f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(accentColor.copy(alpha = 0.10f), Color.Transparent),
                            center = center,
                            radius = ringRadius
                        ),
                        radius = ringRadius,
                        center = center
                    )
                    drawCircle(
                        color = accentColor.copy(alpha = 0.30f),
                        radius = ringRadius,
                        center = center,
                        style = Stroke(width = strokeW)
                    )
                    if (!reduceMotion) {
                        val sweepStart = ambientPhase * 360f
                        drawArc(
                            color = accentColor.copy(alpha = 0.85f),
                            startAngle = sweepStart,
                            sweepAngle = 80f,
                            useCenter = false,
                            topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                            size = Size(ringRadius * 2f, ringRadius * 2f),
                            style = Stroke(width = strokeW, cap = StrokeCap.Round)
                        )
                    }
                }
                RuzuMascotState.Thinking -> {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(positiveColor.copy(alpha = 0.16f), Color.Transparent),
                            center = center,
                            radius = minOf(w, h) * 0.62f
                        ),
                        radius = minOf(w, h) * 0.62f,
                        center = center
                    )
                    if (showOrbitDots) {
                        val orbitR = minOf(w, h) * 0.56f
                        val dotR = (w * 0.042f).coerceIn(2f, 5f)
                        for (i in 0..2) {
                            val angleRad = (ambientPhase * 2.0 * PI) + (i * 2.0 * PI / 3.0)
                            val dx = center.x + (cos(angleRad) * orbitR).toFloat()
                            val dy = center.y + (sin(angleRad) * orbitR).toFloat()
                            drawCircle(
                                color = positiveColor.copy(alpha = 0.45f + 0.35f * ((i + 1) / 3f)),
                                radius = dotR,
                                center = Offset(dx, dy)
                            )
                        }
                    }
                }
                RuzuMascotState.Browsing -> {
                    val strokeW = (w * 0.035f).coerceAtLeast(1.5f)
                    val ringR = minOf(w, h) * 0.55f
                    if (reduceMotion) {
                        drawCircle(
                            color = positiveColor.copy(alpha = 0.30f),
                            radius = ringR,
                            center = center,
                            style = Stroke(width = strokeW)
                        )
                    } else {
                        drawArc(
                            color = positiveColor.copy(alpha = 0.65f),
                            startAngle = ambientPhase * 360f,
                            sweepAngle = 90f,
                            useCenter = false,
                            topLeft = Offset(center.x - ringR, center.y - ringR),
                            size = Size(ringR * 2f, ringR * 2f),
                            style = Stroke(width = strokeW, cap = StrokeCap.Round)
                        )
                    }
                }
                RuzuMascotState.Speaking -> {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(positiveColor.copy(alpha = 0.18f), Color.Transparent),
                            center = center,
                            radius = minOf(w, h) * 0.60f
                        ),
                        radius = minOf(w, h) * 0.60f,
                        center = center
                    )
                }
                RuzuMascotState.Happy -> {
                    val sp = sparkleProgress.value
                    if (!reduceMotion && sp > 0.02f && sp < 0.98f) {
                        val sparkAngles = listOf(-135.0, -45.0, -90.0)
                        val sparkColors = listOf(positiveColor, accentColor, positiveColor)
                        sparkAngles.forEachIndexed { idx, deg ->
                            val rad = deg * PI / 180.0
                            val dist = minOf(w, h) * (0.42f + 0.30f * sp)
                            val sxPos = center.x + (cos(rad) * dist).toFloat()
                            val syPos = center.y + (sin(rad) * dist).toFloat()
                            drawCircle(
                                color = sparkColors[idx].copy(alpha = (1f - sp) * 0.9f),
                                radius = (w * 0.048f * (1f - sp * 0.4f)).coerceAtLeast(2f),
                                center = Offset(sxPos, syPos)
                            )
                        }
                    }
                }
                RuzuMascotState.Idle -> {
                    if (!showSealBackground) {
                        val idleGlowAlpha = if (size >= 60.dp) 0.10f else 0.06f
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(accentColor.copy(alpha = idleGlowAlpha), Color.Transparent),
                                center = center,
                                radius = minOf(w, h) * 0.60f
                            ),
                            radius = minOf(w, h) * 0.60f,
                            center = center
                        )
                    }
                }
            }
        }

        // 2. Hanko Vermilion Seal Backing (reserved strictly for explicit launcher-style previews)
        if (showSealBackground) {
            val radius = 224f * baseS
            drawRoundRect(
                color = RuzuSeal,
                topLeft = Offset.Zero,
                size = Size(w, h),
                cornerRadius = CornerRadius(radius, radius)
            )
        }

        // 3. Official 1000x1000 House Mascot Rig
        // Give Shield state slightly extra breathing room inside its circular protective ring.
        val scale = when {
            showSealBackground -> baseS
            state == RuzuMascotState.Shield && showAccessories -> minOf(w, h) / 720f
            else -> minOf(w, h) / 620f
        }
        val ox = if (showSealBackground) 0f else (w - 1000f * scale) / 2f
        val oy = if (showSealBackground) 0f else (h - 976f * scale) / 2f
        val totalYShift = (cycleBob + stateOffsetY.value) * scale
        val totalTilt = cycleTilt + stateTilt.value + wiggleTilt.value
        val totalScaleX = stateScaleX.value * cycleScale
        val totalScaleY = stateScaleY.value * (if (state == RuzuMascotState.Speaking) (2f - cycleScale) else cycleScale)

        fun sx(x: Float) = ox + x * scale
        fun sy(y: Float) = oy + y * scale + totalYShift

        val pivot = Offset(sx(500f), sy(700f))

        withTransform({
            rotate(degrees = totalTilt, pivot = pivot)
            scale(scaleX = totalScaleX, scaleY = totalScaleY, pivot = pivot)
        }) {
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

            // Eyes with organic gaze & catchlight parallax
            val gx = gazeX.value
            val gy = gazeY.value
            val eyeRx = 36f * scale
            val baseEyeRy = 40f * scale
            val leftEyeRy = baseEyeRy * eyeScaleY.value * leftEyeWink.value
            val rightEyeRy = baseEyeRy * eyeScaleY.value
            val leftEyeCx = sx(379f + gx)
            val rightEyeCx = sx(621f + gx)
            val eyeCy = sy(477f + gy)

            if (happyArc.value > 0.5f) {
                val arcStroke = Stroke(width = 22f * scale, cap = StrokeCap.Round)
                val leftArc = Path().apply {
                    moveTo(leftEyeCx - eyeRx, eyeCy + 8f * scale)
                    cubicTo(
                        leftEyeCx - eyeRx * 0.45f, eyeCy - 34f * scale,
                        leftEyeCx + eyeRx * 0.45f, eyeCy - 34f * scale,
                        leftEyeCx + eyeRx, eyeCy + 8f * scale
                    )
                }
                val rightArc = Path().apply {
                    moveTo(rightEyeCx - eyeRx, eyeCy + 8f * scale)
                    cubicTo(
                        rightEyeCx - eyeRx * 0.45f, eyeCy - 34f * scale,
                        rightEyeCx + eyeRx * 0.45f, eyeCy - 34f * scale,
                        rightEyeCx + eyeRx, eyeCy + 8f * scale
                    )
                }
                drawPath(path = leftArc, color = faceColor, style = arcStroke)
                drawPath(path = rightArc, color = faceColor, style = arcStroke)
            } else {
                drawOval(
                    color = faceColor,
                    topLeft = Offset(leftEyeCx - eyeRx, eyeCy - leftEyeRy),
                    size = Size(eyeRx * 2f, leftEyeRy * 2f)
                )
                drawOval(
                    color = faceColor,
                    topLeft = Offset(rightEyeCx - eyeRx, eyeCy - rightEyeRy),
                    size = Size(eyeRx * 2f, rightEyeRy * 2f)
                )

                val catchPx = (gx * 1.15f).coerceIn(-22f, 22f)
                val catchPy = (gy * 1.15f).coerceIn(-16f, 16f)
                if (eyeScaleY.value * leftEyeWink.value > 0.5f) {
                    drawCircle(
                        color = catchlightColor,
                        radius = 11.5f * scale,
                        center = Offset(sx(371f + catchPx), sy(458f + catchPy))
                    )
                }
                if (eyeScaleY.value > 0.5f) {
                    drawCircle(
                        color = catchlightColor,
                        radius = 11.5f * scale,
                        center = Offset(sx(613f + catchPx), sy(458f + catchPy))
                    )
                }
            }

            // Expressive Smile
            val smileCurve = (smileDepth.value + wiggleSmileBoost.value).coerceIn(4f, 44f)
            val smileY = 522f + (gy * 0.25f)
            val smileControlY = smileY + smileCurve
            val smilePath = Path().apply {
                moveTo(sx(454f + gx * 0.35f), sy(smileY))
                cubicTo(
                    sx(472f + gx * 0.35f), sy(smileControlY),
                    sx(528f + gx * 0.35f), sy(smileControlY),
                    sx(546f + gx * 0.35f), sy(smileY)
                )
            }
            drawPath(
                path = smilePath,
                color = faceColor,
                style = Stroke(width = 20f * scale, cap = StrokeCap.Round)
            )
        }
    }
}

/**
 * Compact header brand badge combining the free-standing Ruzu mascot with an integrated
 * connection status indicator at bottom-right. Status pulse is deferred to graphicsLayer
 * for zero per-frame recomposition.
 */
@Composable
fun RuzuSealBadge(
    size: Dp = 30.dp,
    state: RuzuMascotState = RuzuMascotState.Idle,
    statusColor: Color? = null,
    isPulsingStatus: Boolean = false,
    onTap: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalRuzuReduceMotion.current
    val pulseAlphaState: State<Float>? = if (isPulsingStatus && !reduceMotion) {
        val transition = rememberInfiniteTransition(label = "sealStatusPulse")
        transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "sealStatusAlpha"
        )
    } else {
        null
    }

    Box(modifier = modifier.size(size)) {
        RuzuMascot(
            size = size,
            state = state,
            showSealBackground = false,
            onTap = onTap
        )
        if (statusColor != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 1.dp, y = 1.dp)
                    .size(11.dp)
                    .clip(CircleShape)
                    .background(DotBg)
                    .border(width = 2.dp, color = DotBg, shape = CircleShape)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(7.dp)
                        .graphicsLayer { alpha = pulseAlphaState?.value ?: 1f }
                        .clip(CircleShape)
                        .background(statusColor)
                )
            }
        }
    }
}

/**
 * Backward-compatible wrapper delegating to [RuzuMascot].
 */
@Composable
fun RuzuOrb(
    size: Dp = 44.dp,
    thinking: Boolean = false,
    showSealBackground: Boolean = false,
    modifier: Modifier = Modifier
) {
    RuzuMascot(
        size = size,
        state = if (thinking) RuzuMascotState.Thinking else RuzuMascotState.Idle,
        showSealBackground = showSealBackground,
        modifier = modifier
    )
}
