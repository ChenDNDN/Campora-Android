package cn.campora.app.feature.ai

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AiChatStoreTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun supportsCreateSaveLoadRenameDeleteAndClear() = runBlocking {
        val store = AiChatStore(temp.newFolder("chats"))
        val conv = store.newConversation("测试对话").copy(
            messages = listOf(AiMessage("m1", AiMessageRole.USER, "你好"))
        )
        store.save(conv)

        assertEquals(1, store.listSummaries().size)
        assertEquals("你好", store.load(conv.id)?.messages?.first()?.content)

        store.rename(conv.id, "重命名后")
        assertEquals("重命名后", store.load(conv.id)?.title)
        assertEquals("重命名后", store.listSummaries().first().title)

        store.delete(conv.id)
        assertNull(store.load(conv.id))
        assertEquals(0, store.listSummaries().size)

        store.save(conv)
        store.clearAll()
        assertEquals(0, store.listSummaries().size)
    }
}
