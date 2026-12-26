package cn.campora.app.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import cn.campora.app.R

/**
 * Pure interpolation helpers and constants for the cold-start in-place fade-out overlay.
 */
internal object LaunchRevealMath {
    const val TOTAL_DURATION_MS = 280
    const val LOGO_SIZE_DP = 192

    /** Smoothly fades the overlay alpha from 1 to 0 over [totalDurationMs] without motion. */
    fun overlayAlpha(timeMs: Float, totalDurationMs: Float = TOTAL_DURATION_MS.toFloat()): Float {
        if (totalDurationMs <= 0f) return 0f
        val fraction = (timeMs / totalDurationMs).coerceIn(0f, 1f)
        return (1f - fraction).coerceIn(0f, 1f)
    }
}

/** Process-scoped guard so the cold-start fade runs at most once per process lifetime. */
internal object LaunchRevealState {
    @Volatile
    var playedInProcess: Boolean = false
}

/**
 * Full-window cold-start overlay matching the light system splash screen on frame 0, then
 * fading out cleanly in place to reveal the rendered home screen.
 *
 * Reads the animated alpha strictly inside [graphicsLayer] to avoid recomposition churn.
 */
@Composable
internal fun LaunchRevealOverlay(
    startTrigger: Int,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val alphaAnim = remember { Animatable(1f) }

    LaunchedEffect(startTrigger) {
        if (startTrigger <= 0) return@LaunchedEffect
        try {
            alphaAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = LaunchRevealMath.TOTAL_DURATION_MS,
                    easing = FastOutSlowInEasing
                )
            )
        } finally {
            onFinished()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = alphaAnim.value }
            .background(CampusPalette.brandLightBg)
            // Block touches from leaking through while the overlay fades out.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(R.drawable.brand_artwork_light),
            contentDescription = null,
            modifier = Modifier.size(LaunchRevealMath.LOGO_SIZE_DP.dp)
        )
    }
}
