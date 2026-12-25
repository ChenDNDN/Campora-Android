package cn.campora.app.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import cn.campora.app.R

/**
 * Pure interpolation helpers and constants for the cold-start arc reveal transition.
 * All time points scale proportionally with [totalDurationMs].
 */
internal object LaunchRevealMath {
    const val TOTAL_DURATION_MS = 400
    const val LOGO_SIZE_DP = 192

    const val LOGO_FADE_END_FRACTION = 130f / 400f
    const val FRONT_START_FRACTION = 40f / 400f
    const val FRONT_END_FRACTION = 310f / 400f
    const val GLOW_FADE_IN_START_FRACTION = 40f / 400f
    const val GLOW_FADE_IN_END_FRACTION = 80f / 400f

    const val REVEAL_INNER_STOP = 0.65f
    const val GLOW_STOP_START = 0.55f
    const val GLOW_STOP_PEAK = 0.80f
    const val GLOW_STOP_END = 1.00f
    const val GLOW_PEAK_ALPHA_DARK = 0.18f
    const val GLOW_PEAK_ALPHA_LIGHT = 0.12f

    val GLOW_COLOR = Color(0xFF2EC492)

    // Keyframes as (normalizedTime, revealProgress)
    val REVEAL_KEYFRAMES: List<Pair<Float, Float>> = listOf(
        (0f / 400f) to 0f,
        (80f / 400f) to 0.07f,
        (130f / 400f) to 0.23f,
        (175f / 400f) to 0.39f,
        (215f / 400f) to 0.55f,
        (265f / 400f) to 0.67f,
        (305f / 400f) to 0.78f,
        (345f / 400f) to 0.89f,
        (400f / 400f) to 1.0f
    )

    private fun normalizedTime(timeMs: Float, totalDurationMs: Float): Float {
        if (totalDurationMs <= 0f) return 1f
        return (timeMs / totalDurationMs).coerceIn(0f, 1f)
    }

    /** Piecewise-linear reveal intensity `p` in [0, 1]. */
    fun revealProgress(timeMs: Float, totalDurationMs: Float = TOTAL_DURATION_MS.toFloat()): Float {
        val t = normalizedTime(timeMs, totalDurationMs)
        if (t <= REVEAL_KEYFRAMES.first().first) return REVEAL_KEYFRAMES.first().second
        if (t >= REVEAL_KEYFRAMES.last().first) return REVEAL_KEYFRAMES.last().second
        for (i in 0 until REVEAL_KEYFRAMES.lastIndex) {
            val (t0, v0) = REVEAL_KEYFRAMES[i]
            val (t1, v1) = REVEAL_KEYFRAMES[i + 1]
            if (t <= t1) {
                val span = (t1 - t0).coerceAtLeast(1e-6f)
                val local = ((t - t0) / span).coerceIn(0f, 1f)
                return v0 + (v1 - v0) * local
            }
        }
        return 1f
    }

    /** Linear logo alpha fade from 1 to 0 over 0–130ms (scaled proportionally). */
    fun logoAlpha(timeMs: Float, totalDurationMs: Float = TOTAL_DURATION_MS.toFloat()): Float {
        val t = normalizedTime(timeMs, totalDurationMs)
        return (1f - t / LOGO_FADE_END_FRACTION).coerceIn(0f, 1f)
    }

    /** Arc front Y moving linearly from 0 to `height + radius` over 40–310ms (scaled proportionally). */
    fun frontY(
        timeMs: Float,
        height: Float,
        radius: Float,
        totalDurationMs: Float = TOTAL_DURATION_MS.toFloat()
    ): Float {
        val t = normalizedTime(timeMs, totalDurationMs)
        val span = (FRONT_END_FRACTION - FRONT_START_FRACTION).coerceAtLeast(1e-6f)
        val local = ((t - FRONT_START_FRACTION) / span).coerceIn(0f, 1f)
        return (height + radius) * local
    }

    /** Soft green glow fade-in factor from 0 to 1 over 40–80ms (scaled proportionally). */
    fun glowFadeIn(timeMs: Float, totalDurationMs: Float = TOTAL_DURATION_MS.toFloat()): Float {
        val t = normalizedTime(timeMs, totalDurationMs)
        val span = (GLOW_FADE_IN_END_FRACTION - GLOW_FADE_IN_START_FRACTION).coerceAtLeast(1e-6f)
        return ((t - GLOW_FADE_IN_START_FRACTION) / span).coerceIn(0f, 1f)
    }
}

/** Process-scoped guard so the cold-start reveal runs at most once per process lifetime. */
internal object LaunchRevealState {
    @Volatile
    var playedInProcess: Boolean = false
}

/** Extensible registry of cold-start reveal animations. Defaults to [FOLLOW_SYSTEM].
 *  Future custom launch animations can be appended here without touching MainActivity. */
internal enum class LaunchRevealPreset(val id: String, val label: String) {
    FOLLOW_SYSTEM("system", "跟随外观"),
    LIGHT_ARC("light_arc", "浅色"),
    DARK_ARC("dark_arc", "深色");

    companion object {
        fun fromId(id: String?): LaunchRevealPreset = entries.firstOrNull { it.id == id } ?: FOLLOW_SYSTEM
    }
}

