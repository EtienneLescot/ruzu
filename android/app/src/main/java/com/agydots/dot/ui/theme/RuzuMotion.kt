package com.agydots.dot.ui.theme

import android.animation.ValueAnimator
import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Reflects Android's system "Remove animations" / animator duration scale accessibility setting.
 * Provided globally by [RuzuTheme].
 */
val LocalRuzuReduceMotion = staticCompositionLocalOf { false }

fun isSystemReduceMotionEnabled(context: Context): Boolean = runCatching {
    if (!ValueAnimator.areAnimatorsEnabled()) return@runCatching true
    val scale = Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f
    )
    scale == 0f
}.getOrDefault(false)

@Composable
fun rememberSystemReduceMotion(): Boolean {
    val view = LocalView.current
    if (view.isInEditMode) return false
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var reduceMotion by remember(context) { mutableStateOf(isSystemReduceMotionEnabled(context)) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                reduceMotion = isSystemReduceMotionEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return reduceMotion
}

/**
 * Material 3 Expressive spring physics tokens separated into Spatial (under-damped, organic)
 * and Effects (critically damped, zero overshoot) motion specs.
 * Automatically degrades to calm short fades/snaps when [reduceMotion] is true.
 */
object RuzuMotion {
    fun <T> spatialFast(reduceMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reduceMotion) tween(durationMillis = 120)
        else spring(dampingRatio = 0.60f, stiffness = 800f)

    fun <T> spatialDefault(reduceMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reduceMotion) tween(durationMillis = 150)
        else spring(dampingRatio = 0.72f, stiffness = 380f)

    fun <T> spatialSlow(reduceMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reduceMotion) tween(durationMillis = 180)
        else spring(dampingRatio = 0.80f, stiffness = 200f)

    fun <T> playfulBounce(reduceMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reduceMotion) tween(durationMillis = 140)
        else spring(dampingRatio = 0.48f, stiffness = 420f)

    fun <T> effectsFast(reduceMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reduceMotion) snap()
        else spring(dampingRatio = 1.0f, stiffness = 3800f)

    fun <T> effectsDefault(reduceMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reduceMotion) tween(durationMillis = 120)
        else spring(dampingRatio = 1.0f, stiffness = 1600f)

    fun <T> effectsSlow(reduceMotion: Boolean = false): FiniteAnimationSpec<T> =
        if (reduceMotion) tween(durationMillis = 160)
        else spring(dampingRatio = 1.0f, stiffness = 800f)
}

/**
 * Tactile spring press-scale micro-interaction respecting [LocalRuzuReduceMotion].
 * Pass the same [interactionSource] used on the clickable Surface/Card.
 */
@Composable
fun Modifier.ruzuPressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.96f
): Modifier {
    val reduceMotion = LocalRuzuReduceMotion.current
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reduceMotion) pressedScale else 1f,
        animationSpec = RuzuMotion.spatialFast(reduceMotion = reduceMotion),
        label = "ruzuPressScale"
    )
    return if (reduceMotion) {
        this
    } else {
        this.graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
    }
}
