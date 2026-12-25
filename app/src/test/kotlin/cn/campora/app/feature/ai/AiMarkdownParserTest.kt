package cn.campora.app.feature.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiMarkdownParserTest {

    @Test
    fun parsesHeadingsListsQuotesCodeAndDividers() {
        val md = """
            # 标题一
            普通段落 **粗体**
            - 项目A
            1. 步骤一
            > 引用内容
            ---
            ```kotlin
            val x = 1
            ```
        """.trimIndent()
        val blocks = AiMarkdownParser.parseBlocks(md)
        assertTrue(blocks[0] is MdBlock.Heading)
        assertEquals(1, (blocks[0] as MdBlock.Heading).level)
        assertTrue(blocks[1] is MdBlock.Paragraph)
        assertTrue(blocks[2] is MdBlock.BulletItem)
        assertTrue(blocks[3] is MdBlock.NumberedItem)
        assertTrue(blocks[4] is MdBlock.Quote)
        assertTrue(blocks[5] is MdBlock.Divider)
        assertTrue(blocks[6] is MdBlock.CodeBlock)
        assertEquals("kotlin", (blocks[6] as MdBlock.CodeBlock).language)
    }
}
