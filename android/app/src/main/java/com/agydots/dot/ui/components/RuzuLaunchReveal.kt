package com.agydots.dot.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.agydots.dot.ui.theme.LocalRuzuReduceMotion
import com.agydots.dot.ui.theme.RuzuMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Non-blocking cold-start reveal container.
 * Gently springs the root screen into place while passing `isLaunchBeat = true` for ~560ms
 * so the header seal badge or onboarding mascot plays its elastic Hanko stamp + welcome blink.
 * User touches are NEVER blocked.
 */
@Composable
fun RuzuLaunchReveal(
    modifier: Modifier = Modifier,
    content: @Composable (isLaunchBeat: Boolean) -> Unit
) {
    val reduceMotion = LocalRuzuReduceMotion.current
    var hasPlayedLaunch by rememberSaveable { mutableStateOf(false) }
    var isLaunchBeat by remember { mutableStateOf(!hasPlayedLaunch && !reduceMotion) }

    val scale = remember { Animatable(if (hasPlayedLaunch || reduceMotion) 1f else 0.975f) }
    val alpha = remember { Animatable(if (hasPlayedLaunch || reduceMotion) 1f else 0f) }

    LaunchedEffect(reduceMotion) {
        if (hasPlayedLaunch || reduceMotion) {
            scale.snapTo(1f)
            alpha.snapTo(1f)
            isLaunchBeat = false
            hasPlayedLaunch = true
            return@LaunchedEffect
        }
        hasPlayedLaunch = true
        isLaunchBeat = true
        launch { scale.animateTo(1f, RuzuMotion.spatialDefault(reduceMotion = false)) }
        launch { alpha.animateTo(1f, RuzuMotion.effectsDefault(reduceMotion = false)) }
        delay(560L)
        isLaunchBeat = false
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                this.alpha = alpha.value
            }
    ) {
        content(isLaunchBeat)
    }
}
