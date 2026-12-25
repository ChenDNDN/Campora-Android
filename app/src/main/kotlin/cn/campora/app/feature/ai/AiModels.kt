package cn.campora.app.feature.ai

/** Supported LLM wire protocols. v1 ships OpenAI-compatible Chat Completions;
 *  additional native protocols can be added without modifying chat state or UI. */
internal enum class AiProtocol(val label: String) {
    OPENAI_COMPATIBLE("OpenAI 兼容接口")
}

/** One-tap provider endpoint presets to minimize mobile typing mistakes. */
internal data class AiProviderPreset(
    val id: String,
    val label: String,
    val baseUrl: String,
    val defaultModel: String
)

internal object AiProviderPresets {
    val all: List<AiProviderPreset> = listOf(
        AiProviderPreset("openai", "OpenAI", "https://api.openai.com/v1", "gpt-4o-mini"),
        AiProviderPreset("deepseek", "DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat"),
        AiProviderPreset("dashscope", "阿里云百炼", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus"),
        AiProviderPreset("zhipu", "智谱 GLM", "https://open.bigmodel.cn/api/paas/v4", "glm-4-flash"),
        AiProviderPreset("kimi", "Kimi", "https://api.moonshot.cn/v1", "moonshot-v1-8k"),
        AiProviderPreset("siliconflow", "SiliconFlow", "https://api.siliconflow.cn/v1", "deepseek-ai/DeepSeek-V3"),
        AiProviderPreset("openrouter", "OpenRouter", "https://openrouter.ai/api/v1", "openai/gpt-4o-mini"),
        AiProviderPreset("custom", "自定义", "", "")
    )
}

/** Incremental streaming chunk supporting both final content and reasoning traces (e.g. DeepSeek-R1). */
internal data class AiStreamChunk(
    val content: String = "",
    val reasoning: String = ""
)

/** Structured connection test diagnostic (NEVER contains the user's API key). */
internal data class AiDiagnosticResult(
    val ok: Boolean,
    val summary: String,
    val endpoint: String,
    val httpCode: Int? = null,
    val serverMessage: String? = null,
    val latencyMs: Long? = null
)

/** Independently authorized campus data scopes. All default to false. */
internal enum class AiContextScope(val label: String, val description: String) {
    TIMETABLE("课程表", "仅包含课程名称、星期、节次、周次与教室"),
    ASSIGNMENTS("作业", "仅包含作业标题、课程与截止时间"),
    EXAMS("考试", "仅包含考试科目、时间与考场"),
    NEWS("校园资讯", "仅包含已同步或导入的公开/授权资讯摘要与正文"),
    PROFILE_PREFS("学业偏好", "仅包含你主动填写的校区、专业、年级与关注词")
}

internal data class AiUserPrefs(
    val campus: String = "",
    val major: String = "",
    val grade: String = "",
    val keywords: String = ""
)

/** Non-sensitive AI service configuration persisted in DataStore.
 *  The API key is NEVER stored in this object and lives solely in [KeyStoreAesGcmVault]. */
internal data class AiConfig(
    val enabled: Boolean = true,
    val protocol: AiProtocol = AiProtocol.OPENAI_COMPATIBLE,
    val baseUrl: String = "https://api.openai.com/v1",
    val model: String = "gpt-4o-mini",
    val autoGenerateTitle: Boolean = true,
    val authorizedScopes: Set<AiContextScope> = emptySet(),
    val userPrefs: AiUserPrefs = AiUserPrefs()
) {
    fun isReady(hasApiKey: Boolean): Boolean =
        enabled && hasApiKey && baseUrl.isNotBlank() && model.isNotBlank()
}

internal enum class AiMessageRole { SYSTEM, USER, ASSISTANT }

internal data class AiMessage(
    val id: String,
    val role: AiMessageRole,
    val content: String,
    val createdAt: Long = System.currentTimeMillis(),
    val contextSummary: String? = null,
    val isStreaming: Boolean = false,
    val error: String? = null,
    val reasoning: String = ""
)

internal data class AiConversationSummary(
    val id: String,
    val title: String,
    val updatedAt: Long,
    val messageCount: Int
)

internal data class AiConversation(
    val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val messages: List<AiMessage> = emptyList(),
    val titleCustomized: Boolean = false
)

/** Pure detent snapping math for the 50% -> 80% draggable AI bottom drawer. */
internal object AiDrawerMath {
    const val HALF_FRACTION = 0.50f
    const val EXPANDED_FRACTION = 0.80f
    const val MAX_FRACTION = 0.85f
    const val DISMISS_THRESHOLD = 0.30f
    const val EXPAND_MIDPOINT = 0.65f
    private const val FLING_THRESHOLD_PX_PER_SEC = 900f

