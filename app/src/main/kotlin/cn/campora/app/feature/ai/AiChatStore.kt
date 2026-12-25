package cn.campora.app.feature.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Local atomic JSON persistence for AI chat conversations (`filesDir/ai_chats/`).
 *  Zero third-party DB dependency; never stores API keys or school credentials. */
internal class AiChatStore(private val storageDir: File) {
    private val mutex = Mutex()

    suspend fun listSummaries(): List<AiConversationSummary> = withContext(Dispatchers.IO) {
        mutex.withLock { readIndex() }
    }

    suspend fun load(conversationId: String): AiConversation? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val file = conversationFile(conversationId)
            if (!file.exists()) return@withLock null
            runCatching { fromJson(JSONObject(file.readText(Charsets.UTF_8))) }.getOrNull()
        }
    }

    suspend fun save(conversation: AiConversation) = withContext(Dispatchers.IO) {
        mutex.withLock {
            storageDir.mkdirs()
            atomicWrite(conversationFile(conversation.id), toJson(conversation).toString())
            val index = readIndex().filterNot { it.id == conversation.id }.toMutableList()
            index.add(
                AiConversationSummary(
                    id = conversation.id,
                    title = conversation.title.ifBlank { "新对话" },
                    updatedAt = conversation.updatedAt,
                    messageCount = conversation.messages.size
                )
            )
            writeIndex(index.sortedByDescending { it.updatedAt }.take(MAX_CONVERSATIONS))
        }
    }

    suspend fun rename(conversationId: String, newTitle: String, isManual: Boolean = true) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val clean = newTitle.trim().take(40).ifBlank { "新对话" }
            val file = conversationFile(conversationId)
            if (file.exists()) {
                val conv = runCatching { fromJson(JSONObject(file.readText(Charsets.UTF_8))) }.getOrNull()
                if (conv != null) {
                    atomicWrite(
                        file,
                        toJson(
                            conv.copy(
                                title = clean,
                                updatedAt = System.currentTimeMillis(),
                                titleCustomized = conv.titleCustomized || isManual
                            )
                        ).toString()
                    )
                }
            }
            val updated = readIndex().map {
                if (it.id == conversationId) it.copy(title = clean, updatedAt = System.currentTimeMillis()) else it
            }.sortedByDescending { it.updatedAt }
            writeIndex(updated)
        }
    }

    suspend fun delete(conversationId: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            conversationFile(conversationId).delete()
            writeIndex(readIndex().filterNot { it.id == conversationId })
        }
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        mutex.withLock {
            storageDir.listFiles()?.forEach { it.delete() }
        }
    }

    fun newConversation(title: String = "新对话"): AiConversation {
        val now = System.currentTimeMillis()
        return AiConversation(
            id = UUID.randomUUID().toString(),
            title = title,
            createdAt = now,
            updatedAt = now,
            messages = emptyList()
        )
    }

    private fun indexFile() = File(storageDir, "index.json")

    private fun conversationFile(id: String): File {
        val safe = id.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return File(storageDir, "chat_$safe.json")
    }

    private fun readIndex(): List<AiConversationSummary> = runCatching {
        val f = indexFile()
        if (!f.exists()) return emptyList()
        val arr = JSONArray(f.readText(Charsets.UTF_8))
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(
                    AiConversationSummary(
                        id = obj.optString("id"),
                        title = obj.optString("title", "新对话"),
                        updatedAt = obj.optLong("updatedAt", 0L),
                        messageCount = obj.optInt("messageCount", 0)
                    )
                )
            }
        }.sortedByDescending { it.updatedAt }
    }.getOrDefault(emptyList())

    private fun writeIndex(items: List<AiConversationSummary>) {
        storageDir.mkdirs()
        val arr = JSONArray().apply {
            items.forEach {
                put(
                    JSONObject()
                        .put("id", it.id)
                        .put("title", it.title)
                        .put("updatedAt", it.updatedAt)
                        .put("messageCount", it.messageCount)
                )
            }
        }
        atomicWrite(indexFile(), arr.toString())
    }

    private fun toJson(conv: AiConversation): JSONObject = JSONObject()
        .put("id", conv.id)
        .put("title", conv.title)
        .put("createdAt", conv.createdAt)
        .put("updatedAt", conv.updatedAt)
        .put("titleCustomized", conv.titleCustomized)
        .put("messages", JSONArray().apply {
            conv.messages.forEach { msg ->
                put(
                    JSONObject()
                        .put("id", msg.id)
                        .put("role", msg.role.name)
                        .put("content", msg.content)
                        .put("createdAt", msg.createdAt)
                        .put("contextSummary", msg.contextSummary ?: JSONObject.NULL)
                        .put("error", msg.error ?: JSONObject.NULL)
                        .put("reasoning", msg.reasoning)
                )
            }
        })

    private fun fromJson(obj: JSONObject): AiConversation {
        val arr = obj.optJSONArray("messages")
        val msgs = buildList {
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val m = arr.optJSONObject(i) ?: continue
                    add(
                        AiMessage(
                            id = m.optString("id"),
                            role = runCatching { AiMessageRole.valueOf(m.optString("role")) }
                                .getOrDefault(AiMessageRole.USER),
                            content = m.optString("content"),
                            createdAt = m.optLong("createdAt", 0L),
                            contextSummary = m.optString("contextSummary").takeIf { it.isNotBlank() && it != "null" },
                            error = m.optString("error").takeIf { it.isNotBlank() && it != "null" },
                            reasoning = m.optString("reasoning").takeIf { it != "null" }.orEmpty()
                        )
                    )
                }
            }
        }
        return AiConversation(
            id = obj.optString("id"),
            title = obj.optString("title", "新对话"),
            createdAt = obj.optLong("createdAt", 0L),
            updatedAt = obj.optLong("updatedAt", 0L),
            messages = msgs,
            titleCustomized = obj.optBoolean("titleCustomized", false)
        )
    }

    private fun atomicWrite(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }

    companion object {
        private const val MAX_CONVERSATIONS = 100
    }
}
