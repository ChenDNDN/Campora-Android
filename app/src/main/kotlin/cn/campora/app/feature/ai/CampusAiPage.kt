package cn.campora.app.feature.ai

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.campora.app.design.*
import org.json.JSONObject

/** First-class drawer AI Assistant home screen.
 *  The bottom composer capsule is hosted by the shared bottom chrome slot so it morphs
 *  seamlessly from the bottom navigation bar. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CampusAiPage(
    assistant: AiAssistantController,
    configRepo: AiConfigRepository,
    academicData: JSONObject?,
    onOpenSettings: () -> Unit,
    onOpenNews: () -> Unit,
    onCloseDrawer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dark = LocalCampusDark.current
    val bg = CampusPalette.background(dark)
    val card = CampusPalette.card(dark)
    val ink = CampusPalette.ink(dark)
    val muted = CampusPalette.muted(dark)
    val accent = CampusPalette.accent(dark)
    val onAccent = CampusPalette.onAccent(dark)
    val clipboard = LocalClipboardManager.current
    val toast = LocalCampusToast.current

    val conversation by assistant.conversation.collectAsStateWithLifecycle()
    val history by assistant.history.collectAsStateWithLifecycle()
    val generating by assistant.generating.collectAsStateWithLifecycle()
    val config by configRepo.config.collectAsStateWithLifecycle()
    val hasKey by configRepo.hasApiKey.collectAsStateWithLifecycle()
    val pendingAuth by assistant.pendingAuthAction.collectAsStateWithLifecycle()
    val ready = config.isReady(hasKey)

    var historyOpen by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<AiConversationSummary?>(null) }
    var renameText by remember { mutableStateOf("") }

    val safeTop = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
    val safeBottom = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()
    val topSpace = safeTop + 68.dp
    val bottomComposerReserve = safeBottom + 92.dp

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = assistant.savedScrollIndex,
        initialFirstVisibleItemScrollOffset = assistant.savedScrollOffset
    )
    DisposableEffect(listState) {
        onDispose {
            assistant.savedScrollIndex = listState.firstVisibleItemIndex
            assistant.savedScrollOffset = listState.firstVisibleItemScrollOffset
        }
    }
    LaunchedEffect(conversation.messages.size, conversation.messages.lastOrNull()?.content?.length) {
        if (conversation.messages.isEmpty()) return@LaunchedEffect
        val total = listState.layoutInfo.totalItemsCount
        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        if (generating && lastVisible >= total - 2) {
            listState.scrollToItem((total - 1).coerceAtLeast(0))
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .background(bg)
    ) {
        // Content area
        AnimatedContent(
            targetState = conversation.messages.isEmpty(),
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "aiHomeState",
            modifier = Modifier.fillMaxSize()
        ) { isInitial ->
            if (isInitial) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(top = topSpace, bottom = bottomComposerReserve, start = 20.dp, end = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth()
                    ) {
                        Box(
                            Modifier.size(56.dp).clip(CircleShape).background(card),
                            contentAlignment = Alignment.Center
                        ) {
                            AiSparkleIcon(color = ink, modifier = Modifier.size(26.dp))
                        }
                        Text(
                            text = if (ready) "今天需要什么帮助？" else "先配置 AI 服务",
                            style = CampusTypography.pageTitle,
                            color = ink,
                            textAlign = TextAlign.Center
                        )
                        if (ready && config.model.isNotBlank()) {
                            Text(
                                text = config.model,
                                fontSize = 11.5.sp,
                                color = muted,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(CampusPalette.control(dark))
                                    .padding(horizontal = 10.dp, vertical = 3.dp)
                            )
                        }
                        if (!ready) {
                            Text(
                                text = "使用你自己的 OpenAI 兼容 API（BYOK），密钥仅加密保存在本机。",
                                style = CampusTypography.secondaryBody,
                                color = muted,
                                textAlign = TextAlign.Center
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box(
                                    Modifier.height(42.dp).clip(RoundedCornerShape(50)).background(accent)
                                        .campusClickable(onClick = onOpenSettings)
                                        .padding(horizontal = 20.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("配置 AI 服务", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = onAccent)
                                }
                                Box(
                                    Modifier.height(42.dp).clip(RoundedCornerShape(50)).background(CampusPalette.control(dark))
                                        .campusClickable(onClick = onOpenNews)
                                        .padding(horizontal = 18.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("浏览资讯", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = ink)
                                }
                            }
                        } else {
                            // 4 campus-specific quick actions
                            val actions = AiQuickActionKind.entries
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                actions.chunked(2).forEach { row ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        row.forEach { action ->
                                            Column(
                                                Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(18.dp))
                                                    .background(card)
                                                    .border(0.7.dp, CampusPalette.cardBorder(dark), RoundedCornerShape(18.dp))
                                                    .campusClickable { assistant.triggerQuickAction(action, academicData) }
                                                    .padding(14.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Text(action.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = ink)
                                                Text(action.subtitle, fontSize = 12.sp, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }
                            }
                            Text(
                                text = "也可直接输入任何通用问题，默认不附带个人校园数据",
                                fontSize = 12.sp,
                                color = muted,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = topSpace + 8.dp,
                        bottom = bottomComposerReserve + 24.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(conversation.messages, key = { _, m -> m.id }) { idx, msg ->
                        if (msg.role == AiMessageRole.USER) {
                            Column(
                                Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                msg.contextSummary?.let { summary ->
                                    Text(
                                        text = summary,
                                        fontSize = 11.sp,
                                        color = muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Box(
                                    Modifier
                                        .widthIn(max = 300.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(if (dark) CampusPalette.control(true) else accent.copy(alpha = 0.12f))
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Text(msg.content, fontSize = 15.sp, lineHeight = 22.sp, color = ink)
                                }
                            }
                        } else {
                            Column(
                                Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (msg.reasoning.isNotBlank()) {
                                    var expanded by remember(msg.id) { mutableStateOf(false) }
                                    Column(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(CampusPalette.control(dark).copy(alpha = 0.7f))
                                            .campusClickable { expanded = !expanded }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = if (expanded) "思考过程（点击收起）" else if (msg.isStreaming && msg.content.isBlank()) "正在思考…（点击展开）" else "查看思考过程",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = muted
                                        )
                                        if (expanded) {
                                            Text(
                                                text = msg.reasoning,
                                                fontSize = 12.5.sp,
                                                lineHeight = 18.sp,
                                                color = muted
                                            )
                                        }
                                    }
                                }
                                if (msg.content.isNotBlank()) {
                                    AiMarkdownText(msg.content)
                                }
                                if (msg.isStreaming && msg.content.isBlank()) {
                                    Text("思考中…", fontSize = 14.sp, color = muted)
                                }
                                msg.error?.let { err ->
                                    Text(err, fontSize = 13.sp, color = muted)
                                }
                                if (!msg.isStreaming) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (msg.content.isNotBlank()) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .campusClickable {
                                                        clipboard.setText(AnnotatedString(msg.content))
                                                        toast?.show("已复制回答")
                                                    }
                                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                                            ) {
                                                Text("复制", fontSize = 12.sp, color = muted)
                                            }
                                        }
                                        if (idx == conversation.messages.lastIndex && !generating) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .campusClickable { assistant.regenerateLast() }
                                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                                            ) {
                                                Icon(Icons.Default.Refresh, contentDescription = "重新生成", tint = muted, modifier = Modifier.size(14.dp))
                                                Text("重新生成", fontSize = 12.sp, color = muted)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Top drawer header with drag-down-to-close handle, new chat & history controls
        Column(
            Modifier
                .fillMaxWidth()
                .background(bg.copy(alpha = 0.94f))
                .pointerInput(Unit) {
                    var dragSum = 0f
                    detectVerticalDragGestures(
                        onDragStart = { dragSum = 0f },
                        onDragEnd = {
                            if (dragSum > 110f) onCloseDrawer()
                            dragSum = 0f
                        },
                        onVerticalDrag = { _, delta -> if (delta > 0) dragSum += delta }
                    )
                }
                .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
        ) {
            Box(Modifier.fillMaxWidth().padding(top = 6.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.width(36.dp).height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(muted.copy(alpha = 0.35f))
                )
            }
            Box(
                Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 64.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (conversation.messages.isEmpty()) "AI 助手" else conversation.title,
                    style = CampusTypography.topBarTitle,
                    color = ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Top-right actions (aligned with CampusFixedHeader left back slot)
        Row(
            Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                .padding(top = 14.dp, end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .campusClickable(role = Role.Button, onClick = { assistant.startNewConversation() })
                    .semantics { contentDescription = "新建对话" },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Add, contentDescription = null, tint = ink, modifier = Modifier.size(21.dp))
            }
            Box(
                Modifier.size(40.dp).clip(CircleShape)
                    .campusClickable(role = Role.Button, onClick = { historyOpen = true })
                    .semantics { contentDescription = "历史对话" },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.DateRange, contentDescription = null, tint = ink, modifier = Modifier.size(19.dp))
            }
        }
    }

    // One-time scope authorization dialog for campus quick actions
    pendingAuth?.let { action ->
        AlertDialog(
            onDismissRequest = { assistant.dismissAuthPrompt() },
            containerColor = card,
            title = { Text("授权使用校园上下文？", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ink) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("「${action.label}」将读取以下脱敏数据（不包含学号、姓名、密码或登录凭证）：", fontSize = 13.sp, color = muted)
                    action.requestedScopes.forEach { s ->
                        Text("• ${s.label}：${s.description}", fontSize = 13.sp, color = ink)
                    }
                    Text("后续可随时在「设置 → AI 服务」中撤回授权。", fontSize = 12.sp, color = muted)
                }
            },
            dismissButton = {
                TextButton(onClick = { assistant.dismissAuthPrompt() }) { Text("暂不授权") }
            },
            confirmButton = {
                TextButton(onClick = { assistant.authorizeAndRunQuickAction(action, academicData) }) {
                    Text("授权并继续")
                }
            }
        )
    }

    // History dialog
    if (historyOpen) {
        AlertDialog(
            onDismissRequest = { historyOpen = false },
            containerColor = card,
            title = { Text("历史对话", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ink) },
            text = {
                if (history.isEmpty()) {
                    Text("暂无历史对话记录", fontSize = 13.sp, color = muted)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        history.take(20).forEach { item ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(CampusPalette.control(dark))
                                    .campusClickable {
                                        assistant.openConversation(item.id)
                                        historyOpen = false
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(item.title, fontSize = 14.sp, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Icon(
                                    Icons.Default.Edit,
                                    contentDescription = "重命名",
                                    tint = muted,
                                    modifier = Modifier.size(18.dp).campusClickable {
                                        renameTarget = item
                                        renameText = item.title
                                    }
                                )
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "删除",
                                    tint = muted,
                                    modifier = Modifier.size(18.dp).campusClickable {
                                        assistant.deleteConversation(item.id)
                                    }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { historyOpen = false }) { Text("关闭") } }
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = card,
            title = { Text("重命名对话", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ink) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("取消") } },
            confirmButton = {
                TextButton(onClick = {
                    assistant.renameConversation(target.id, renameText)
                    renameTarget = null
                }) { Text("确定") }
            }
        )
    }
}
