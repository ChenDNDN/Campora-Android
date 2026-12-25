package cn.campora.app.feature.ai

/** Supported LLM wire protocols. v1 ships OpenAI-compatible Chat Completions;
 *  additional native protocols can be added without modifying chat state or UI. */
internal enum class AiProtocol(val label: String) {
    OPENAI_COMPATIBLE("OpenAI 兼容接口")
}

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
    val error: String? = null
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
    val messages: List<AiMessage> = emptyList()
)

internal enum class AiErrorKind(val userMessage: String) {
    NOT_CONFIGURED("尚未配置 AI 服务，请前往设置填写 API 地址、密钥和模型。"),
    DISABLED("AI 功能当前已关闭，可在设置中重新开启。"),
    INVALID_URL("API Base URL 无效，必须为安全的 HTTPS 公网地址。"),
    UNAUTHORIZED("API Key 无效或无权限（HTTP 401/403），请检查密钥配置。"),
    QUOTA_OR_RATE_LIMIT("请求频率受限或账户余额不足（HTTP 402/429），请稍后重试。"),
    SERVER_ERROR("模型服务暂时异常，请稍后重试。"),
    TIMEOUT("请求超时，请检查网络或稍后重试。"),
    NETWORK("网络连接失败，请检查当前网络状态。"),
    CANCELLED("已停止生成。"),
    UNKNOWN("请求失败，请稍后重试。")
}

internal class AiProviderException(
    val kind: AiErrorKind,
    val detail: String = kind.userMessage,
    cause: Throwable? = null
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
        requestedScopes = setOf(AiContextScope.TIMETABLE, AiContextScope.ASSIGNMENTS, AiContextScope.EXAMS),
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
