package com.agydots.dot.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agydots.dot.ui.theme.DotBg
import com.agydots.dot.ui.theme.LocalRuzuColors
import com.agydots.dot.ui.theme.LocalRuzuReduceMotion
import com.agydots.dot.ui.theme.RuzuTextHi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/**
 * Non-blocking cold-start Cartoon Kawaii Launch Reveal (~1.35s).
 *
 * The underlying screen mounts and loads data immediately from frame 0 while the centered
 * free-standing Ruzu mascot performs a snappy cartoon kawaii choreography:
 * - `0.00s–0.22s`: Juicy anticipation squish + widening reactive ground shadow
 * - `0.22s–0.82s`: Elastic high hop (-26.dp, ±9° tilt wiggle, happy `^ ^` eyes, open `D` smile
 *   with peach tongue, blooming cheeks, 3 4-point `✦` stars & top joy ticks, shrinking shadow)
 * - `0.82s–1.12s`: Springy jelly wobble landing + glossy eyes & happy blink
 * - `1.12s–1.35s`: Silky dissolve into the loaded screen
 *
 * Tap anywhere skips immediately (~140ms fade). Under [LocalRuzuReduceMotion], performs a calm
 * ~180ms static fade with zero bounce or stars.
 */
@Composable
fun RuzuLaunchReveal(
    modifier: Modifier = Modifier,
    content: @Composable (isLaunchBeat: Boolean) -> Unit
) {
    val reduceMotion = LocalRuzuReduceMotion.current
    val palette = LocalRuzuColors.current
    var hasPlayedLaunch by rememberSaveable { mutableStateOf(false) }
    var showOverlay by remember { mutableStateOf(!hasPlayedLaunch) }
    var skipRequested by remember { mutableStateOf(false) }

    // Continuous 0.0 -> 1.35s timeline driven strictly in draw/graphicsLayer phase (zero recompositions)
    val timelineSec = remember { Animatable(0f) }
    val overlayAlpha = remember { Animatable(if (hasPlayedLaunch) 0f else 1f) }
    val contentScale = remember { Animatable(if (hasPlayedLaunch || reduceMotion) 1f else 0.98f) }

    LaunchedEffect(reduceMotion) {
        if (hasPlayedLaunch) {
            showOverlay = false
            overlayAlpha.snapTo(0f)
            contentScale.snapTo(1f)
            return@LaunchedEffect
        }
        if (reduceMotion) {
            contentScale.snapTo(1f)
            overlayAlpha.animateTo(0f, tween(durationMillis = 180, easing = FastOutSlowInEasing))
            hasPlayedLaunch = true
            showOverlay = false
            return@LaunchedEffect
        }
        // Run the 1.12s cartoon kawaii hop timeline, then dissolve 1.12s -> 1.35s
        launch {
            timelineSec.animateTo(1.35f, tween(durationMillis = 1350, easing = LinearEasing))
        }
        delay(1120L)
        if (!skipRequested) {
            launch { contentScale.animateTo(1f, tween(durationMillis = 230, easing = FastOutSlowInEasing)) }
            overlayAlpha.animateTo(0f, tween(durationMillis = 230, easing = FastOutSlowInEasing))
            hasPlayedLaunch = true
            showOverlay = false
        }
    }

    LaunchedEffect(skipRequested) {
        if (!skipRequested || !showOverlay) return@LaunchedEffect
        launch { contentScale.animateTo(1f, tween(durationMillis = 140, easing = FastOutSlowInEasing)) }
        overlayAlpha.animateTo(0f, tween(durationMillis = 140, easing = FastOutSlowInEasing))
        hasPlayedLaunch = true
        showOverlay = false
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Underlying ThreadScreen / OnboardingScreen mounts & loads immediately underneath
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = contentScale.value
                    scaleY = contentScale.value
                }
        ) {
            content(false)
        }

        if (showOverlay) {
            val shadowColor = if (palette.isDark) {
                Color(0xFF000000)
            } else {
                Color(0xFF913A28)
            }
            val warmAuraColor = if (palette.isDark) {
                palette.accent.copy(alpha = 0.14f)
            } else {
                Color(0xFFD84E36).copy(alpha = 0.13f)
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = overlayAlpha.value }
                    .background(DotBg)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        skipRequested = true
                    }
            ) {
                // Soft centered ambient studio aura
                Canvas(modifier = Modifier.size(260.dp)) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(warmAuraColor, Color.Transparent),
                            center = c,
                            radius = size.minDimension * 0.5f
                        ),
                        radius = size.minDimension * 0.5f,
                        center = c
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        contentAlignment = Alignment.BottomCenter,
                        modifier = Modifier.size(width = 188.dp, height = 164.dp)
                    ) {
                        // Reactive soft ground shadow directly beneath Ruzu (widens on squish, shrinks on hop)
                        if (!reduceMotion) {
                            Canvas(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 10.dp)
                                    .size(width = 92.dp, height = 18.dp)
                            ) {
                                val t = timelineSec.value
                                val hopFraction = launchHopFraction(t)
                                val squishExpand = launchSquishFactor(t)
                                val sx = (1f - 0.34f * hopFraction + 0.16f * squishExpand).coerceIn(0.55f, 1.24f)
                                val sy = (1f - 0.24f * hopFraction).coerceIn(0.68f, 1.05f)
                                val shAlpha = ((if (palette.isDark) 0.36f else 0.24f) * (1f - 0.55f * hopFraction))
                                    .coerceIn(0.06f, 0.42f)
                                val ow = size.width * sx
                                val oh = size.height * sy
                                drawOval(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            shadowColor.copy(alpha = shAlpha),
                                            shadowColor.copy(alpha = shAlpha * 0.40f),
                                            Color.Transparent
                                        ),
                                        center = Offset(size.width / 2f, size.height / 2f),
                                        radius = (ow / 2f).coerceAtLeast(1f)
                                    ),
                                    topLeft = Offset((size.width - ow) / 2f, (size.height - oh) / 2f),
                                    size = Size(ow, oh)
                                )
                            }
                        }

                        // Centered free-standing cartoon kawaii Ruzu mascot with elastic -26.dp total hop arc
                        // (-20.dp stage lift + -6.4.dp internal Launch rig lift = ~-26.4.dp total)
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 12.dp)
                                .graphicsLayer {
                                    if (!reduceMotion) {
                                        val hopFrac = launchHopFraction(timelineSec.value)
                                        translationY = -20.dp.toPx() * hopFrac
                                    }
                                }
                        ) {
                            RuzuMascot(
                                size = 116.dp,
                                state = if (reduceMotion) RuzuMascotState.Idle else RuzuMascotState.Launch,
                                showSealBackground = false
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Text(
                        text = "ruzu",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.6).sp,
                        color = RuzuTextHi
                    )
                }
            }
        }
    }
}

/**
 * Returns `[0f..1f]` vertical hop arc elevation over the `0.22s–0.82s` launch hop window.
 */
private fun launchHopFraction(tSec: Float): Float {
    if (tSec <= 0.22f || tSec >= 0.82f) return 0f
    val u = ((tSec - 0.22f) / 0.60f).coerceIn(0f, 1f)
    return sin(u * PI).toFloat().pow(0.84f)
}

/**
 * Returns a C0-continuous `[0f..1f]` ground squish compression during anticipation (`0.00–0.26s`,
 * smoothly releasing across takeoff) and landing (`0.82–0.96s`).
 */
private fun launchSquishFactor(tSec: Float): Float = when {
    tSec in 0f..0.18f -> sin(((tSec / 0.18f) * (PI / 2.0))).toFloat().coerceIn(0f, 1f)
    tSec in 0.18f..0.26f -> sin(((0.26f - tSec) / 0.08f) * (PI / 2.0)).toFloat().coerceIn(0f, 1f)
    tSec in 0.82f..0.96f -> sin(((tSec - 0.82f) / 0.14f) * PI).toFloat() * 0.72f
    else -> 0f
}