    fun resolveAiDrawerTarget(currentFraction: Float, velocityY: Float): Float {
        val f = currentFraction.coerceIn(0f, MAX_FRACTION)
        return when {
            velocityY > FLING_THRESHOLD_PX_PER_SEC -> {
                if (f > EXPAND_MIDPOINT) HALF_FRACTION else 0f
            }
            velocityY < -FLING_THRESHOLD_PX_PER_SEC -> {
                if (f < DISMISS_THRESHOLD) HALF_FRACTION else EXPANDED_FRACTION
            }
            f < DISMISS_THRESHOLD -> 0f
            f >= EXPAND_MIDPOINT -> EXPANDED_FRACTION
            else -> HALF_FRACTION
        }
    }
}

private val titleMarkdownChars = Regex("[`*_~>#]+")
private val titleWhitespace = Regex("\\s+")
private val titleLeadingFiller = Regex("^(请问|麻烦|帮我看看|帮我分析|帮我|请帮我|看看|你好|您好|可以帮我|能不能|我想问|我想知道|请|嘿|嗨)[，,、：:。!！\\s]*")
private val titleTrailingPunct = Regex("[，,。！？!?；;：:“”\"'（）()]+$")

/** Produces a clean, concise fallback conversation title locally without extra token cost. */
internal fun fallbackConversationTitle(raw: String, maxChars: Int = 18): String {
    var s = raw.replace('\r', ' ').replace('\n', ' ')
        .replace(titleMarkdownChars, "")
        .replace(titleWhitespace, " ")
        .trim()
    repeat(2) { s = s.replace(titleLeadingFiller, "").trim() }
    s = s.replace(titleTrailingPunct, "").trim()
    if (s.isEmpty()) return "新对话"
    val firstClause = s.split(Regex("[。！？!?；;\n]")).firstOrNull()?.trim().orEmpty().ifBlank { s }
    return if (firstClause.length <= maxChars) firstClause else firstClause.take(maxChars).trimEnd()
}

internal enum class AiErrorKind(val userMessage: String) {
    NOT_CONFIGURED("尚未配置 AI 服务，请前往设置填写 API 地址、密钥和模型。"),
    DISABLED("AI 功能当前已关闭，可在设置中重新开启。"),
    INVALID_URL("API Base URL 无效，必须为安全的 HTTPS 公网地址。"),
    BAD_REQUEST("请求参数或模型不被服务商接受（HTTP 400）。"),
    UNAUTHORIZED("API Key 无效或已失效（HTTP 401），请检查密钥是否复制完整且无多余空格。"),
    FORBIDDEN("访问被拒绝或被安全网关拦截（HTTP 403），请检查密钥权限、余额或中转站限制。"),
    NOT_FOUND("接口路径或模型不存在（HTTP 404），请检查 Base URL（通常以 /v1 结尾）与模型名。"),
    QUOTA_OR_RATE_LIMIT("请求频率受限或账户余额不足（HTTP 402/429），请稍后重试。"),
    SERVER_ERROR("模型服务暂时异常（HTTP 5xx），请稍后重试。"),
    DNS_ERROR("无法解析服务商域名，请检查 Base URL 拼写与当前网络 DNS。"),
    TLS_ERROR("HTTPS 证书校验失败，请检查系统时间或服务商 SSL 证书配置。"),
    TIMEOUT("请求超时，请检查网络或代理状态后重试。"),
    NETWORK("网络连接失败，请检查当前网络或服务商可达性。"),
    CANCELLED("已停止生成。"),
    UNKNOWN("请求失败，请稍后重试。")
}

internal class AiProviderException(
    val kind: AiErrorKind,
    val detail: String = kind.userMessage,
    cause: Throwable? = null,
    val endpoint: String = "",
    val httpCode: Int? = null,
    val serverMessage: String? = null
) : Exception(detail, cause)

internal enum class AiQuickActionKind(
    val label: String,
    val subtitle: String,
    val requestedScopes: Set<AiContextScope>,
    val defaultPrompt: String
) {
    CAMPUS_BRIEFING(
        label = "校园简报",
        subtitle = "汇总最新资讯与行动建议",
        requestedScopes = setOf(AiContextScope.NEWS, AiContextScope.PROFILE_PREFS),
        defaultPrompt = "请基于我已授权的校园资讯，生成一份简洁、附带原文来源和关键时间节点的每日校园简报，并标出与我相关的建议行动。"
    ),
    IMPORTANT_NOTICES(
        label = "重要通知",
        subtitle = "筛选考试、报名与截止时间",
        requestedScopes = setOf(AiContextScope.NEWS, AiContextScope.PROFILE_PREFS),
        defaultPrompt = "请从已授权的校园资讯中筛选出考试、选课、报名、奖助学金、竞赛等时间敏感的重要通知，提取适用对象、截止时间和原文来源。"
    ),
    TIMETABLE_ANALYSIS(
        label = "课表分析",
        subtitle = "分析课程密度与空闲时段",
        requestedScopes = setOf(AiContextScope.TIMETABLE),
        defaultPrompt = "请结合我已授权的课表，分析课程安排、每天课程密度、大段空闲时段以及可能存在的冲突或赶课提醒。"
    ),
    STUDY_PLAN(
        label = "学习规划",
        subtitle = "结合课表、作业与考试安排",
        requestedScopes = setOf(
            AiContextScope.TIMETABLE,
            AiContextScope.ASSIGNMENTS,
            AiContextScope.EXAMS,
            AiContextScope.PROFILE_PREFS
        ),
        defaultPrompt = "请结合我已授权的课表、待办作业与考试安排，生成一份本周可执行的学习规划和优先级建议。"
    )
}

/** Explicit preview of the sanitized campus context attached to a prompt. */
internal data class AiContextAttachment(
    val label: String,
    val scopes: Set<AiContextScope>,
    val systemBlock: String,
    val previewText: String,
    val itemCount: Int
)

/** State for the unified cross-page AI bottom sheet (`资讯详情 / 课表 / 作业 / 考试`). */
internal data class AiQuickSheetState(
    val title: String,
    val userPrompt: String,
    val attachment: AiContextAttachment,
    val answer: String = "",
    val generating: Boolean = false,
    val error: String? = null
)
