package cn.campora.app.design

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import kotlin.math.hypot

/**
 * Pure math helpers for the Mochi Sprite AI icon's eye-gaze tracking.
 * All coordinates are expressed in root pixels, and returned offsets are
 * expressed in the icon's 24x24 virtual viewport coordinate system.
 */
internal object AiPetGazeMath {
    const val MAX_EYE_DX: Float = 2.0f
    const val MAX_EYE_DY: Float = 1.9f
    const val REACH_PX: Float = 240f
    const val IDLE_RETURN_MS: Long = 1800L

    fun computeEyeOffset(
        targetRootX: Float,
        targetRootY: Float,
        iconCenterRootX: Float,
        iconCenterRootY: Float,
        maxDx: Float = MAX_EYE_DX,
        maxDy: Float = MAX_EYE_DY,
        reachPx: Float = REACH_PX
    ): Offset {
        val dx = targetRootX - iconCenterRootX
        val dy = targetRootY - iconCenterRootY
        val distance = hypot(dx, dy)
        if (distance <= 0.001f || reachPx <= 0.001f) return Offset.Zero
        val strength = (distance / reachPx).coerceIn(0f, 1f)
        return Offset(
            x = (dx / distance) * strength * maxDx,
            y = (dy / distance) * strength * maxDy
        )
    }
}

/**
 * Shared state holder for non-consuming tap observations on the Home screen.
 */
@Stable
internal class AiPetGazeState {
    var targetRootOffset: Offset? by mutableStateOf(null)
        private set

    var tapSeq: Long by mutableLongStateOf(0L)
        private set

    fun onScreenTap(rootOffset: Offset) {
        targetRootOffset = rootOffset
        tapSeq += 1L
    }

    fun reset() {
        targetRootOffset = null
    }
}

internal val LocalAiPetGaze = staticCompositionLocalOf<AiPetGazeState?> { null }
