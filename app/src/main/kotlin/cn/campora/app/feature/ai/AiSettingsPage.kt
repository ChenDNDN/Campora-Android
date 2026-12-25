package cn.campora.app.feature.ai

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.campora.app.design.*
import cn.campora.app.news.CampusNewsRepository
import cn.campora.app.school.AccountCard
import kotlinx.coroutines.launch

/** Native Campora grouped-capsule AI settings page (`AccountCard` + `CampusToggle` + soft inline fields).
 *  Organized into 4 sections: Service & Status, Provider & Model, Context Authorization & Prefs, Privacy & Cleanup. */
@Composable
internal fun AiSettingsPage(
    configRepo: AiConfigRepository,
    assistant: AiAssistantController,
    newsRepo: CampusNewsRepository
) {
    val dark = LocalCampusDark.current
    val panel = CampusPalette.panel(dark)
    val card = CampusPalette.card(dark)
    val outline = CampusPalette.cardBorder(dark)
    val ink = CampusPalette.ink(dark)
    val muted = CampusPalette.muted(dark)
    val accent = CampusPalette.accent(dark)
    val onAccent = CampusPalette.onAccent(dark)
    val danger = CampusPalette.danger(dark)
    val toast = LocalCampusToast.current
    val scope = rememberCoroutineScope()

    val config by configRepo.config.collectAsStateWithLifecycle()
    val hasKey by configRepo.hasApiKey.collectAsStateWithLifecycle()
    val keyPreview by configRepo.apiKeyPreview.collectAsStateWithLifecycle()
    val testing by assistant.testing.collectAsStateWithLifecycle()
    val testStatus by assistant.testStatus.collectAsStateWithLifecycle()
    val diagnostic by assistant.diagnostic.collectAsStateWithLifecycle()
    val availableModels by assistant.availableModels.collectAsStateWithLifecycle()
    val fetchingModels by assistant.fetchingModels.collectAsStateWithLifecycle()
    val modelsError by assistant.modelsError.collectAsStateWithLifecycle()

    var enabled by remember(config.enabled) { mutableStateOf(config.enabled) }
    var autoTitle by remember(config.autoGenerateTitle) { mutableStateOf(config.autoGenerateTitle) }
    var baseUrl by remember(config.baseUrl) { mutableStateOf(config.baseUrl) }
    var model by remember(config.model) { mutableStateOf(config.model) }
    var apiKeyInput by remember { mutableStateOf("") }
    var modelPickerOpen by remember { mutableStateOf(false) }
    var modelQuery by remember { mutableStateOf("") }
    var campusPref by remember(config.userPrefs.campus) { mutableStateOf(config.userPrefs.campus) }
    var majorPref by remember(config.userPrefs.major) { mutableStateOf(config.userPrefs.major) }
    var gradePref by remember(config.userPrefs.grade) { mutableStateOf(config.userPrefs.grade) }
    var keywordsPref by remember(config.userPrefs.keywords) { mutableStateOf(config.userPrefs.keywords) }

    var confirmClearHistory by remember { mutableStateOf(false) }
    var confirmClearCache by remember { mutableStateOf(false) }
    var confirmDeleteKey by remember { mutableStateOf(false) }

    val isReady = config.isReady(hasKey)

    Column(
        Modifier.fillMaxWidth().padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Section 1: Service switch & status
        AiSettingsSection(title = "AI 服务与状态", muted = muted) {
            AccountCard(panel, outline) {
                Row(
                    Modifier.fillMaxWidth().settingsRowHeight()
                        .toggleable(
                            value = enabled,
                            role = Role.Switch,
                            interactionSource = rememberCampusPressSource(),
                            indication = LocalIndication.current,
                            onValueChange = {
                                enabled = it
                                scope.launch { configRepo.setEnabled(it) }
                            }
                        )
                        .padding(horizontal = SettingsCapsule.horizontal, vertical = SettingsCapsule.vertical),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("启用 AI 助手", fontSize = 16.sp, color = ink)
                        Text("关闭后不发起任何模型请求", fontSize = 12.sp, color = muted)
                    }
                    CampusToggle(enabled)
                }
                SettingsCapsuleDivider()
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = SettingsCapsule.horizontal, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("服务状态", fontSize = 14.sp, color = ink)
                    Text(
                        text = when {
                            !enabled -> "已关闭"
                            isReady -> "已就绪 · ${config.model}"
                            else -> "待配置 API Key"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isReady && enabled) CampusPalette.success(dark) else muted
                    )
                }
            }
            CampusHintNote(
                "当前协议：${config.protocol.label}。API Key 仅使用 Android Keystore 加密保存在本机，不会上传至 Campora 服务端。",
                color = muted,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        }

        // Section 2: Provider & Model
        AiSettingsSection(title = "服务商与模型", muted = muted) {
            // One-tap provider preset chips
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AiProviderPresets.all.forEach { preset ->
                    val selected = preset.baseUrl.isNotBlank() &&
                        baseUrl.trim().trimEnd('/').equals(preset.baseUrl.trimEnd('/'), ignoreCase = true)
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) accent else CampusPalette.control(dark))
                            .campusClickable {
                                if (preset.baseUrl.isNotBlank()) {
                                    baseUrl = preset.baseUrl
                                    model = preset.defaultModel
                                } else {
                                    baseUrl = ""
                                    model = ""
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = preset.label,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (selected) onAccent else ink
                        )
                    }
                }
            }

            AccountCard(panel, outline) {
                AiInlineFieldRow(
                    label = "Base URL",
                    value = baseUrl,
                    placeholder = "https://api.openai.com/v1",
                    ink = ink,
                    muted = muted,
                    accent = accent,
                    onValueChange = { baseUrl = it }
                )
                SettingsCapsuleDivider()
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = SettingsCapsule.horizontal, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("模型名称", fontSize = 12.sp, color = muted)
                        BasicTextField(
                            value = model,
                            onValueChange = { model = it },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 15.sp, color = ink),
                            cursorBrush = SolidColor(accent),
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { inner ->
                                if (model.isEmpty()) Text("gpt-4o-mini / deepseek-chat", fontSize = 15.sp, color = muted.copy(alpha = 0.65f))
                                inner()
                            }
                        )
                    }
                    Box(
                        Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(50))
                            .background(CampusPalette.control(dark))
                            .campusClickable(enabled = !fetchingModels) {
                                modelPickerOpen = true
                                modelQuery = ""
                                assistant.fetchModels(baseUrl, apiKeyInput.takeIf { it.isNotBlank() })
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(if (fetchingModels) "拉取中" else "获取模型", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = ink)
                    }
                }
                SettingsCapsuleDivider()
                AiInlineFieldRow(
                    label = if (hasKey) "API Key（已保存：$keyPreview）" else "API Key",
                    value = apiKeyInput,
                    placeholder = if (hasKey) "留空则保留现有密钥" else "sk-...",
                    ink = ink,
                    muted = muted,
                    accent = accent,
                    isPassword = true,
                    onValueChange = { apiKeyInput = it }
                )
                SettingsCapsuleDivider()
                Row(
                    Modifier.fillMaxWidth().settingsRowHeight()
                        .toggleable(
                            value = autoTitle,
                            role = Role.Switch,
                            interactionSource = rememberCampusPressSource(),
                            indication = LocalIndication.current,
                            onValueChange = {
                                autoTitle = it
                                scope.launch { configRepo.setAutoGenerateTitle(it) }
                            }
                        )
                        .padding(horizontal = SettingsCapsule.horizontal, vertical = SettingsCapsule.vertical),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("自动生成对话标题", fontSize = 15.sp, color = ink)
                        Text("首轮回复后静默提炼简短标题", fontSize = 12.sp, color = muted)
                    }
                    CampusToggle(autoTitle)
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(50)).background(accent)
                        .campusClickable {
                            scope.launch {
                                configRepo.saveConfig(
                                    enabled = enabled,
                                    baseUrl = baseUrl,
                                    model = model,
                                    userPrefs = AiUserPrefs(campusPref, majorPref, gradePref, keywordsPref)
                                )
                                if (apiKeyInput.isNotBlank()) {
                                    configRepo.saveApiKey(apiKeyInput)
                                    apiKeyInput = ""
                                }
                                toast?.show("已保存 AI 配置")
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("保存配置", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = onAccent)
                }
                Box(
                    Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(50))
                        .background(CampusPalette.control(dark))
                        .campusClickable(enabled = !testing) {
                            assistant.testConnection(baseUrl, model, apiKeyInput.takeIf { it.isNotBlank() })
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (testing) "测试中…" else "测试连接", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = ink)
                }
            }

            if (diagnostic != null) {
                val diag = diagnostic!!
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(panel)
                        .border(0.6.dp, outline, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (diag.ok) "✓ ${diag.summary}" else "✗ ${diag.summary}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (diag.ok) CampusPalette.success(dark) else ink
                    )
                    if (diag.endpoint.isNotBlank()) {
                        Text("请求地址：${diag.endpoint}", fontSize = 11.5.sp, color = muted)
                    }
                    if (!diag.serverMessage.isNullOrBlank()) {
                        Text(
                            text = "服务商返回${diag.httpCode?.let { "（HTTP $it）" }.orEmpty()}：${diag.serverMessage}",
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = muted
                        )
                    }
                }
            } else if (testStatus != null) {
                CampusHintNote(testStatus!!, color = muted, modifier = Modifier.padding(horizontal = 6.dp))
            }
        }

        // Section 3: Campus context authorization & preferences
        AiSettingsSection(title = "校园上下文授权", muted = muted) {
            AccountCard(panel, outline) {
                AiContextScope.entries.forEachIndexed { index, ctxScope ->
                    if (index > 0) SettingsCapsuleDivider()
                    val checked = ctxScope in config.authorizedScopes
                    Row(
                        Modifier.fillMaxWidth().settingsRowHeight()
                            .toggleable(
                                value = checked,
                                role = Role.Switch,
                                interactionSource = rememberCampusPressSource(),
                                indication = LocalIndication.current,
                                onValueChange = { scope.launch { configRepo.setScopeAuthorized(ctxScope, it) } }
                            )
                            .padding(horizontal = SettingsCapsule.horizontal, vertical = SettingsCapsule.vertical),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(ctxScope.label, fontSize = 15.sp, color = ink)
                            Text(ctxScope.description, fontSize = 12.sp, color = muted)
                        }
                        CampusToggle(checked)
                    }
                }
            }
            CampusHintNote(
                "通用对话默认不附带校园数据；仅在你主动使用校园快捷功能且开启对应授权时才会发送脱敏摘要。",
                color = muted,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
            AccountCard(panel, outline) {
                AiInlineFieldRow("校区（可选）", campusPref, "如：西土城 / 沙河", ink, muted, accent) { campusPref = it }
                SettingsCapsuleDivider()
                AiInlineFieldRow("专业（可选）", majorPref, "如：计算机科学与技术", ink, muted, accent) { majorPref = it }
                SettingsCapsuleDivider()
                AiInlineFieldRow("年级（可选）", gradePref, "如：大二 / 研一", ink, muted, accent) { gradePref = it }
                SettingsCapsuleDivider()
                AiInlineFieldRow("关注关键词（可选）", keywordsPref, "如：竞赛、奖学金、转专业", ink, muted, accent) { keywordsPref = it }
            }
        }

        // Section 4: Privacy & local data cleanup
        AiSettingsSection(title = "隐私与本地数据", muted = muted) {
            AccountCard(panel, outline) {
                Row(
                    Modifier.fillMaxWidth().settingsRowHeight()
                        .campusClickable { confirmClearHistory = true }
                        .padding(horizontal = SettingsCapsule.horizontal, vertical = SettingsCapsule.vertical),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("清空对话历史", Modifier.weight(1f), fontSize = 15.sp, color = ink)
                    Text("不可恢复", fontSize = 12.sp, color = muted)
                }
                SettingsCapsuleDivider()
                Row(
                    Modifier.fillMaxWidth().settingsRowHeight()
                        .campusClickable { confirmClearCache = true }
                        .padding(horizontal = SettingsCapsule.horizontal, vertical = SettingsCapsule.vertical),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("清空资讯摘要缓存", Modifier.weight(1f), fontSize = 15.sp, color = ink)
                    Text("本地缓存", fontSize = 12.sp, color = muted)
                }
                if (hasKey) {
                    SettingsCapsuleDivider()
                    Row(
                        Modifier.fillMaxWidth().settingsRowHeight()
                            .campusClickable { confirmDeleteKey = true }
                            .padding(horizontal = SettingsCapsule.horizontal, vertical = SettingsCapsule.vertical),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("删除已保存的 API Key", Modifier.weight(1f), fontSize = 15.sp, color = danger)
                    }
                }
            }
        }
    }

    if (modelPickerOpen) {
        val filtered = remember(availableModels, modelQuery) {
            val q = modelQuery.trim()
            if (q.isEmpty()) availableModels else availableModels.filter { it.contains(q, ignoreCase = true) }
        }
        AlertDialog(
            onDismissRequest = { modelPickerOpen = false },
            containerColor = card,
            title = { Text("选择可用模型", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ink) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .background(CampusPalette.control(dark))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        BasicTextField(
                            value = modelQuery,
                            onValueChange = { modelQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 14.sp, color = ink),
                            cursorBrush = SolidColor(accent),
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { inner ->
                                if (modelQuery.isEmpty()) Text("搜索模型", fontSize = 14.sp, color = muted)
                                inner()
                            }
                        )
                    }
                    when {
                        fetchingModels -> Text("正在从 /models 拉取可用模型…", fontSize = 13.sp, color = muted)
                        modelsError != null -> Text(modelsError!!, fontSize = 12.5.sp, lineHeight = 18.sp, color = muted)
                        filtered.isEmpty() -> Text("未找到匹配的模型，可直接关闭后手动填写。", fontSize = 13.sp, color = muted)
                        else -> LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(filtered, key = { it }) { id ->
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (id == model) accent.copy(alpha = 0.14f) else CampusPalette.control(dark))
                                        .campusClickable {
                                            model = id
                                            modelPickerOpen = false
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text(id, fontSize = 13.sp, color = ink)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { modelPickerOpen = false }) { Text("关闭") } }
        )
    }

    if (confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            containerColor = card,
            title = { Text("清空对话历史？", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ink) },
            text = { Text("将删除所有本地保存的 AI 对话记录，此操作无法撤销。", fontSize = 13.sp, color = muted) },
            dismissButton = { TextButton(onClick = { confirmClearHistory = false }) { Text("取消") } },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearHistory = false
                    assistant.clearAllHistory()
                    toast?.show("已清除所有 AI 对话历史")
                }) { Text("清空", color = danger) }
            }
        )
    }
    if (confirmClearCache) {
        AlertDialog(
            onDismissRequest = { confirmClearCache = false },
            containerColor = card,
            title = { Text("清空资讯摘要缓存？", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ink) },
            text = { Text("仅清理本地摘要缓存，不影响原始校园资讯。", fontSize = 13.sp, color = muted) },
            dismissButton = { TextButton(onClick = { confirmClearCache = false }) { Text("取消") } },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearCache = false
                    scope.launch {
                        newsRepo.clearSummaryCache()
                        toast?.show("已清除资讯摘要缓存")
                    }
                }) { Text("清空") }
            }
        )
    }
    if (confirmDeleteKey) {
        AlertDialog(
            onDismissRequest = { confirmDeleteKey = false },
            containerColor = card,
            title = { Text("删除 API Key？", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ink) },
            text = { Text("将从本机 Keystore 加密存储中永久移除当前 API Key。", fontSize = 13.sp, color = muted) },
            dismissButton = { TextButton(onClick = { confirmDeleteKey = false }) { Text("取消") } },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteKey = false
                    scope.launch {
                        configRepo.clearApiKey()
                        toast?.show("已删除 API Key")
                    }
                }) { Text("删除", color = danger) }
            }
        )
    }
}

@Composable
private fun AiSettingsSection(
    title: String,
    muted: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = muted,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        content()
    }
}

@Composable
private fun AiInlineFieldRow(
    label: String,
    value: String,
    placeholder: String,
    ink: Color,
    muted: Color,
    accent: Color,
    isPassword: Boolean = false,
    onValueChange: (String) -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = SettingsCapsule.horizontal, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(label, fontSize = 12.sp, color = muted)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            textStyle = TextStyle(fontSize = 15.sp, color = ink),
            cursorBrush = SolidColor(accent),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                if (value.isEmpty()) Text(placeholder, fontSize = 15.sp, color = muted.copy(alpha = 0.65f))
                inner()
            }
        )
    }
}
