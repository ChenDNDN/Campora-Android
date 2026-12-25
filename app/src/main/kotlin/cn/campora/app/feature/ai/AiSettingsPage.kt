package cn.campora.app.feature.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.campora.app.design.CampusPalette
import cn.campora.app.design.LocalCampusDark
import cn.campora.app.design.LocalCampusToast
import cn.campora.app.design.campusClickable
import cn.campora.app.news.CampusNewsRepository
import kotlinx.coroutines.launch

/** Settings screen for BYOK AI service configuration, Android Keystore API Key management,
 *  campus context authorization toggles, and local cache cleanup. */
@Composable
internal fun AiSettingsPage(
    configRepo: AiConfigRepository,
    assistant: AiAssistantController,
    newsRepo: CampusNewsRepository
) {
    val dark = LocalCampusDark.current
    val card = CampusPalette.card(dark)
    val ink = CampusPalette.ink(dark)
    val muted = CampusPalette.muted(dark)
    val accent = CampusPalette.accent(dark)
    val onAccent = CampusPalette.onAccent(dark)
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
    var baseUrl by remember(config.baseUrl) { mutableStateOf(config.baseUrl) }
    var model by remember(config.model) { mutableStateOf(config.model) }
    var apiKeyInput by remember { mutableStateOf("") }
    var modelPickerOpen by remember { mutableStateOf(false) }
    var modelQuery by remember { mutableStateOf("") }
    var campusPref by remember(config.userPrefs.campus) { mutableStateOf(config.userPrefs.campus) }
    var majorPref by remember(config.userPrefs.major) { mutableStateOf(config.userPrefs.major) }
    var gradePref by remember(config.userPrefs.grade) { mutableStateOf(config.userPrefs.grade) }
    var keywordsPref by remember(config.userPrefs.keywords) { mutableStateOf(config.userPrefs.keywords) }

    Column(
        Modifier.fillMaxWidth().padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Service switch & protocol
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(card).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("启用 AI 助手", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = ink)
                    Text("关闭后不发起任何模型请求，不影响校园功能", fontSize = 12.sp, color = muted)
                }
                Switch(checked = enabled, onCheckedChange = {
                    enabled = it
                    scope.launch { configRepo.setEnabled(it) }
                })
            }
            Text("当前协议：${config.protocol.label}（预留其他协议扩展）", fontSize = 12.sp, color = muted)
            Text("安全说明：API Key 仅使用 Android Keystore 加密保存在本机，不会上传至 Campora 服务端。", fontSize = 12.sp, lineHeight = 18.sp, color = muted)
        }

        // Endpoint & API key
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(card).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("接口配置（BYOK）", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = ink)
            // One-tap provider presets
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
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
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = preset.label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (selected) onAccent else ink
                        )
                    }
                }
            }
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                label = { Text("API Base URL（仅 HTTPS）") },
                placeholder = { Text("https://api.openai.com/v1") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("模型名称") },
                    placeholder = { Text("gpt-4o-mini / deepseek-chat") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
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
            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = { apiKeyInput = it },
                label = { Text(if (hasKey) "更新 API Key（当前：$keyPreview）" else "API Key") },
                placeholder = { Text("sk-...") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth()
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(50)).background(accent)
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
                    Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(50))
                        .border(0.8.dp, CampusPalette.divider(dark), RoundedCornerShape(50))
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
                        .clip(RoundedCornerShape(14.dp))
                        .background(CampusPalette.control(dark))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (diag.ok) "✓ ${diag.summary}" else "✗ ${diag.summary}",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (diag.ok) CampusPalette.success(dark) else ink
                    )
                    if (diag.endpoint.isNotBlank()) {
                        Text(
                            text = "请求地址：${diag.endpoint}",
                            fontSize = 11.5.sp,
                            color = muted
                        )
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
                Text(testStatus!!, fontSize = 12.sp, color = muted)
            }
            if (hasKey) {
                Text(
                    text = "删除已保存的 API Key",
                    fontSize = 13.sp,
                    color = muted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .campusClickable {
                            scope.launch {
                                configRepo.clearApiKey()
                                toast?.show("已删除 API Key")
                            }
                        }
                        .padding(vertical = 4.dp)
                )
            }
        }

        // Authorization scopes
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(card).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("校园上下文授权", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = ink)
            Text("通用对话默认不附带校园数据；仅在你主动使用校园快捷功能且开启对应授权时才会发送脱敏摘要。", fontSize = 12.sp, lineHeight = 18.sp, color = muted)
            AiContextScope.entries.forEach { ctxScope ->
                val checked = ctxScope in config.authorizedScopes
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(ctxScope.label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = ink)
                        Text(ctxScope.description, fontSize = 12.sp, color = muted)
                    }
                    Switch(checked = checked, onCheckedChange = {
                        scope.launch { configRepo.setScopeAuthorized(ctxScope, it) }
                    })
                }
            }
        }

        // Optional study preferences
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(card).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("学业偏好（可选）", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = ink)
            OutlinedTextField(value = campusPref, onValueChange = { campusPref = it }, label = { Text("校区") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = majorPref, onValueChange = { majorPref = it }, label = { Text("专业") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = gradePref, onValueChange = { gradePref = it }, label = { Text("年级") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = keywordsPref, onValueChange = { keywordsPref = it }, label = { Text("关注关键词（如：竞赛、转专业）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }

        // Cleanup actions
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(card).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("本地数据清理", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = ink)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(50))
                        .background(CampusPalette.control(dark))
                        .campusClickable {
                            assistant.clearAllHistory()
                            toast?.show("已清除所有 AI 对话历史")
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("清空对话历史", fontSize = 13.sp, color = ink)
                }
                Box(
                    Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(50))
                        .background(CampusPalette.control(dark))
                        .campusClickable {
                            scope.launch {
                                newsRepo.clearSummaryCache()
                                toast?.show("已清除资讯摘要缓存")
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("清空摘要缓存", fontSize = 13.sp, color = ink)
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
                    OutlinedTextField(
                        value = modelQuery,
                        onValueChange = { modelQuery = it },
                        label = { Text("搜索模型") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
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
            confirmButton = {
                TextButton(onClick = { modelPickerOpen = false }) { Text("关闭") }
            }
        )
    }
}
