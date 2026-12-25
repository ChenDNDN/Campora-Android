package cn.campora.app.feature.ai

import cn.campora.app.news.CampusNewsItem
import cn.campora.app.news.CampusNewsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

/** Unified state controller shared by the full drawer AI page and cross-page quick-action sheets.
 *  Retains active conversation, draft, and scroll position across bottom-tab switches. */
internal class AiAssistantController(
    private val scope: CoroutineScope,
    private val configRepo: AiConfigRepository,
    private val newsRepo: CampusNewsRepository,
    private val chatStore: AiChatStore,
    private val client: AiProviderClient
) {
    private val _conversation = MutableStateFlow(chatStore.newConversation())
    val conversation: StateFlow<AiConversation> = _conversation.asStateFlow()

    private val _history = MutableStateFlow<List<AiConversationSummary>>(emptyList())
    val history: StateFlow<List<AiConversationSummary>> = _history.asStateFlow()

    private val _draft = MutableStateFlow("")
    val draft: StateFlow<String> = _draft.asStateFlow()

    private val _generating = MutableStateFlow(false)
    val generating: StateFlow<Boolean> = _generating.asStateFlow()

    private val _pendingAttachment = MutableStateFlow<AiContextAttachment?>(null)
    val pendingAttachment: StateFlow<AiContextAttachment?> = _pendingAttachment.asStateFlow()

    private val _quickSheet = MutableStateFlow<AiQuickSheetState?>(null)
    val quickSheet: StateFlow<AiQuickSheetState?> = _quickSheet.asStateFlow()

    private val _pendingAuthAction = MutableStateFlow<AiQuickActionKind?>(null)
    val pendingAuthAction: StateFlow<AiQuickActionKind?> = _pendingAuthAction.asStateFlow()

    private val _testStatus = MutableStateFlow<String?>(null)
    val testStatus: StateFlow<String?> = _testStatus.asStateFlow()

    private val _diagnostic = MutableStateFlow<AiDiagnosticResult?>(null)
    val diagnostic: StateFlow<AiDiagnosticResult?> = _diagnostic.asStateFlow()

    private val _testing = MutableStateFlow(false)
    val testing: StateFlow<Boolean> = _testing.asStateFlow()

    private val _availableModels = MutableStateFlow<List<String>>(emptyList())
    val availableModels: StateFlow<List<String>> = _availableModels.asStateFlow()

    private val _fetchingModels = MutableStateFlow(false)
    val fetchingModels: StateFlow<Boolean> = _fetchingModels.asStateFlow()

    private val _modelsError = MutableStateFlow<String?>(null)
    val modelsError: StateFlow<String?> = _modelsError.asStateFlow()

    var savedScrollIndex: Int = 0
    var savedScrollOffset: Int = 0

    private var streamJob: Job? = null
    private var sheetJob: Job? = null

    init {
        scope.launch { refreshHistory() }
    }

    fun updateDraft(text: String) {
        _draft.value = text
    }

    fun clearPendingAttachment() {
        _pendingAttachment.value = null
    }

    fun dismissAuthPrompt() {
        _pendingAuthAction.value = null
    }

    suspend fun refreshHistory() {
        _history.value = chatStore.listSummaries()
    }

    fun startNewConversation() {
        stopGeneration()
        _conversation.value = chatStore.newConversation()
        _pendingAttachment.value = null
        savedScrollIndex = 0
        savedScrollOffset = 0
    }

    fun openConversation(id: String) {
        stopGeneration()
        scope.launch {
            val loaded = chatStore.load(id) ?: return@launch
            _conversation.value = loaded
            _pendingAttachment.value = null
            savedScrollIndex = 0
            savedScrollOffset = 0
        }
    }

    fun renameConversation(id: String, newTitle: String) {
        scope.launch {
            val clean = newTitle.trim().ifBlank { "新对话" }
            chatStore.rename(id, clean, isManual = true)
            if (_conversation.value.id == id) {
                _conversation.value = _conversation.value.copy(title = clean, titleCustomized = true)
            }
            refreshHistory()
        }
    }

    fun selectModel(modelId: String) {
        val clean = modelId.trim()
        if (clean.isEmpty()) return
        scope.launch { configRepo.setModel(clean) }
    }

    fun deleteConversation(id: String) {
        scope.launch {
            chatStore.delete(id)
            if (_conversation.value.id == id) {
                _conversation.value = chatStore.newConversation()
            }
            refreshHistory()
        }
    }

    fun clearAllHistory() {
        stopGeneration()
        scope.launch {
            chatStore.clearAll()
            _conversation.value = chatStore.newConversation()
            refreshHistory()
        }
    }

    fun triggerQuickAction(action: AiQuickActionKind, academicData: JSONObject?) {
        val authorized = configRepo.config.value.authorizedScopes
        val missing = action.requestedScopes - authorized
        if (missing.isNotEmpty() && (action.requestedScopes intersect authorized).isEmpty()) {
            _pendingAuthAction.value = action
            return
        }
        val attachment = CampusContextBuilder.build(
            requestedScopes = action.requestedScopes,
            authorizedScopes = authorized,
            academicData = academicData,
            newsItems = newsRepo.state.value.items,
            userPrefs = configRepo.config.value.userPrefs
        )
        _pendingAttachment.value = attachment
        sendMessage(action.defaultPrompt, attachment)
    }

    fun authorizeAndRunQuickAction(action: AiQuickActionKind, academicData: JSONObject?) {
        _pendingAuthAction.value = null
        scope.launch {
            action.requestedScopes.forEach { configRepo.setScopeAuthorized(it, true) }
            val attachment = CampusContextBuilder.build(
                requestedScopes = action.requestedScopes,
                authorizedScopes = configRepo.config.value.authorizedScopes + action.requestedScopes,
                academicData = academicData,
                newsItems = newsRepo.state.value.items,
                userPrefs = configRepo.config.value.userPrefs
            )
            _pendingAttachment.value = attachment
            sendMessage(action.defaultPrompt, attachment)
        }
    }

    fun sendDraft() {
        val text = _draft.value.trim()
        if (text.isEmpty() || _generating.value) return
        _draft.value = ""
        val attachment = _pendingAttachment.value
        _pendingAttachment.value = null
        sendMessage(text, attachment)
    }

    fun sendMessage(userText: String, attachment: AiContextAttachment? = null) {
        val clean = userText.trim()
        if (clean.isEmpty()) return
        stopGeneration()

        val now = System.currentTimeMillis()
        val current = _conversation.value
        val title = if (current.messages.isEmpty()) fallbackConversationTitle(clean) else current.title
        val userMsg = AiMessage(
            id = UUID.randomUUID().toString(),
            role = AiMessageRole.USER,
            content = clean,
            createdAt = now,
            contextSummary = attachment?.label
        )
        val assistantMsgId = UUID.randomUUID().toString()
        val assistantMsg = AiMessage(
            id = assistantMsgId,
            role = AiMessageRole.ASSISTANT,
            content = "",
            createdAt = now,
            isStreaming = true
        )
        val updated = current.copy(
            title = title,
            updatedAt = now,
            messages = current.messages + userMsg + assistantMsg
        )
        _conversation.value = updated
        _generating.value = true

        streamJob = scope.launch {
            val cfg = configRepo.config.value
            val apiKey = configRepo.readApiKey()
            if (!cfg.enabled) {
                finishAssistantMessage(assistantMsgId, "", AiErrorKind.DISABLED.userMessage)
                return@launch
            }
            if (apiKey.isNullOrBlank() || cfg.baseUrl.isBlank() || cfg.model.isBlank()) {
                finishAssistantMessage(assistantMsgId, "", AiErrorKind.NOT_CONFIGURED.userMessage)
                return@launch
            }

            val wireMessages = buildList {
                val sys = buildString {
                    append(CampusContextBuilder.baseSystemPrompt)
                    if (attachment != null) {
                        append("\n\n").append(attachment.systemBlock)
                    }
                }
                add(AiMessageRole.SYSTEM to sys)
                // Keep bounded trailing window to control context length & token cost.
                updated.messages
                    .filter { it.id != assistantMsgId && it.error == null && it.content.isNotBlank() }
                    .takeLast(16)
                    .forEach { add(it.role to it.content) }
            }

            val buffer = StringBuilder()
            val reasoningBuffer = StringBuilder()
            try {
                client.streamChat(cfg.baseUrl, apiKey, cfg.model, wireMessages).collect { chunk ->
                    if (chunk.reasoning.isNotEmpty()) reasoningBuffer.append(chunk.reasoning)
                    if (chunk.content.isNotEmpty()) buffer.append(chunk.content)
                    updateAssistantChunk(assistantMsgId, buffer.toString(), reasoningBuffer.toString())
                }
                finishAssistantMessage(
                    assistantMsgId,
                    buffer.toString().ifBlank { "未返回内容。" },
                    null,
                    reasoningBuffer.toString()
                )
            } catch (_: CancellationException) {
                finishAssistantMessage(
                    assistantMsgId,
                    buffer.toString(),
                    if (buffer.isEmpty() && reasoningBuffer.isEmpty()) AiErrorKind.CANCELLED.userMessage else null,
                    reasoningBuffer.toString()
                )
            } catch (e: AiProviderException) {
                finishAssistantMessage(assistantMsgId, buffer.toString(), e.detail, reasoningBuffer.toString())
            } catch (_: Throwable) {
                finishAssistantMessage(assistantMsgId, buffer.toString(), AiErrorKind.UNKNOWN.userMessage, reasoningBuffer.toString())
            }
        }
    }

    fun regenerateLast() {
        if (_generating.value) return
        val msgs = _conversation.value.messages
        val lastUserIdx = msgs.indexOfLast { it.role == AiMessageRole.USER }
        if (lastUserIdx < 0) return
        val lastUser = msgs[lastUserIdx]
        val trimmed = _conversation.value.copy(messages = msgs.take(lastUserIdx))
        _conversation.value = trimmed
        sendMessage(lastUser.content, attachment = null)
    }

    fun stopGeneration() {
        streamJob?.cancel()
        streamJob = null
        _generating.value = false
    }

    fun openQuickSheet(
        title: String,
        prompt: String,
        attachment: AiContextAttachment
    ) {
        sheetJob?.cancel()
        _quickSheet.value = AiQuickSheetState(
            title = title,
            userPrompt = prompt,
            attachment = attachment,
            generating = true
        )
        sheetJob = scope.launch {
            val cfg = configRepo.config.value
            val apiKey = configRepo.readApiKey()
            if (!cfg.enabled) {
                _quickSheet.value = _quickSheet.value?.copy(generating = false, error = AiErrorKind.DISABLED.userMessage)
                return@launch
            }
            if (apiKey.isNullOrBlank() || cfg.baseUrl.isBlank() || cfg.model.isBlank()) {
                _quickSheet.value = _quickSheet.value?.copy(generating = false, error = AiErrorKind.NOT_CONFIGURED.userMessage)
                return@launch
            }
            val messages = listOf(
                AiMessageRole.SYSTEM to (CampusContextBuilder.baseSystemPrompt + "\n\n" + attachment.systemBlock),
                AiMessageRole.USER to prompt
            )
            val buffer = StringBuilder()
            try {
                client.streamChat(cfg.baseUrl, apiKey, cfg.model, messages).collect { chunk ->
                    if (chunk.content.isNotEmpty()) {
                        buffer.append(chunk.content)
                        _quickSheet.value = _quickSheet.value?.copy(answer = buffer.toString(), generating = true, error = null)
                    }
                }
                _quickSheet.value = _quickSheet.value?.copy(generating = false)
            } catch (_: CancellationException) {
                _quickSheet.value = _quickSheet.value?.copy(generating = false)
            } catch (e: AiProviderException) {
                _quickSheet.value = _quickSheet.value?.copy(generating = false, error = e.detail)
            } catch (_: Throwable) {
                _quickSheet.value = _quickSheet.value?.copy(generating = false, error = AiErrorKind.UNKNOWN.userMessage)
            }
        }
    }

    fun openNewsQuickSheet(item: CampusNewsItem) {
        val attachment = CampusContextBuilder.buildSingleNewsAttachment(item)
        openQuickSheet(
            title = "AI 资讯总结",
            prompt = "请总结这篇文章的核心要点，提取适用对象、报名条件、活动地点与关键时间节点，并注明原文来源。原文未提及的内容写「原文未提及」。",
            attachment = attachment
        )
    }

    fun closeQuickSheet() {
        sheetJob?.cancel()
        sheetJob = null
        _quickSheet.value = null
    }

    /** Hands off the bottom-sheet context and Q&A into a full drawer conversation. */
    fun continueQuickSheetInAssistant(): Boolean {
        val sheet = _quickSheet.value ?: return false
        closeQuickSheet()
        stopGeneration()
        val now = System.currentTimeMillis()
        val userMsg = AiMessage(
            id = UUID.randomUUID().toString(),
            role = AiMessageRole.USER,
            content = sheet.userPrompt,
            createdAt = now,
            contextSummary = sheet.attachment.label
        )
        val assistantMsg = AiMessage(
            id = UUID.randomUUID().toString(),
            role = AiMessageRole.ASSISTANT,
            content = sheet.answer.ifBlank { sheet.error ?: "尚未生成回答。" },
            createdAt = now,
            error = if (sheet.answer.isBlank()) sheet.error else null
        )
        val conv = chatStore.newConversation(title = sheet.title).copy(
            messages = listOf(userMsg, assistantMsg),
            updatedAt = now
        )
        _conversation.value = conv
        _pendingAttachment.value = sheet.attachment
        scope.launch {
            chatStore.save(conv)
            refreshHistory()
        }
        return true
    }

    fun testConnection(baseUrl: String, model: String, pendingApiKey: String?) {
        if (_testing.value) return
        _testing.value = true
        _testStatus.value = "正在测试连接…"
        _diagnostic.value = null
        scope.launch {
            val key = pendingApiKey?.let(AiConfigRepository::sanitizeApiKey)?.takeIf { it.isNotBlank() }
                ?: configRepo.readApiKey()
            if (key.isNullOrBlank()) {
                val res = AiDiagnosticResult(ok = false, summary = "请先输入 API Key", endpoint = "")
                _diagnostic.value = res
                _testStatus.value = res.summary
                _testing.value = false
                return@launch
            }
            val result = client.testConnection(baseUrl, key, model)
            _diagnostic.value = result
            _testStatus.value = result.summary
            _testing.value = false
        }
    }

    fun fetchModels(baseUrl: String, pendingApiKey: String?) {
        if (_fetchingModels.value) return
        _fetchingModels.value = true
        _modelsError.value = null
        scope.launch {
            val key = pendingApiKey?.let(AiConfigRepository::sanitizeApiKey)?.takeIf { it.isNotBlank() }
                ?: configRepo.readApiKey()
            if (key.isNullOrBlank()) {
                _modelsError.value = "请先输入 API Key 再拉取模型列表"
                _fetchingModels.value = false
                return@launch
            }
            val result = client.listModels(baseUrl, key)
            result.onSuccess { list ->
                _availableModels.value = list
                _modelsError.value = null
            }.onFailure { err ->
                _availableModels.value = emptyList()
                _modelsError.value = (err as? AiProviderException)?.detail ?: "获取模型列表失败，请手动输入模型名"
            }
            _fetchingModels.value = false
        }
    }

    fun clearModelsError() {
        _modelsError.value = null
    }

    private fun updateAssistantChunk(messageId: String, content: String, reasoning: String = "") {
        val conv = _conversation.value
        _conversation.value = conv.copy(
            messages = conv.messages.map {
                if (it.id == messageId) it.copy(content = content, reasoning = reasoning, isStreaming = true) else it
            }
        )
    }

    private fun finishAssistantMessage(messageId: String, content: String, error: String?, reasoning: String = "") {
        val now = System.currentTimeMillis()
        val conv = _conversation.value.copy(
            updatedAt = now,
            messages = _conversation.value.messages.map {
                if (it.id == messageId) it.copy(content = content, reasoning = reasoning, isStreaming = false, error = error) else it
            }
        )
        _conversation.value = conv
        _generating.value = false
        scope.launch {
            chatStore.save(conv)
            refreshHistory()
            maybeGenerateConversationTitle(conv, content, error)
        }
    }

    /** Silently generates a concise 4–12 char title after the first clean reply.
     *  Never overwrites manual renames and silently retains the local fallback on any error. */
    private suspend fun maybeGenerateConversationTitle(
        conv: AiConversation,
        assistantReply: String,
        error: String?
    ) {
        if (error != null || assistantReply.isBlank() || conv.titleCustomized) return
        val cfg = configRepo.config.value
        if (!cfg.autoGenerateTitle || !cfg.enabled) return
        val userMessages = conv.messages.filter { it.role == AiMessageRole.USER && it.content.isNotBlank() }
        if (userMessages.size != 1) return
        val apiKey = configRepo.readApiKey() ?: return
        val prompt = buildString {
            append("请为以下对话生成一个4到12字的简洁标题，直接输出标题本身，不要加引号、书名号或句号。\n")
            append("用户：").append(userMessages.first().content.take(300)).append("\n")
            append("助手：").append(assistantReply.take(400))
        }
        val raw = client.completeOnce(
            baseUrl = cfg.baseUrl,
            apiKey = apiKey,
            model = cfg.model,
            messages = listOf(AiMessageRole.USER to prompt)
        ).getOrNull() ?: return
        val generated = fallbackConversationTitle(raw, maxChars = 16)
        if (generated.isBlank() || generated == "新对话") return
        val latest = _conversation.value
        if (latest.id == conv.id && latest.titleCustomized) return
        chatStore.rename(conv.id, generated, isManual = false)
        if (_conversation.value.id == conv.id && !_conversation.value.titleCustomized) {
            _conversation.value = _conversation.value.copy(title = generated)
        }
        refreshHistory()
    }
}
