package cn.campora.app.motion

import org.junit.Assert.*
import org.junit.Test

class PushDrawerMotionTest {
    @Test fun drawerParametersFollowUnifiedProgress() {
        assertEquals(0.80f, PushDrawerMotion.fraction, 0.0001f)
        assertEquals(0.12f, PushDrawerMotion.scrimAlpha, 0.0001f)
        assertEquals(0.0f, PushDrawerMotion.scrimAlpha(0f), 0.0001f)
        assertEquals(0.06f, PushDrawerMotion.scrimAlpha(0.5f), 0.0001f)
        assertEquals(0.12f, PushDrawerMotion.scrimAlpha(1f), 0.0001f)
        assertEquals(-0.20f, PushDrawerMotion.drawerOffsetFraction(0f), 0.0001f)
        assertEquals(0.0f, PushDrawerMotion.drawerOffsetFraction(1f), 0.0001f)
        assertEquals(1.00f, PushDrawerMotion.mainScaleFor(0f), 0.0001f)
        assertEquals(0.96f, PushDrawerMotion.mainScaleFor(1f), 0.0001f)
        assertEquals(0.0f, PushDrawerMotion.mainCornerDpFor(0f), 0.0001f)
        assertEquals(24.0f, PushDrawerMotion.mainCornerDpFor(1f), 0.0001f)
        assertEquals(0.0f, PushDrawerMotion.blurRadiusDpFor(0f), 0.0001f)
        assertEquals(8.0f, PushDrawerMotion.blurRadiusDpFor(1f), 0.0001f)
        assertEquals(0.5f, PushDrawerMotion.drag(1f, -160f, 400f), 0.0001f)
        assertEquals(0f, PushDrawerMotion.drag(1f, -400f, 400f), 0.0001f)
        assertEquals(1f, PushDrawerMotion.drag(1f, 80f, 400f), 0.0001f)
    }

    @Test fun drawerSettlesByVelocityOrMidpoint() {
        assertTrue(PushDrawerMotion.shouldOpen(0.2f, 800f))
        assertFalse(PushDrawerMotion.shouldOpen(0.8f, -800f))
        assertTrue(PushDrawerMotion.shouldOpen(0.5f, 0f))
        assertFalse(PushDrawerMotion.shouldOpen(0.49f, 0f))
        assertFalse(PushDrawerMotion.shouldClose(0.5f))
        assertTrue(PushDrawerMotion.shouldClose(0.49f))
    }
}
