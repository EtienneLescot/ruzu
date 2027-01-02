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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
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
private val MascotBlushLight = Color(0xFFFF9F89)
private val MascotBlushDark = Color(0xFFF28B76)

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
 * Official vectorized Ruzu mascot with Option B2 free-standing palette, bold cartoon kawaii
 * proportions (`rigScale = minDim / 560f`, generous eyes/brows/mouth/cheeks), 8 immediately
 * recognizable facial expressions (`Idle`, `Launch`, `Thinking`, `Browsing`, `Listening`,
 * `Speaking`, `Shield`, `Happy`), draw-phase deferred animations (zero per-frame recompositions),
 * lightweight static micro-idle avatars (`size <= 20.dp && Idle`), and strict
 * [LocalRuzuReduceMotion] accessibility fallback.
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
    val blushColor = if (palette.isDark) MascotBlushDark else MascotBlushLight
    val blushBaseAlpha = if (palette.isDark) 0.30f else 0.46f
    val blushPeakAlpha = if (palette.isDark) 0.68f else 0.76f
    val positiveColor = palette.positive
    val accentColor = palette.accent

    val showAccessories = size > 22.dp
    val showKawaiiDetails = size >= 28.dp
    val showOrbitDots = size >= 28.dp && !reduceMotion

    // Micro historical avatars stay battery-friendly & static while Idle,
    // waking immediately when state transitions (e.g., to Speaking).
    val isMicroStaticIdle = size <= 20.dp && state == RuzuMascotState.Idle && !interactiveTapWiggle
    val freezeAnimations = reduceMotion || isMicroStaticIdle

    // Dynamic animatable rig channels (read ONLY in Canvas / graphicsLayer draw phase)
    val eyeScaleY = remember { Animatable(1f) }
    val leftEyeWink = remember { Animatable(1f) }
    val gazeX = remember { Animatable(0f) }
    val gazeY = remember { Animatable(0f) }
    val happyArc = remember { Animatable(0f) }
    val openMouth = remember { Animatable(0f) }
    val mouthOMode = remember { Animatable(0f) }
    val speakingMouth = remember { Animatable(0f) }
    val thinkBrow = remember { Animatable(0f) }
    val shieldBrow = remember { Animatable(0f) }
    val smileDepth = remember { Animatable(28f) }
    val stateOffsetY = remember { Animatable(0f) }
    val stateTilt = remember { Animatable(0f) }
    val stateScaleX = remember { Animatable(1f) }
    val stateScaleY = remember { Animatable(1f) }
    val sealScale = remember { Animatable(1f) }
    val bloomProgress = remember { Animatable(0f) }
    val sparkleProgress = remember { Animatable(0f) }

    // Cartoon kawaii tap wiggle easter egg
    val wiggleTilt = remember { Animatable(0f) }
    val wiggleSmileBoost = remember { Animatable(0f) }
    val wiggleJoy = remember { Animatable(0f) }
    val wiggleSparkle = remember { Animatable(0f) }
    var tapCounter by remember { mutableIntStateOf(0) }

    LaunchedEffect(tapCounter, reduceMotion) {
        if (tapCounter == 0) return@LaunchedEffect
        if (reduceMotion) {
            wiggleSmileBoost.snapTo(12f)
            delay(360)
            wiggleSmileBoost.snapTo(0f)
            return@LaunchedEffect
        }
        wiggleSparkle.snapTo(0f)
        launch {
            wiggleJoy.animateTo(1f, tween(90))
            delay(320)
            wiggleJoy.animateTo(0f, tween(160))
        }
        launch {
            wiggleSparkle.animateTo(1f, tween(560, easing = FastOutSlowInEasing))
            wiggleSparkle.snapTo(0f)
        }
        launch {
            wiggleSmileBoost.animateTo(14f, tween(80))
            delay(280)
            wiggleSmileBoost.animateTo(0f, tween(160))
        }
        wiggleTilt.animateTo(-9f, tween(80, easing = FastOutSlowInEasing))
        wiggleTilt.animateTo(8.5f, tween(110, easing = FastOutSlowInEasing))
        wiggleTilt.animateTo(-4f, tween(95, easing = FastOutSlowInEasing))
        wiggleTilt.animateTo(0f, RuzuMotion.playfulBounce(reduceMotion = false))
    }

    // State-driven organic choreography across all 8 distinct expressions
    LaunchedEffect(state, freezeAnimations) {
        bloomProgress.snapTo(0f)
        sparkleProgress.snapTo(0f)
        sealScale.snapTo(1f)

        if (freezeAnimations) {
            stateOffsetY.snapTo(0f)
            stateScaleX.snapTo(1f)
            stateScaleY.snapTo(1f)
            when (state) {
                RuzuMascotState.Idle, RuzuMascotState.Launch -> {
                    eyeScaleY.snapTo(1f)
                    leftEyeWink.snapTo(1f)
                    gazeX.snapTo(0f)
                    gazeY.snapTo(0f)
                    happyArc.snapTo(0f)
                    openMouth.snapTo(0f)
                    mouthOMode.snapTo(0f)
                    speakingMouth.snapTo(0f)
                    thinkBrow.snapTo(0f)
                    shieldBrow.snapTo(0f)
                    stateTilt.snapTo(0f)
                    smileDepth.snapTo(28f)
                }
                RuzuMascotState.Thinking -> {
                    eyeScaleY.snapTo(1f)
                    leftEyeWink.snapTo(0.82f)
                    gazeX.snapTo(36f)
                    gazeY.snapTo(-26f)
                    happyArc.snapTo(0f)
                    openMouth.snapTo(0f)
                    mouthOMode.snapTo(1f)
                    speakingMouth.snapTo(0f)
                    thinkBrow.snapTo(1f)
                    shieldBrow.snapTo(0f)
                    stateTilt.snapTo(3.5f)
                    smileDepth.snapTo(8f)
                }
                RuzuMascotState.Browsing -> {
                    eyeScaleY.snapTo(1.08f)
                    leftEyeWink.snapTo(1f)
                    gazeX.snapTo(-36f)
                    gazeY.snapTo(-4f)
                    happyArc.snapTo(0f)
                    openMouth.snapTo(0f)
                    mouthOMode.snapTo(0.85f)
                    speakingMouth.snapTo(0f)
                    thinkBrow.snapTo(0f)
                    shieldBrow.snapTo(0f)
                    stateTilt.snapTo(-3f)
                    smileDepth.snapTo(14f)
                }
                RuzuMascotState.Listening -> {
                    eyeScaleY.snapTo(1.16f)
                    leftEyeWink.snapTo(1f)
                    gazeX.snapTo(0f)
                    gazeY.snapTo(-6f)
                    happyArc.snapTo(0f)
                    openMouth.snapTo(0.45f)
                    mouthOMode.snapTo(0f)
                    speakingMouth.snapTo(0f)
                    thinkBrow.snapTo(0f)
                    shieldBrow.snapTo(0f)
                    stateTilt.snapTo(-5.5f)
                    smileDepth.snapTo(36f)
                }
                RuzuMascotState.Speaking -> {
                    eyeScaleY.snapTo(0.96f)
                    leftEyeWink.snapTo(1f)
                    gazeX.snapTo(0f)
                    gazeY.snapTo(0f)
                    happyArc.snapTo(0f)
                    openMouth.snapTo(0f)
                    mouthOMode.snapTo(0f)
                    speakingMouth.snapTo(0.78f)
                    thinkBrow.snapTo(0f)
                    shieldBrow.snapTo(0f)
                    stateTilt.snapTo(0f)
                    smileDepth.snapTo(30f)
                }
                RuzuMascotState.Shield -> {
                    eyeScaleY.snapTo(0.96f)
                    leftEyeWink.snapTo(1f)
                    gazeX.snapTo(0f)
                    gazeY.snapTo(0f)
                    happyArc.snapTo(0f)
                    openMouth.snapTo(0f)
                    mouthOMode.snapTo(0f)
                    speakingMouth.snapTo(0f)
                    thinkBrow.snapTo(0f)
                    shieldBrow.snapTo(1f)
                    stateTilt.snapTo(0f)
                    smileDepth.snapTo(4f)
                }
                RuzuMascotState.Happy -> {
                    eyeScaleY.snapTo(1f)
                    leftEyeWink.snapTo(1f)
                    gazeX.snapTo(0f)
                    gazeY.snapTo(0f)
                    happyArc.snapTo(1f)
                    openMouth.snapTo(1f)
                    mouthOMode.snapTo(0f)
                    speakingMouth.snapTo(0f)
                    thinkBrow.snapTo(0f)
                    shieldBrow.snapTo(0f)
                    stateTilt.snapTo(0f)
                    smileDepth.snapTo(42f)
                    delay(600)
                    launch { openMouth.animateTo(0f, tween(180)) }
                    happyArc.animateTo(0f, tween(180))
                    smileDepth.animateTo(28f, tween(180))
                }
            }
            return@LaunchedEffect
        }

        // Explicitly reset all un-driven channels on state transitions so nothing leaks across states.
        if (state != RuzuMascotState.Happy && state != RuzuMascotState.Launch) {
            launch { happyArc.animateTo(0f, RuzuMotion.effectsFast()) }
            launch { stateOffsetY.animateTo(0f, RuzuMotion.spatialDefault()) }
            launch { stateScaleX.animateTo(1f, RuzuMotion.spatialDefault()) }
            launch { stateScaleY.animateTo(1f, RuzuMotion.spatialDefault()) }
        }
        if (state != RuzuMascotState.Happy &&
            state != RuzuMascotState.Launch &&
            state != RuzuMascotState.Listening
        ) {
            launch { openMouth.animateTo(0f, RuzuMotion.effectsFast()) }
        }
        if (state != RuzuMascotState.Thinking && state != RuzuMascotState.Browsing) {
            launch { mouthOMode.animateTo(0f, RuzuMotion.effectsFast()) }
            launch { gazeX.animateTo(0f, RuzuMotion.spatialDefault()) }
            launch { gazeY.animateTo(0f, RuzuMotion.spatialDefault()) }
        }
        if (state != RuzuMascotState.Thinking) {
            launch { leftEyeWink.animateTo(1f, RuzuMotion.effectsFast()) }
            launch { thinkBrow.animateTo(0f, RuzuMotion.effectsFast()) }
        }
        if (state != RuzuMascotState.Shield) {
            launch { shieldBrow.animateTo(0f, RuzuMotion.effectsFast()) }
        }
        if (state != RuzuMascotState.Speaking) {
            launch { speakingMouth.animateTo(0f, RuzuMotion.effectsFast()) }
        }
        if (state != RuzuMascotState.Browsing &&
            state != RuzuMascotState.Listening &&
            state != RuzuMascotState.Launch &&
            state != RuzuMascotState.Happy
        ) {
            launch { stateTilt.animateTo(0f, RuzuMotion.spatialDefault()) }
        }
        if (state != RuzuMascotState.Listening &&
            state != RuzuMascotState.Browsing &&
            state != RuzuMascotState.Speaking &&
            state != RuzuMascotState.Shield
        ) {
            launch { eyeScaleY.animateTo(1f, RuzuMotion.effectsFast()) }
        }

        when (state) {
            RuzuMascotState.Idle -> {
                launch { smileDepth.animateTo(28f, RuzuMotion.effectsDefault()) }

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
                        val tx = if (Random.nextBoolean()) 14f else -14f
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
                // Snappy 1.12s cartoon kawaii launch choreography:
                // 0.00-0.22s anticipation squish -> 0.22-0.82s elastic high hop + +/-9deg joy wiggle
                // + ^ ^ eyes + open D smile + peach tongue + 3 stars + 3 joy ticks ->
                // 0.82-1.12s springy jelly wobble landing + happy blink!
                happyArc.snapTo(0f)
                openMouth.snapTo(0f)
                smileDepth.snapTo(28f)
                stateOffsetY.snapTo(0f)
                stateTilt.snapTo(0f)
                stateScaleX.snapTo(1f)
                stateScaleY.snapTo(1f)

                // Phase 1 (0..220ms): juicy anticipation squish
                eyeScaleY.snapTo(1f)
                gazeX.snapTo(0f)
                gazeY.snapTo(0f)
                launch { stateScaleX.animateTo(1.16f, tween(210, easing = FastOutSlowInEasing)) }
                launch { stateScaleY.animateTo(0.85f, tween(210, easing = FastOutSlowInEasing)) }
                launch { stateOffsetY.animateTo(12f, tween(210, easing = FastOutSlowInEasing)) }
                launch { stateTilt.animateTo(-2.5f, tween(210, easing = FastOutSlowInEasing)) }
                delay(150L)
                launch { happyArc.animateTo(1f, tween(70)) }
                delay(70L)

                // Phase 2 (220..820ms): elastic high hop + mid-air stretch + +/-9deg joy wiggle
                launch { openMouth.animateTo(1f, tween(80)) }
                launch { bloomProgress.animateTo(1f, tween(560, easing = FastOutSlowInEasing)) }
                launch { sparkleProgress.animateTo(1f, tween(600, easing = FastOutSlowInEasing)) }
                launch {
                    stateOffsetY.animateTo(-34f, tween(260, easing = FastOutSlowInEasing))
                    stateOffsetY.animateTo(0f, tween(320, easing = FastOutSlowInEasing))
                }
                launch {
                    stateScaleX.animateTo(0.93f, tween(130, easing = FastOutSlowInEasing))
                    stateScaleX.animateTo(1.03f, tween(220, easing = FastOutSlowInEasing))
                    stateScaleX.animateTo(0.94f, tween(230, easing = FastOutSlowInEasing))
                }
                launch {
                    stateScaleY.animateTo(1.09f, tween(130, easing = FastOutSlowInEasing))
                    stateScaleY.animateTo(0.98f, tween(220, easing = FastOutSlowInEasing))
                    stateScaleY.animateTo(1.07f, tween(230, easing = FastOutSlowInEasing))
                }
                launch {
                    stateTilt.animateTo(9f, tween(180, easing = FastOutSlowInEasing))
                    stateTilt.animateTo(-9f, tween(200, easing = FastOutSlowInEasing))
                    stateTilt.animateTo(3.5f, tween(180, easing = FastOutSlowInEasing))
                }
                delay(540L)
                launch { openMouth.animateTo(0f, tween(80)) }
                delay(60L)

                // Phase 3 (820..1120ms): springy jelly wobble landing + glossy eyes + quick happy blink
                launch { happyArc.animateTo(0f, tween(90)) }
                launch { smileDepth.animateTo(28f, tween(140)) }
                launch { stateTilt.animateTo(0f, RuzuMotion.playfulBounce()) }
                launch {
                    stateScaleX.animateTo(1.09f, tween(80, easing = FastOutSlowInEasing))
                    stateScaleX.animateTo(0.98f, tween(95, easing = FastOutSlowInEasing))
                    stateScaleX.animateTo(1f, tween(110, easing = FastOutSlowInEasing))
                }
                launch {
                    stateScaleY.animateTo(0.91f, tween(80, easing = FastOutSlowInEasing))
                    stateScaleY.animateTo(1.02f, tween(95, easing = FastOutSlowInEasing))
                    stateScaleY.animateTo(1f, tween(110, easing = FastOutSlowInEasing))
                }
                launch {
                    stateOffsetY.animateTo(10f, tween(80, easing = FastOutSlowInEasing))
                    stateOffsetY.animateTo(0f, tween(180, easing = FastOutSlowInEasing))
                }
                delay(120L)
                eyeScaleY.animateTo(0.10f, tween(65))
                eyeScaleY.animateTo(1f, tween(95))
            }

            RuzuMascotState.Thinking -> {
                // Distinct thinking expression: clear up-right gaze (+36, -26), curious asymmetric
                // left squint (0.82), raised right brow, pensive small "o" mouth, orbiting dots.
                launch { leftEyeWink.animateTo(0.82f, RuzuMotion.effectsDefault()) }
                launch { thinkBrow.animateTo(1f, RuzuMotion.effectsDefault()) }
                launch { mouthOMode.animateTo(1f, RuzuMotion.effectsDefault()) }
                launch { smileDepth.animateTo(8f, RuzuMotion.effectsDefault()) }
                launch {
                    while (isActive) {
                        delay(Random.nextLong(2600L, 4200L))
                        eyeScaleY.animateTo(0.12f, tween(70))
                        eyeScaleY.animateTo(1f, tween(100))
                    }
                }
                launch {
                    // Immediate clear up-right shift, then soft contemplative drift
                    launch { gazeX.animateTo(36f, RuzuMotion.spatialDefault()) }
                    gazeY.animateTo(-26f, RuzuMotion.spatialDefault())
                    while (isActive) {
                        delay(520L)
                        launch { gazeX.animateTo(28f, tween(1100, easing = FastOutSlowInEasing)) }
                        gazeY.animateTo(-28f, tween(1100, easing = FastOutSlowInEasing))
                        delay(420L)
                        launch { gazeX.animateTo(38f, tween(1100, easing = FastOutSlowInEasing)) }
                        gazeY.animateTo(-24f, tween(1100, easing = FastOutSlowInEasing))
                    }
                }
            }

            RuzuMascotState.Browsing -> {
                // Wide eyes (1.08) actively sweeping left <-> right (+/-38), curious small "o" mouth + radar arc.
                launch { eyeScaleY.animateTo(1.08f, RuzuMotion.spatialFast()) }
                launch { mouthOMode.animateTo(0.85f, RuzuMotion.effectsDefault()) }
                launch { smileDepth.animateTo(14f, RuzuMotion.effectsDefault()) }
                launch {
                    while (isActive) {
                        launch { gazeX.animateTo(-38f, RuzuMotion.spatialDefault()) }
                        launch { gazeY.animateTo(-4f, RuzuMotion.spatialDefault()) }
                        stateTilt.animateTo(-4f, RuzuMotion.spatialDefault())
                        delay(480L)
                        launch { gazeX.animateTo(38f, RuzuMotion.spatialDefault()) }
                        launch { gazeY.animateTo(-4f, RuzuMotion.spatialDefault()) }
                        stateTilt.animateTo(4f, RuzuMotion.spatialDefault())
                        delay(480L)
                        launch { gazeX.animateTo(0f, RuzuMotion.spatialFast()) }
                        launch { gazeY.animateTo(0f, RuzuMotion.spatialFast()) }
                        stateTilt.animateTo(0f, RuzuMotion.spatialFast())
                        eyeScaleY.animateTo(0.12f, tween(60))
                        eyeScaleY.animateTo(1.08f, tween(85))
                        delay(360L)
                    }
                }
            }

            RuzuMascotState.Listening -> {
                // Big sparkling wide eyes (1.16), attentive -5.5 deg tilt, open attentive smile, sound rings.
                launch { stateTilt.animateTo(-5.5f, RuzuMotion.spatialDefault()) }
                launch { gazeY.animateTo(-6f, RuzuMotion.spatialDefault()) }
                launch { eyeScaleY.animateTo(1.16f, RuzuMotion.spatialFast()) }
                launch { openMouth.animateTo(0.45f, RuzuMotion.effectsDefault()) }
                launch { smileDepth.animateTo(36f, RuzuMotion.effectsDefault()) }
                launch {
                    while (isActive) {
                        delay(Random.nextLong(3200L, 4800L))
                        eyeScaleY.animateTo(0.12f, tween(65))
                        eyeScaleY.animateTo(1.16f, tween(95))
                    }
                }
            }

            RuzuMascotState.Speaking -> {
                // Lively animated talking mouth (rhythmic oval / D opening & closing) + dynamic eyes!
                launch { eyeScaleY.animateTo(0.96f, RuzuMotion.effectsDefault()) }
                launch { smileDepth.animateTo(30f, RuzuMotion.effectsDefault()) }
                launch {
                    while (isActive) {
                        speakingMouth.animateTo(1f, tween(135, easing = FastOutSlowInEasing))
                        speakingMouth.animateTo(0.18f, tween(125, easing = FastOutSlowInEasing))
                        speakingMouth.animateTo(0.82f, tween(115, easing = FastOutSlowInEasing))
                        speakingMouth.animateTo(0.12f, tween(130, easing = FastOutSlowInEasing))
                    }
                }
                launch {
                    while (isActive) {
                        delay(Random.nextLong(3200L, 4800L))
                        eyeScaleY.animateTo(0.12f, tween(65))
                        eyeScaleY.animateTo(0.96f, tween(90))
                    }
                }
            }

            RuzuMascotState.Shield -> {
                // Composed, resolute Sentinel guardian: determined angled brows (\ /), steady eyes,
                // calm resolute flat-ish mouth, zero bounce or tilt, vermilion Sentinel ring.
                launch { eyeScaleY.snapTo(0.96f) }
                launch { shieldBrow.animateTo(1f, RuzuMotion.effectsDefault()) }
                launch { smileDepth.animateTo(4f, RuzuMotion.effectsDefault()) }
                launch {
                    while (isActive) {
                        delay(Random.nextLong(4800L, 6800L))
                        eyeScaleY.animateTo(0.12f, tween(90))
                        eyeScaleY.animateTo(0.96f, tween(120))
                    }
                }
            }

            RuzuMascotState.Happy -> {
                // Juicy cartoon kawaii celebration hop + ^ ^ eyes + open D smile + 4-pt stars!
                launch { smileDepth.animateTo(42f, tween(100)) }
                launch { happyArc.animateTo(1f, tween(90)) }
                launch { openMouth.animateTo(1f, tween(110)) }
                // Anticipation squish
                launch { stateScaleX.animateTo(1.14f, tween(110, easing = FastOutSlowInEasing)) }
                stateScaleY.animateTo(0.86f, tween(110, easing = FastOutSlowInEasing))
                // Elastic hop + stretch + playful tilt + popping 4-point stars
                launch { sparkleProgress.animateTo(1f, tween(640, easing = FastOutSlowInEasing)) }
                launch { stateOffsetY.animateTo(-34f, tween(160, easing = FastOutSlowInEasing)) }
                launch { stateScaleX.animateTo(0.93f, tween(160)) }
                launch {
                    stateTilt.animateTo(-8f, tween(150, easing = FastOutSlowInEasing))
                    stateTilt.animateTo(7.5f, tween(170, easing = FastOutSlowInEasing))
                    stateTilt.animateTo(0f, RuzuMotion.playfulBounce())
                }
                stateScaleY.animateTo(1.08f, tween(160))
                delay(240L)
                // Jelly wobble landing settle
                launch { stateOffsetY.animateTo(0f, RuzuMotion.playfulBounce()) }
                launch {
                    stateScaleX.animateTo(1.08f, tween(80))
                    stateScaleX.animateTo(1f, RuzuMotion.playfulBounce())
                }
                launch {
                    stateScaleY.animateTo(0.92f, tween(80))
                    stateScaleY.animateTo(1f, RuzuMotion.playfulBounce())
                }
                delay(200L)
                launch { openMouth.animateTo(0f, tween(140)) }
                launch { happyArc.animateTo(0f, tween(160)) }
                smileDepth.animateTo(28f, tween(180))
            }
        }
    }

    // Continuous smooth ambient cycle stored as State<Float> handles and read ONLY inside Canvas
    // (zero per-frame recompositions; skipped entirely under Reduce Motion or micro static Idle)
    val bobState: State<Float>?
    val thinkingTiltState: State<Float>?
    val scaleState: State<Float>?
    val ambientPhaseState: State<Float>?
    val twinkleState: State<Float>?

    if (freezeAnimations) {
        bobState = null
        thinkingTiltState = null
        scaleState = null
        ambientPhaseState = null
        twinkleState = null
    } else {
        val transition = rememberInfiniteTransition(label = "ruzuMascotCycle")
        val bobDuration = when (state) {
            RuzuMascotState.Idle -> 2600
            RuzuMascotState.Thinking -> 900
            RuzuMascotState.Browsing -> 750
            RuzuMascotState.Listening -> 650
            RuzuMascotState.Speaking -> 480
            RuzuMascotState.Shield -> 3200
            RuzuMascotState.Launch, RuzuMascotState.Happy -> 2400
        }
        val bobAmp = when (state) {
            RuzuMascotState.Idle -> -14f
            RuzuMascotState.Thinking -> -22f
            RuzuMascotState.Browsing -> -18f
            RuzuMascotState.Listening -> -6f
            RuzuMascotState.Speaking -> -14f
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
                initialValue = -5f,
                targetValue = 5.5f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1700, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "ruzuThinkTilt"
            )
        } else {
            null
        }
        val rawScaleAmp = when (state) {
            RuzuMascotState.Idle -> 1.015f
            RuzuMascotState.Listening -> 1.045f
            RuzuMascotState.Speaking -> 1.028f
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
        val needsAmbientPhase = showAccessories && (
            state == RuzuMascotState.Shield ||
                state == RuzuMascotState.Listening ||
                state == RuzuMascotState.Browsing ||
                (state == RuzuMascotState.Thinking && size >= 28.dp)
            )
        ambientPhaseState = if (needsAmbientPhase) {
            transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(
                        durationMillis = when (state) {
                            RuzuMascotState.Shield -> 3400
                            RuzuMascotState.Listening -> 1450
                            RuzuMascotState.Browsing -> 1850
                            else -> 2200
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
        twinkleState = if (showKawaiiDetails) {
            transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "ruzuEyeTwinkle"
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
        val twinkle = twinkleState?.value ?: 0.5f

        val w = this.size.width
        val h = this.size.height
        val baseS = minOf(w, h) / 1000f
        val center = Offset(w / 2f, h / 2f)
        // Tighter fill (+12% bigger mascot & face at equal dp!) while keeping room for rings
        val rigScale = when {
            showSealBackground -> baseS
            state == RuzuMascotState.Shield && showAccessories -> minOf(w, h) / 620f
            else -> minOf(w, h) / 560f
        }
        val totalYShift = (cycleBob + stateOffsetY.value) * rigScale

        // 1. Ambient Halo / State Accessories (behind body, skipped at micro sizes)
        if (showAccessories) {
            when (state) {
                RuzuMascotState.Launch -> {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(accentColor.copy(alpha = 0.14f), Color.Transparent),
                            center = center,
                            radius = minOf(w, h) * 0.64f
                        ),
                        radius = minOf(w, h) * 0.64f,
                        center = center
                    )
                    val bp = bloomProgress.value
                    if (bp > 0.01f && bp < 0.99f) {
                        val ringRadius = (minOf(w, h) * 0.46f) * (0.85f + 0.48f * bp)
                        drawCircle(
                            color = accentColor.copy(alpha = 0.28f * (1f - bp)),
                            radius = ringRadius,
                            center = center,
                            style = Stroke(width = (w * 0.036f).coerceAtLeast(1.6f))
                        )
                    }
                }
                RuzuMascotState.Listening -> {
                    val strokeW = (w * 0.036f).coerceAtLeast(1.8f)
                    if (reduceMotion) {
                        drawCircle(
                            color = positiveColor.copy(alpha = 0.34f),
                            radius = minOf(w, h) * 0.56f,
                            center = center,
                            style = Stroke(width = strokeW)
                        )
                    } else {
                        for (ring in 0..1) {
                            val p = (ambientPhase + ring * 0.5f) % 1f
                            val radius = minOf(w, h) * (0.48f + 0.22f * p)
                            drawCircle(
                                color = positiveColor.copy(alpha = 0.48f * (1f - p)),
                                radius = radius,
                                center = center,
                                style = Stroke(width = strokeW)
                            )
                        }
                    }
                }
                RuzuMascotState.Shield -> {
                    val strokeW = (w * 0.044f).coerceAtLeast(2.2f)
                    val ringRadius = minOf(w, h) * 0.54f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(accentColor.copy(alpha = 0.14f), Color.Transparent),
                            center = center,
                            radius = ringRadius
                        ),
                        radius = ringRadius,
                        center = center
                    )
                    drawCircle(
                        color = accentColor.copy(alpha = 0.38f),
                        radius = ringRadius,
                        center = center,
                        style = Stroke(width = strokeW)
                    )
                    if (!reduceMotion) {
                        val sweepStart = ambientPhase * 360f
                        drawArc(
                            color = accentColor.copy(alpha = 0.92f),
                            startAngle = sweepStart,
                            sweepAngle = 86f,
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
                            colors = listOf(positiveColor.copy(alpha = 0.18f), Color.Transparent),
                            center = center,
                            radius = minOf(w, h) * 0.62f
                        ),
                        radius = minOf(w, h) * 0.62f,
                        center = center
                    )
                    if (showOrbitDots) {
                        val orbitR = minOf(w, h) * 0.56f
                        val dotR = (w * 0.048f).coerceIn(2.2f, 5.5f)
                        for (i in 0..2) {
                            val angleRad = (ambientPhase * 2.0 * PI) + (i * 2.0 * PI / 3.0)
                            val dx = center.x + (cos(angleRad) * orbitR).toFloat()
                            val dy = center.y + (sin(angleRad) * orbitR).toFloat()
                            drawCircle(
                                color = positiveColor.copy(alpha = 0.52f + 0.38f * ((i + 1) / 3f)),
                                radius = dotR,
                                center = Offset(dx, dy)
                            )
                        }
                    }
                }
                RuzuMascotState.Browsing -> {
                    val strokeW = (w * 0.042f).coerceAtLeast(2.0f)
                    val ringR = minOf(w, h) * 0.55f
                    drawCircle(
                        color = positiveColor.copy(alpha = 0.18f),
                        radius = ringR,
                        center = center,
                        style = Stroke(width = strokeW * 0.65f)
                    )
                    if (reduceMotion) {
                        drawCircle(
                            color = positiveColor.copy(alpha = 0.42f),
                            radius = ringR,
                            center = center,
                            style = Stroke(width = strokeW)
                        )
                    } else {
                        drawArc(
                            color = positiveColor.copy(alpha = 0.85f),
                            startAngle = ambientPhase * 360f,
                            sweepAngle = 105f,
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
                            colors = listOf(positiveColor.copy(alpha = 0.20f), Color.Transparent),
                            center = center,
                            radius = minOf(w, h) * 0.60f
                        ),
                        radius = minOf(w, h) * 0.60f,
                        center = center
                    )
                }
                RuzuMascotState.Happy -> {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(accentColor.copy(alpha = 0.15f), Color.Transparent),
                            center = center,
                            radius = minOf(w, h) * 0.62f
                        ),
                        radius = minOf(w, h) * 0.62f,
                        center = center
                    )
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

            // Cartoon Kawaii 4-Point Stars & Subtle Top Joy Burst Ticks (Launch / Happy / tap wiggle)
            val activeSparkle = maxOf(sparkleProgress.value, wiggleSparkle.value)
            if (!reduceMotion && activeSparkle > 0.02f && activeSparkle < 0.98f) {
                drawKawaiiJoyAccents(
                    progress = activeSparkle,
                    center = Offset(center.x, center.y + totalYShift),
                    minDim = minOf(w, h),
                    positiveColor = positiveColor,
                    accentColor = accentColor,
                    showBurstTicks = showKawaiiDetails
                )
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

        // 3. Official 1000x1000 House Mascot Rig (bold cartoon kawaii proportions)
        val scale = rigScale
        val ox = if (showSealBackground) 0f else (w - 1000f * scale) / 2f
        val oy = if (showSealBackground) 0f else (h - 976f * scale) / 2f
        val totalTilt = cycleTilt + stateTilt.value + wiggleTilt.value
        val totalScaleX = stateScaleX.value * cycleScale
        val totalScaleY = stateScaleY.value * (if (state == RuzuMascotState.Speaking) (2f - cycleScale) else cycleScale)

        fun sx(x: Float) = ox + x * scale
        fun sy(y: Float) = oy + y * scale + totalYShift

        val pivot = Offset(sx(500f), sy(720f))
        val joyIntensity = maxOf(happyArc.value, wiggleJoy.value).coerceIn(0f, 1f)
        val openMouthIntensity = maxOf(openMouth.value, wiggleJoy.value).coerceIn(0f, 1f)
        val oMouthIntensity = mouthOMode.value.coerceIn(0f, 1f)
        val speakIntensity = speakingMouth.value.coerceIn(0f, 1f)
        val thinkBrowIntensity = thinkBrow.value.coerceIn(0f, 1f)
        val shieldBrowIntensity = shieldBrow.value.coerceIn(0f, 1f)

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

            // Subtle plump cartoon top-left gloss highlight on dome (sizes >= 28.dp)
            if (showKawaiiDetails && !showSealBackground) {
                val glossPath = Path().apply {
                    moveTo(sx(442f), sy(292f))
                    cubicTo(sx(392f), sy(332f), sx(336f), sy(382f), sx(294f), sy(432f))
                }
                drawPath(
                    path = glossPath,
                    color = Color.White.copy(alpha = if (palette.isDark) 0.22f else 0.14f),
                    style = Stroke(width = 18f * scale, cap = StrokeCap.Round)
                )
            }

            // Generous peach-rose kawaii cheek blushes (sizes >= 28.dp; bloom brighter on joy/launch/wiggle)
            val gx = gazeX.value
            val gy = gazeY.value
            if (showKawaiiDetails) {
                val cheekAlpha = blushBaseAlpha + (blushPeakAlpha - blushBaseAlpha) * joyIntensity
                val cheekRx = (46f + 6f * joyIntensity) * scale
                val cheekRy = 24f * scale
                val cheekShiftX = gx * 0.28f
                val cheekCy = sy(538f + gy * 0.18f - joyIntensity * 5f)
                drawOval(
                    color = blushColor.copy(alpha = cheekAlpha),
                    topLeft = Offset(sx(308f + cheekShiftX) - cheekRx, cheekCy - cheekRy),
                    size = Size(cheekRx * 2f, cheekRy * 2f)
                )
                drawOval(
                    color = blushColor.copy(alpha = cheekAlpha),
                    topLeft = Offset(sx(692f + cheekShiftX) - cheekRx, cheekCy - cheekRy),
                    size = Size(cheekRx * 2f, cheekRy * 2f)
                )
            }

            // Generous expressive eyes (`rx = 44f, ry = 48f`) with double twinkling catchlights & ^ ^ arcs
            val eyeRx = (if (showKawaiiDetails) 44f else 40f) * scale
            val baseEyeRy = (if (showKawaiiDetails) 48f else 44f) * scale
            val leftEyeOpen = (eyeScaleY.value * leftEyeWink.value).coerceAtLeast(0.08f)
            val rightEyeOpen = eyeScaleY.value.coerceAtLeast(0.08f)
            val leftEyeRy = baseEyeRy * leftEyeOpen
            val rightEyeRy = baseEyeRy * rightEyeOpen
            val leftEyeCx = sx(378f + gx)
            val rightEyeCx = sx(622f + gx)
            val eyeCy = sy(476f + gy)

            if (joyIntensity > 0.5f) {
                val arcStroke = Stroke(width = (if (showKawaiiDetails) 28f else 24f) * scale, cap = StrokeCap.Round)
                val leftArc = Path().apply {
                    moveTo(leftEyeCx - eyeRx, eyeCy + 12f * scale)
                    cubicTo(
                        leftEyeCx - eyeRx * 0.45f, eyeCy - 42f * scale,
                        leftEyeCx + eyeRx * 0.45f, eyeCy - 42f * scale,
                        leftEyeCx + eyeRx, eyeCy + 12f * scale
                    )
                }
                val rightArc = Path().apply {
                    moveTo(rightEyeCx - eyeRx, eyeCy + 12f * scale)
                    cubicTo(
                        rightEyeCx - eyeRx * 0.45f, eyeCy - 42f * scale,
                        rightEyeCx + eyeRx * 0.45f, eyeCy - 42f * scale,
                        rightEyeCx + eyeRx, eyeCy + 12f * scale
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

                val catchPx = (gx * 1.12f).coerceIn(-36f, 36f)
                val catchPy = (gy * 1.12f).coerceIn(-26f, 22f)
                val mainCatchR = (if (showKawaiiDetails) 15f else 13f) * scale
                val mainCatchXLeft = if (showKawaiiDetails) 364f else 368f
                val mainCatchXRight = if (showKawaiiDetails) 608f else 612f
                val mainCatchY = if (showKawaiiDetails) 454f else 456f

                if (leftEyeOpen > 0.5f) {
                    drawCircle(
                        color = catchlightColor,
                        radius = mainCatchR,
                        center = Offset(sx(mainCatchXLeft + catchPx), sy(mainCatchY + catchPy))
                    )
                    if (showKawaiiDetails && leftEyeOpen > 0.68f) {
                        val microR = (5.4f + 1.4f * twinkle) * scale
                        val microAlpha = 0.75f + 0.25f * twinkle
                        val microY = 476f + 21f * leftEyeOpen + gy * 1.05f
                        drawCircle(
                            color = catchlightColor.copy(alpha = microAlpha),
                            radius = microR,
                            center = Offset(sx(396f + gx * 1.05f), sy(microY))
                        )
                    }
                }
                if (rightEyeOpen > 0.5f) {
                    drawCircle(
                        color = catchlightColor,
                        radius = mainCatchR,
                        center = Offset(sx(mainCatchXRight + catchPx), sy(mainCatchY + catchPy))
                    )
                    if (showKawaiiDetails && rightEyeOpen > 0.68f) {
                        val microR = (5.4f + 1.4f * twinkle) * scale
                        val microAlpha = 0.75f + 0.25f * twinkle
                        val microY = 476f + 21f * rightEyeOpen + gy * 1.05f
                        drawCircle(
                            color = catchlightColor.copy(alpha = microAlpha),
                            radius = microR,
                            center = Offset(sx(640f + gx * 1.05f), sy(microY))
                        )
                    }
                }
            }

            // Expressive Eyebrows for Thinking (raised curious right brow) & Shield (determined \ / brows)
            if (joyIntensity <= 0.5f && thinkBrowIntensity > 0.2f) {
                val browStroke = Stroke(width = 20f * scale, cap = StrokeCap.Round)
                val browAlpha = thinkBrowIntensity
                val rx0 = rightEyeCx - 42f * scale
                val rx1 = rightEyeCx + 42f * scale
                val ryBase = eyeCy - baseEyeRy - 22f * scale
                val curiousBrow = Path().apply {
                    moveTo(rx0, ryBase + 6f * scale)
                    cubicTo(
                        rightEyeCx - 10f * scale, ryBase - 26f * scale,
                        rightEyeCx + 18f * scale, ryBase - 24f * scale,
                        rx1, ryBase + 2f * scale
                    )
                }
                drawPath(path = curiousBrow, color = faceColor.copy(alpha = browAlpha), style = browStroke)
            }
            if (joyIntensity <= 0.5f && shieldBrowIntensity > 0.2f) {
                val browStroke = Stroke(width = 24f * scale, cap = StrokeCap.Round)
                val browAlpha = shieldBrowIntensity
                val topY = eyeCy - baseEyeRy - 18f * scale
                // Left determined brow (\)
                drawLine(
                    color = faceColor.copy(alpha = browAlpha),
                    start = Offset(leftEyeCx - 46f * scale, topY - 10f * scale),
                    end = Offset(leftEyeCx + 42f * scale, topY + 20f * scale),
                    strokeWidth = browStroke.width,
                    cap = StrokeCap.Round
                )
                // Right determined brow (/)
                drawLine(
                    color = faceColor.copy(alpha = browAlpha),
                    start = Offset(rightEyeCx + 46f * scale, topY - 10f * scale),
                    end = Offset(rightEyeCx - 42f * scale, topY + 20f * scale),
                    strokeWidth = browStroke.width,
                    cap = StrokeCap.Round
                )
            }

            // Expressive Mouth Rig:
            // 1. Happy/Launch/Listening cheerful open D smile with peach tongue
            // 2. Speaking lively rhythmic oval/D talking mouth
            // 3. Thinking/Browsing curious small pensive "o" mouth
            // 4. Idle/Shield bold curved or resolute line smile
            when {
                showKawaiiDetails && openMouthIntensity > 0.35f -> {
                    val mScale = 0.72f + 0.28f * openMouthIntensity
                    val mouthPivot = Offset(sx(500f), sy(542f))
                    withTransform({
                        scale(scaleX = mScale, scaleY = mScale, pivot = mouthPivot)
                    }) {
                        val mouthPath = Path().apply {
                            moveTo(sx(430f), sy(520f))
                            cubicTo(sx(470f), sy(528f), sx(530f), sy(528f), sx(570f), sy(520f))
                            cubicTo(sx(570f), sy(598f), sx(430f), sy(598f), sx(430f), sy(520f))
                            close()
                        }
                        drawPath(path = mouthPath, color = faceColor)
                        clipPath(mouthPath) {
                            val tongueRx = 48f * scale
                            val tongueRy = 28f * scale
                            drawOval(
                                color = MascotBlushLight,
                                topLeft = Offset(sx(500f) - tongueRx, sy(586f) - tongueRy),
                                size = Size(tongueRx * 2f, tongueRy * 2f)
                            )
                        }
                        drawPath(
                            path = mouthPath,
                            color = faceColor,
                            style = Stroke(width = 11f * scale, join = StrokeJoin.Round)
                        )
                    }
                }

                speakIntensity > 0.10f -> {
                    val mouthCx = sx(500f + gx * 0.25f)
                    val mouthCy = sy(548f + gy * 0.18f)
                    val rx = (34f + 22f * speakIntensity) * scale
                    val ry = (14f + 30f * speakIntensity) * scale
                    val talkPath = Path().apply {
                        moveTo(mouthCx - rx, mouthCy - ry * 0.25f)
                        cubicTo(
                            mouthCx - rx * 0.4f, mouthCy - ry * 0.65f,
                            mouthCx + rx * 0.4f, mouthCy - ry * 0.65f,
                            mouthCx + rx, mouthCy - ry * 0.25f
                        )
                        cubicTo(
                            mouthCx + rx, mouthCy + ry * 1.15f,
                            mouthCx - rx, mouthCy + ry * 1.15f,
                            mouthCx - rx, mouthCy - ry * 0.25f
                        )
                        close()
                    }
                    drawPath(path = talkPath, color = faceColor)
                    if (showKawaiiDetails && speakIntensity > 0.45f) {
                        clipPath(talkPath) {
                            val tRx = rx * 0.72f
                            val tRy = ry * 0.56f
                            drawOval(
                                color = MascotBlushLight,
                                topLeft = Offset(mouthCx - tRx, mouthCy + ry * 0.55f - tRy),
                                size = Size(tRx * 2f, tRy * 2f)
                            )
                        }
                    }
                }

                oMouthIntensity > 0.35f -> {
                    // Distinct small pensive/curious "o" mouth (unmistakably different from Idle smile!)
                    val oShiftX = if (thinkBrowIntensity > 0.3f) 14f else gx * 0.25f
                    val oCx = sx(500f + oShiftX)
                    val oCy = sy(548f + gy * 0.16f)
                    val oRx = (21f + 4f * oMouthIntensity) * scale
                    val oRy = (25f + 4f * oMouthIntensity) * scale
                    drawOval(
                        color = faceColor,
                        topLeft = Offset(oCx - oRx, oCy - oRy),
                        size = Size(oRx * 2f, oRy * 2f)
                    )
                    if (showKawaiiDetails) {
                        val innerRx = oRx * 0.46f
                        val innerRy = oRy * 0.46f
                        drawOval(
                            color = MascotBlushLight.copy(alpha = 0.65f),
                            topLeft = Offset(oCx - innerRx, oCy + oRy * 0.18f - innerRy),
                            size = Size(innerRx * 2f, innerRy * 2f)
                        )
                    }
                }

                else -> {
                    val smileCurve = (smileDepth.value + wiggleSmileBoost.value).coerceIn(2f, 48f)
                    val smileY = 532f + (gy * 0.22f)
                    val smileControlY = smileY + smileCurve
                    val halfSpan = if (shieldBrowIntensity > 0.5f) 42f else 52f
                    val smilePath = Path().apply {
                        moveTo(sx(500f - halfSpan + gx * 0.30f), sy(smileY))
                        cubicTo(
                            sx(500f - halfSpan * 0.58f + gx * 0.30f), sy(smileControlY),
                            sx(500f + halfSpan * 0.58f + gx * 0.30f), sy(smileControlY),
                            sx(500f + halfSpan + gx * 0.30f), sy(smileY)
                        )
                    }
                    drawPath(
                        path = smilePath,
                        color = faceColor,
                        style = Stroke(width = 26f * scale, cap = StrokeCap.Round)
                    )
                }
            }
        }
    }
}

/**
 * Draws 3 crisp 4-point kawaii stars (✦) and 3 subtle top joy burst ticks popping cleanly
 * around the mascot at hop apex (Launch, Happy, tap-wiggle).
 */
private fun DrawScope.drawKawaiiJoyAccents(
    progress: Float,
    center: Offset,
    minDim: Float,
    positiveColor: Color,
    accentColor: Color,
    showBurstTicks: Boolean
) {
    val u = progress.coerceIn(0f, 1f)
    val easeOut = 1f - (1f - u) * (1f - u) * (1f - u)
    val popScale = (u * 3.2f).coerceIn(0f, 1f) * (1f - 0.18f * u)
    val fade = if (u < 0.56f) 1f else (1f - (u - 0.56f) / 0.44f).coerceIn(0f, 1f)
    val alpha = (fade * 0.96f).coerceIn(0f, 1f)
    if (alpha <= 0.02f) return

    // 3 crisp 4-point kawaii stars (zero per-frame allocations)
    val starScale = 0.35f + 0.65f * popScale
    drawFourPointKawaiiStar(
        cx = center.x + (-0.38f - 0.12f * easeOut) * minDim,
        cy = center.y + (-0.34f - 0.11f * easeOut) * minDim,
        radius = (minDim * 0.10f * starScale).coerceAtLeast(2.5f),
        rotationDeg = 48f * u,
        color = positiveColor.copy(alpha = alpha)
    )
    drawFourPointKawaiiStar(
        cx = center.x + (0.38f + 0.12f * easeOut) * minDim,
        cy = center.y + (-0.36f - 0.10f * easeOut) * minDim,
        radius = (minDim * 0.09f * starScale).coerceAtLeast(2.5f),
        rotationDeg = -48f * u,
        color = accentColor.copy(alpha = alpha)
    )
    drawFourPointKawaiiStar(
        cx = center.x + (0.44f + 0.08f * easeOut) * minDim,
        cy = center.y + (-0.02f + 0.04f * easeOut) * minDim,
        radius = (minDim * 0.075f * starScale).coerceAtLeast(2.2f),
        rotationDeg = 36f * u,
        color = positiveColor.copy(alpha = alpha)
    )

    if (showBurstTicks) {
        val tickAlpha = (sin(u * PI).toFloat() * 0.85f).coerceIn(0f, 1f)
        if (tickAlpha > 0.03f) {
            val strokeW = (minDim * 0.028f).coerceIn(1.8f, 5.5f)
            val lift = 0.05f * easeOut * minDim
            val topBaseY = center.y - minDim * 0.45f - lift
            val tickLen = minDim * 0.11f
            drawLine(
                color = accentColor.copy(alpha = tickAlpha),
                start = Offset(center.x - minDim * 0.14f, topBaseY + minDim * 0.03f),
                end = Offset(center.x - minDim * 0.20f, topBaseY - tickLen * 0.72f),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
            drawLine(
                color = positiveColor.copy(alpha = tickAlpha),
                start = Offset(center.x, topBaseY - minDim * 0.01f),
                end = Offset(center.x, topBaseY - tickLen),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
            drawLine(
                color = accentColor.copy(alpha = tickAlpha),
                start = Offset(center.x + minDim * 0.14f, topBaseY + minDim * 0.03f),
                end = Offset(center.x + minDim * 0.20f, topBaseY - tickLen * 0.72f),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
        }
    }
}

private fun DrawScope.drawFourPointKawaiiStar(
    cx: Float,
    cy: Float,
    radius: Float,
    rotationDeg: Float,
    color: Color
) {
    val inner = radius * 0.16f
    withTransform({
        rotate(degrees = rotationDeg, pivot = Offset(cx, cy))
    }) {
        val path = Path().apply {
            moveTo(cx, cy - radius)
            cubicTo(cx + inner, cy - inner, cx + inner, cy - inner, cx + radius, cy)
            cubicTo(cx + inner, cy + inner, cx + inner, cy + inner, cx, cy + radius)
            cubicTo(cx - inner, cy + inner, cx - inner, cy + inner, cx - radius, cy)
            cubicTo(cx - inner, cy - inner, cx - inner, cy - inner, cx, cy - radius)
            close()
        }
        drawPath(path = path, color = color)
    }
}

/**
 * Header brand badge combining the free-standing Ruzu mascot with an integrated
 * connection status indicator at bottom-right. Status pulse is deferred to graphicsLayer
 * for zero per-frame recomposition.
 */
@Composable
fun RuzuSealBadge(
    size: Dp = 44.dp,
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

    val outerDotSize = if (size >= 40.dp) 13.dp else 11.dp
    val innerDotSize = if (size >= 40.dp) 8.dp else 7.dp
    val dotOffset = if (size >= 40.dp) (-1).dp else 1.dp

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
                    .offset(x = dotOffset, y = dotOffset)
                    .size(outerDotSize)
                    .clip(CircleShape)
                    .background(DotBg)
                    .border(width = 2.dp, color = DotBg, shape = CircleShape)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(innerDotSize)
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