/**
 * Resolves the persisted Android 12+ system splash screen theme resource so SystemUI draws
 * the exact matching light/dark background and brand mark BEFORE the app process forks.
 */
internal fun resolveSystemSplashThemeRes(
    preset: LaunchRevealPreset,
    appThemeMode: String
): Int = when (preset) {
    LaunchRevealPreset.LIGHT_ARC -> R.style.AppTheme_SplashLight
    LaunchRevealPreset.DARK_ARC -> R.style.AppTheme_SplashDark
    LaunchRevealPreset.FOLLOW_SYSTEM -> when (appThemeMode) {
        "light" -> R.style.AppTheme_SplashLight
        "dark" -> R.style.AppTheme_SplashDark
        else -> android.content.res.Resources.ID_NULL
    }
}

/**
 * Full-window cold-start overlay matching the system splash screen on frame 0, then revealing
 * the underlying rendered UI via a soft downward-convex arc with a subtle `#2EC492` edge glow.
 *
 * Reads animation values strictly in the draw phase to avoid recomposition churn.
 */
@Composable
internal fun LaunchRevealOverlay(
    systemDark: Boolean,
    startTrigger: Int,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    preset: LaunchRevealPreset = LaunchRevealPreset.FOLLOW_SYSTEM
) {
    val elapsedMs = remember { Animatable(0f) }
    val useDarkArtwork = when (preset) {
        LaunchRevealPreset.FOLLOW_SYSTEM -> systemDark
        LaunchRevealPreset.LIGHT_ARC -> false
        LaunchRevealPreset.DARK_ARC -> true
    }
    val bgColor = if (useDarkArtwork) CampusPalette.brandDarkBg else CampusPalette.brandLightBg
    val glowPeakAlpha = if (useDarkArtwork) LaunchRevealMath.GLOW_PEAK_ALPHA_DARK else LaunchRevealMath.GLOW_PEAK_ALPHA_LIGHT
    val logoPainter = painterResource(
        if (useDarkArtwork) R.drawable.brand_artwork_dark else R.drawable.brand_artwork_light
    )
    val glowTransparent = LaunchRevealMath.GLOW_COLOR.copy(alpha = 0f)

    LaunchedEffect(startTrigger) {
        if (startTrigger <= 0) return@LaunchedEffect
        try {
            elapsedMs.animateTo(
                targetValue = LaunchRevealMath.TOTAL_DURATION_MS.toFloat(),
                animationSpec = tween(
                    durationMillis = LaunchRevealMath.TOTAL_DURATION_MS,
                    easing = LinearEasing
                )
            )
        } finally {
            onFinished()
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            // Block all touches from leaking to the underlying UI while revealing.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    }
                }
            }
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val t = elapsedMs.value
        val radius = w
        val front = LaunchRevealMath.frontY(t, h, radius)
        val cy = front - radius
        val p = LaunchRevealMath.revealProgress(t)
        val logoA = LaunchRevealMath.logoAlpha(t)
        val glowAlpha = glowPeakAlpha * LaunchRevealMath.glowFadeIn(t)
        val center = Offset(w / 2f, cy)

        // (1) Fill the full window (including system bars) with the matching brand background.
        drawRect(color = bgColor, size = size)

        // (2) Punch out the revealed region using DstOut.
        if (p > 0f) {
            if (cy > 0f) {
                drawRect(
                    color = Color.Black.copy(alpha = p),
                    topLeft = Offset.Zero,
                    size = Size(w, cy.coerceAtMost(h)),
                    blendMode = BlendMode.DstOut
                )
            }
            val dstOutBrush = Brush.radialGradient(
                0f to Color.Black.copy(alpha = p),
                LaunchRevealMath.REVEAL_INNER_STOP to Color.Black.copy(alpha = p),
                1f to Color.Transparent,
                center = center,
                radius = radius
            )
            clipRect(left = 0f, top = cy.coerceAtLeast(0f), right = w, bottom = h) {
                drawCircle(
                    brush = dstOutBrush,
                    radius = radius,
                    center = center,
                    blendMode = BlendMode.DstOut
                )
            }
        }

        // (3) Soft brand green edge glow along the leading convex arc (y >= cy only).
        if (glowAlpha > 0f) {
            val glowBrush = Brush.radialGradient(
                LaunchRevealMath.GLOW_STOP_START to glowTransparent,
                LaunchRevealMath.GLOW_STOP_PEAK to LaunchRevealMath.GLOW_COLOR.copy(alpha = glowAlpha),
                LaunchRevealMath.GLOW_STOP_END to glowTransparent,
                center = center,
                radius = radius
            )
            clipRect(left = 0f, top = cy.coerceAtLeast(0f), right = w, bottom = h) {
                drawCircle(
                    brush = glowBrush,
                    radius = radius,
                    center = center,
                    blendMode = BlendMode.SrcOver
                )
            }
        }

        // (4) Draw centered brand mark (192dp), fading linearly without scaling or translation.
        if (logoA > 0f) {
            val logoSizePx = LaunchRevealMath.LOGO_SIZE_DP.dp.toPx()
            val left = (w - logoSizePx) / 2f
            val top = (h - logoSizePx) / 2f
            translate(left = left, top = top) {
                with(logoPainter) {
                    draw(size = Size(logoSizePx, logoSizePx), alpha = logoA)
                }
            }
        }
    }
}
