package cn.campora.app.motion

/** Centralized parameters and physics math for Campora's parallax push drawer.
 *  One normalized progress (0f..1f) drives every visual layer synchronously. */
internal object PushDrawerMotion {
    const val fraction = 0.80f
    const val drawerParallax = 0.20f
    const val mainScale = 0.96f
    const val mainCornerDp = 24f
    const val scrimAlpha = 0.12f
    const val blurRadiusDp = 8f
    const val expandDurationMs = 320
    const val collapseDurationMs = 280
    const val midpoint = 0.50f
    const val flingVelocityThresholdPx = 500f

    fun mainOffsetFraction(progress: Float): Float = fraction * progress.coerceIn(0f, 1f)
    fun drawerOffsetFraction(progress: Float): Float = -drawerParallax * (1f - progress.coerceIn(0f, 1f))
    fun mainScaleFor(progress: Float): Float = 1f - (1f - mainScale) * progress.coerceIn(0f, 1f)
    fun mainCornerDpFor(progress: Float): Float = mainCornerDp * progress.coerceIn(0f, 1f)
    fun blurRadiusDpFor(progress: Float): Float = blurRadiusDp * progress.coerceIn(0f, 1f)
    fun scrimAlpha(progress: Float): Float = scrimAlpha * progress.coerceIn(0f, 1f)

    fun drag(progress: Float, deltaPx: Float, screenWidthPx: Float): Float =
        (progress + deltaPx / (screenWidthPx * fraction).coerceAtLeast(1f)).coerceIn(0f, 1f)

    fun shouldOpen(progress: Float, velocityPxPerSec: Float): Boolean = when {
        velocityPxPerSec > flingVelocityThresholdPx -> true
        velocityPxPerSec < -flingVelocityThresholdPx -> false
        else -> progress >= midpoint
    }

    fun shouldClose(progress: Float, velocityPxPerSec: Float = 0f): Boolean =
        !shouldOpen(progress, velocityPxPerSec)
}
