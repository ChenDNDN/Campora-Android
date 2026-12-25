package cn.campora.app.feature.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class AiDrawerAndTitleTest {
    @Test
    fun drawerSnapsToHalfExpandedOrDismissBasedOnPositionAndVelocity() {
        // Gentle release snaps by midpoint thresholds
        assertEquals(0f, AiDrawerMath.resolveAiDrawerTarget(0.22f, 0f), 1e-4f)
        assertEquals(AiDrawerMath.HALF_FRACTION, AiDrawerMath.resolveAiDrawerTarget(0.48f, 0f), 1e-4f)
        assertEquals(AiDrawerMath.EXPANDED_FRACTION, AiDrawerMath.resolveAiDrawerTarget(0.72f, 0f), 1e-4f)

        // Downward fling collapses one detent
        assertEquals(AiDrawerMath.HALF_FRACTION, AiDrawerMath.resolveAiDrawerTarget(0.75f, 1200f), 1e-4f)
        assertEquals(0f, AiDrawerMath.resolveAiDrawerTarget(0.50f, 1200f), 1e-4f)

        // Upward fling expands one detent
        assertEquals(AiDrawerMath.HALF_FRACTION, AiDrawerMath.resolveAiDrawerTarget(0.25f, -1200f), 1e-4f)
        assertEquals(AiDrawerMath.EXPANDED_FRACTION, AiDrawerMath.resolveAiDrawerTarget(0.50f, -1200f), 1e-4f)
    }

    @Test
    fun fallbackTitleStripsFillerMarkdownAndPunctuation() {
        assertEquals("本周课表冲突分析", fallbackConversationTitle("请问帮我看看本周课表冲突分析！"))
        assertEquals("数据结构作业ddl", fallbackConversationTitle("```数据结构作业ddl```。谢谢"))
        assertEquals("新对话", fallbackConversationTitle("   \n  "))
        assertEquals(18, fallbackConversationTitle("这是一个非常非常非常非常非常非常非常非常长的提问内容测试").length)
    }
}
