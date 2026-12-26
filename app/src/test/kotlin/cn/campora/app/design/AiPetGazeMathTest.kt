package cn.campora.app.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiPetGazeMathTest {

    @Test
    fun zeroOffsetAtIconCenter() {
        val offset = AiPetGazeMath.computeEyeOffset(
            targetRootX = 500f,
            targetRootY = 1200f,
            iconCenterRootX = 500f,
            iconCenterRootY = 1200f
        )
        assertEquals(0f, offset.x, 1e-4f)
        assertEquals(0f, offset.y, 1e-4f)
    }

    @Test
    fun directionalityTracksTapQuadrant() {
        val rightUp = AiPetGazeMath.computeEyeOffset(
            targetRootX = 620f,
            targetRootY = 1080f,
            iconCenterRootX = 500f,
            iconCenterRootY = 1200f
        )
        assertTrue(rightUp.x > 0f)
        assertTrue(rightUp.y < 0f)

        val leftDown = AiPetGazeMath.computeEyeOffset(
            targetRootX = 380f,
            targetRootY = 1320f,
            iconCenterRootX = 500f,
            iconCenterRootY = 1200f
        )
        assertTrue(leftDown.x < 0f)
        assertTrue(leftDown.y > 0f)
    }

    @Test
    fun clampsOffsetBeyondReachDistance() {
        val right = AiPetGazeMath.computeEyeOffset(
            targetRootX = 5000f,
            targetRootY = 1200f,
            iconCenterRootX = 500f,
            iconCenterRootY = 1200f
        )
        assertEquals(AiPetGazeMath.MAX_EYE_DX, right.x, 1e-4f)
        assertEquals(0f, right.y, 1e-4f)

        val up = AiPetGazeMath.computeEyeOffset(
            targetRootX = 500f,
            targetRootY = -3000f,
            iconCenterRootX = 500f,
            iconCenterRootY = 1200f
        )
        assertEquals(0f, up.x, 1e-4f)
        assertEquals(-AiPetGazeMath.MAX_EYE_DY, up.y, 1e-4f)
    }

    @Test
    fun scalesProportionallyInsideReachDistance() {
        val halfReach = AiPetGazeMath.computeEyeOffset(
            targetRootX = 500f + AiPetGazeMath.REACH_PX / 2f,
            targetRootY = 1200f,
            iconCenterRootX = 500f,
            iconCenterRootY = 1200f
        )
        assertEquals(AiPetGazeMath.MAX_EYE_DX * 0.5f, halfReach.x, 1e-4f)
        assertEquals(0f, halfReach.y, 1e-4f)
    }
}
