package cn.campora.app.feature.ai

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.campora.app.design.*
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** First-class 50% -> 80% draggable drawer AI Assistant screen.
 *  Editorial document-flow replies inspired by modern AI apps, unified with Campora styling. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CampusAiPage(
    assistant: AiAssistantController,
    configRepo: AiConfigRepository,
    academicData: JSONObject?,
    onOpenSettings: () -> Unit,
    onOpenNews: () -> Unit,
    onCloseDrawer: () -> Unit,
    onHeaderDragDelta: (Float) -> Unit = {},
    onHeaderDragEnd: (Float) -> Unit = {},
    isExpanded: Boolean = false,
    modifier: Modifier = Modifier
) {
    val dark = LocalCampusDark.current
    val bg = CampusPalette.background(dark)
    val card = CampusPalette.card(dark)
    val ink = CampusPalette.ink(dark)
    val muted = CampusPalette.muted(dark)
    val accent = CampusPalette.accent(dark)
    val onAccent = CampusPalette.onAccent(dark)
    val divider = CampusPalette.divider(dark)
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val toast = LocalCampusToast.current

    val conversation by assistant.conversation.collectAsStateWithLifecycle()
    val history by assistant.history.collectAsStateWithLifecycle()
    val generating by assistant.generating.collectAsStateWithLifecycle()
    val config by configRepo.config.collectAsStateWithLifecycle()
    val hasKey by configRepo.hasApiKey.collectAsStateWithLifecycle()
    val pendingAuth by assistant.pendingAuthAction.collectAsStateWithLifecycle()
    val availableModels by assistant.availableModels.collectAsStateWithLifecycle()
    val ready = config.isReady(hasKey)

    var historyOpen by remember { mutableStateOf(false) }
    var titleMenuOpen by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<AiConversationSummary?>(null) }
    var renameText by remember { mutableStateOf("") }

    val safeBottom = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()
    val headerHeight = 66.dp
    val bottomComposerReserve = safeBottom + 88.dp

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
            .border(
                width = 0.75.dp,
                color = if (dark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.05f),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            )
    ) {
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
                        .padding(top = headerHeight, bottom = bottomComposerReserve, start = 18.dp, end = 18.dp),
                    contentAlignment = if (isExpanded) Alignment.Center else Alignment.TopCenter
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(if (isExpanded) 16.dp else 12.dp),
                        modifier = Modifier
                            .widthIn(max = 420.dp)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(top = if (isExpanded) 0.dp else 10.dp, bottom = 12.dp)
                    ) {
                        val badgeBorderBrush = CampusPalette.cardBorderBrush(dark)
                        val badgeShape = CircleShape
                        Box(
                            Modifier
                                .size(if (isExpanded) 56.dp else 48.dp)
                                .clip(badgeShape)
                                .background(card)
                                .then(
                                    if (badgeBorderBrush != null) Modifier.border(0.75.dp, badgeBorderBrush, badgeShape)
                                    else Modifier.border(0.6.dp, CampusPalette.cardBorder(dark), badgeShape)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            AiSparkleIcon(color = ink, modifier = Modifier.size(if (isExpanded) 28.dp else 25.dp), gazeEnabled = true)
                        }
                        Text(
                            text = if (ready) "今天需要什么帮助？" else "先配置 AI 服务",
                            fontSize = if (isExpanded) 22.sp else 19.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ink,
                            textAlign = TextAlign.Center
                        )
                        if (!ready) {
                            Text(
                                text = "使用你自己的 OpenAI 兼容 API（BYOK），密钥仅加密保存在本机。",
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = muted,
                                textAlign = TextAlign.Center
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box(
                                    Modifier.height(40.dp).clip(RoundedCornerShape(50)).background(accent)
                                        .campusClickable(onClick = onOpenSettings)
                                        .padding(horizontal = 20.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("配置 AI 服务", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = onAccent)
                                }
                                Box(
                                    Modifier.height(40.dp).clip(RoundedCornerShape(50)).background(CampusPalette.control(dark))
                                        .campusClickable(onClick = onOpenNews)
                                        .padding(horizontal = 18.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("浏览资讯", fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = ink)
                                }
                            }
                        } else {
                            // Compact 2x2 campus quick action cards that fit cleanly in 50% detent.
                            val actions = AiQuickActionKind.entries
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                actions.chunked(2).forEach { row ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        row.forEach { action ->
                                            val tileShape = RoundedCornerShape(18.dp)
                                            val tileBorderBrush = CampusPalette.cardBorderBrush(dark)
                                            Column(
                                                Modifier
                                                    .weight(1f)
                                                    .clip(tileShape)
                                                    .background(card)
                                                    .then(
                                                        if (tileBorderBrush != null) Modifier.border(0.75.dp, tileBorderBrush, tileShape)
                                                        else Modifier.border(0.6.dp, CampusPalette.cardBorder(dark), tileShape)
                                                    )
                                                    .campusClickable { assistant.triggerQuickAction(action, academicData) }
                                                    .padding(horizontal = 14.dp, vertical = if (isExpanded) 14.dp else 11.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Text(action.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1)
                                                Text(action.subtitle, fontSize = 11.5.sp, lineHeight = 15.sp, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }
                            }
                            Text(
                                text = "直接提问默认不附带个人校园数据",
                                fontSize = 11.5.sp,
                                color = muted.copy(alpha = 0.85f),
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
                        top = headerHeight + 8.dp,
                        bottom = bottomComposerReserve + 28.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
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
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(end = 4.dp)
                                    )
                                }
                                Box(
                                    Modifier
                                        .widthIn(max = 300.dp)
                                        .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp))
                                        .background(if (dark) Color(0xFF222228) else Color(0xFFECECF1))
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Text(msg.content, fontSize = 15.sp, lineHeight = 22.sp, color = ink)
                                }
                            }
                        } else {
                            // Borderless ChatGPT / Claude editorial document-flow reply.
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 2.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    AiSparkleIcon(
                                        color = if (msg.isStreaming) accent else muted,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (msg.isStreaming && msg.content.isBlank()) "正在思考…" else config.model.ifBlank { "Campora AI" },
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (msg.reasoning.isNotBlank()) {
                                    var expanded by remember(msg.id) { mutableStateOf(msg.isStreaming && msg.content.isBlank()) }
                                    val chevronRotation by animateFloatAsState(
                                        targetValue = if (expanded) 180f else 0f,
                                        animationSpec = tween(durationMillis = 180),
                                        label = "reasoningChevron"
                                    )
                                    val reasoningShape = RoundedCornerShape(14.dp)
                                    val reasoningBorder = CampusPalette.cardBorderBrush(dark)
                                    Column(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(reasoningShape)
                                            .background(CampusPalette.control(dark).copy(alpha = if (dark) 0.52f else 0.72f))
                                            .then(
                                                if (reasoningBorder != null) Modifier.border(0.6.dp, reasoningBorder, reasoningShape)
                                                else Modifier
                                            )
                                            .campusClickable { expanded = !expanded }
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = if (msg.isStreaming && msg.content.isBlank()) "正在思考…" else "已深度思考",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = muted,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Icon(
                                                Icons.Default.KeyboardArrowDown,
                                                contentDescription = if (expanded) "收起" else "展开",
                                                tint = muted,
                                                modifier = Modifier.size(16.dp).rotate(chevronRotation)
                                            )
                                        }
                                        AnimatedVisibility(visible = expanded) {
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
                                msg.error?.let { err ->
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(CampusPalette.control(dark).copy(alpha = 0.8f))
                                            .padding(horizontal = 12.dp, vertical = 9.dp)
                                    ) {
                                        Text(err, fontSize = 13.sp, lineHeight = 19.sp, color = muted)
                                    }
                                }
                                if (!msg.isStreaming) {
                                    var copied by remember(msg.id) { mutableStateOf(false) }
                                    LaunchedEffect(copied) {
                                        if (copied) {
                                            delay(1500L)
                                            copied = false
                                        }
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (msg.content.isNotBlank()) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .campusClickable {
                                                        clipboard.setText(AnnotatedString(msg.content))
                                                        copied = true
                                                        toast?.show("已复制回答")
                                                    }
                                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                                            ) {
                                                if (copied) {
                                                    Icon(Icons.Default.Check, contentDescription = null, tint = muted, modifier = Modifier.size(13.dp))
                                                }
                                                Text(if (copied) "已复制" else "复制", fontSize = 12.sp, color = muted)
                                            }
                                        }
                                        if (idx == conversation.messages.lastIndex && !generating) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .campusClickable { assistant.regenerateLast() }
                                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                                            ) {
                                                Icon(Icons.Default.Refresh, contentDescription = "重新生成", tint = muted, modifier = Modifier.size(13.dp))
                                                Text("重新生成", fontSize = 12.sp, color = muted)
                                            }
                                        }
                                        Spacer(Modifier.weight(1f))
                                        Text(
                                            text = remember(msg.createdAt) { formatMessageTime(msg.createdAt) },
                                            fontSize = 11.sp,
                                            color = muted.copy(alpha = 0.65f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Soft bottom fade so messages dissolve cleanly behind the floating composer bar.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(bottomComposerReserve + 18.dp)
                .background(
                    Brush.verticalGradient(
                        0f to bg.copy(alpha = 0f),
                        0.45f to bg.copy(alpha = 0.72f),
                        1f to bg
                    )
                )
        )

        // Top drawer header: drag handle + history (left) + clickable title/model pill (center) + new chat (right)
        Column(
            Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to bg,
                        0.72f to bg.copy(alpha = 0.94f),
                        1f to bg.copy(alpha = 0f)
                    )
                )
                .padding(bottom = 14.dp)
                .pointerInput(Unit) {
                    val velocityTracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                    detectVerticalDragGestures(
                        onDragStart = { velocityTracker.resetTracking() },
                        onDragEnd = { onHeaderDragEnd(velocityTracker.calculateVelocity().y) },
                        onDragCancel = { onHeaderDragEnd(0f) },
                        onVerticalDrag = { change, delta ->
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            onHeaderDragDelta(delta)
                            change.consume()
                        }
                    )
                }
        ) {
            Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(muted.copy(alpha = 0.35f))
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(CampusPalette.control(dark).copy(alpha = 0.65f))
                        .campusClickable(role = Role.Button, onClick = {
                            titleMenuOpen = false
                            historyOpen = true
                        })
                        .semantics { contentDescription = "历史对话" },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(SettingsGlyphs.clock, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
                }

                // Center clickable title / model switcher pill
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .campusClickable(role = Role.Button, onClick = {
                                historyOpen = false
                                titleMenuOpen = true
                            })
                            .padding(horizontal = 12.dp, vertical = 3.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = if (conversation.messages.isEmpty()) "AI 助手" else conversation.title,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 190.dp)
                            )
                            Icon(
                                Icons.Default.KeyboardArrowDown,
                                contentDescription = "会话与模型",
                                tint = muted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        if (config.model.isNotBlank()) {
                            Text(
                                text = config.model,
                                fontSize = 10.5.sp,
                                color = muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 190.dp)
                            )
                        }
                    }
                }

                val canStartNew = conversation.messages.isNotEmpty()
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(CampusPalette.control(dark).copy(alpha = if (canStartNew) 0.65f else 0.35f))
                        .campusClickable(enabled = canStartNew, role = Role.Button, onClick = { assistant.startNewConversation() })
                        .semantics { contentDescription = "新建对话" },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = null,
                        tint = if (canStartNew) ink else muted.copy(alpha = 0.45f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // In-drawer overlay panel: Session & model switcher (replaces centered AlertDialog)
        val panelVisible = titleMenuOpen || historyOpen
        AnimatedVisibility(
            visible = panelVisible,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(140)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = if (dark) 0.48f else 0.24f))
                    .pointerInput(Unit) {
                        detectTapGestures {
                            titleMenuOpen = false
                            historyOpen = false
                        }
                    }
            )
        }

        AnimatedVisibility(
            visible = titleMenuOpen,
            enter = fadeIn(tween(160)) + slideInVertically(tween(220)) { it / 5 },
            exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { it / 5 },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            val panelShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
            val panelBorder = CampusPalette.cardBorderBrush(dark)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(panelShape)
                    .background(card)
                    .then(if (panelBorder != null) Modifier.border(0.75.dp, panelBorder, panelShape) else Modifier)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = safeBottom + 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("当前会话", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ink, modifier = Modifier.weight(1f))
                    Box(
                        Modifier.size(32.dp).clip(CircleShape).background(CampusPalette.control(dark))
                            .campusClickable(role = Role.Button) { titleMenuOpen = false },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "关闭", tint = muted, modifier = Modifier.size(16.dp))
                    }
                }
                if (conversation.messages.isNotEmpty()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(CampusPalette.control(dark))
                            .campusClickable {
                                renameTarget = AiConversationSummary(
                                    id = conversation.id,
                                    title = conversation.title,
                                    updatedAt = conversation.updatedAt,
                                    messageCount = conversation.messages.size
                                )
                                renameText = conversation.title
                                titleMenuOpen = false
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, tint = ink, modifier = Modifier.size(17.dp))
                        Text("重命名当前对话", fontSize = 14.5.sp, color = ink)
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(CampusPalette.control(dark))
                        .campusClickable {
                            titleMenuOpen = false
                            onOpenSettings()
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Outlined.Settings, contentDescription = null, tint = ink, modifier = Modifier.size(17.dp))
                    Text("AI 服务设置", fontSize = 14.5.sp, color = ink)
                }
                if (availableModels.isNotEmpty()) {
                    Text("快速切换模型", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = muted)
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(availableModels) { _, modelId ->
                            val selected = modelId == config.model
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) accent.copy(alpha = 0.14f) else CampusPalette.control(dark))
                                    .campusClickable {
                                        assistant.selectModel(modelId)
                                        toast?.show("已切换模型：$modelId")
                                        titleMenuOpen = false
                                    }
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    modelId,
                                    fontSize = 13.5.sp,
                                    color = ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (selected) {
                                    Icon(Icons.Default.Check, contentDescription = "当前", tint = accent, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // In-drawer overlay panel: Grouped history conversations ("今天" / "更早")
        AnimatedVisibility(
            visible = historyOpen,
            enter = fadeIn(tween(160)) + slideInVertically(tween(220)) { it / 5 },
            exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { it / 5 },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            val startOfToday = remember {
                Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
            }
            val todayItems = remember(history, startOfToday) { history.filter { it.updatedAt >= startOfToday } }
            val earlierItems = remember(history, startOfToday) { history.filter { it.updatedAt < startOfToday } }
            val panelShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
            val panelBorder = CampusPalette.cardBorderBrush(dark)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(panelShape)
                    .background(card)
                    .then(if (panelBorder != null) Modifier.border(0.75.dp, panelBorder, panelShape) else Modifier)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = safeBottom + 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("历史对话", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ink, modifier = Modifier.weight(1f))
                    Box(
                        Modifier.size(32.dp).clip(CircleShape).background(CampusPalette.control(dark))
                            .campusClickable(role = Role.Button) { historyOpen = false },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "关闭", tint = muted, modifier = Modifier.size(16.dp))
                    }
                }
                if (history.isEmpty()) {
                    Text("暂无历史对话记录", fontSize = 13.5.sp, color = muted, modifier = Modifier.padding(vertical = 18.dp))
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (todayItems.isNotEmpty()) {
                            item { Text("今天", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = muted) }
                            itemsIndexed(todayItems, key = { _, it -> "t_${it.id}" }) { _, item ->
                                HistoryConversationRow(
                                    item = item,
                                    active = item.id == conversation.id,
                                    dark = dark,
                                    ink = ink,
                                    muted = muted,
                                    accent = accent,
                                    onOpen = {
                                        assistant.openConversation(item.id)
                                        historyOpen = false
                                    },
                                    onRename = {
                                        renameTarget = item
                                        renameText = item.title
                                    },
                                    onDelete = { assistant.deleteConversation(item.id) }
                                )
                            }
                        }
                        if (earlierItems.isNotEmpty()) {
                            item { Text("更早", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = muted) }
                            itemsIndexed(earlierItems, key = { _, it -> "e_${it.id}" }) { _, item ->
                                HistoryConversationRow(
                                    item = item,
                                    active = item.id == conversation.id,
                                    dark = dark,
                                    ink = ink,
                                    muted = muted,
                                    accent = accent,
                                    onOpen = {
                                        assistant.openConversation(item.id)
                                        historyOpen = false
                                    },
                                    onRename = {
                                        renameTarget = item
                                        renameText = item.title
                                    },
                                    onDelete = { assistant.deleteConversation(item.id) }
                                )
                            }
                        }
                    }
                }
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

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = card,
            title = { Text("重命名对话", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ink) },
            text = {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(CampusPalette.control(dark))
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    BasicTextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 15.sp, color = ink),
                        cursorBrush = SolidColor(accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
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

@Composable
private fun HistoryConversationRow(
    item: AiConversationSummary,
    active: Boolean,
    dark: Boolean,
    ink: Color,
    muted: Color,
    accent: Color,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) accent.copy(alpha = 0.14f) else CampusPalette.control(dark))
            .campusClickable(onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                item.title,
                fontSize = 14.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "${item.messageCount} 条消息",
                fontSize = 11.sp,
                color = muted
            )
        }
        Icon(
            Icons.Default.Edit,
            contentDescription = "重命名",
            tint = muted,
            modifier = Modifier.size(17.dp).campusClickable(onClick = onRename)
        )
        Icon(
            Icons.Default.Delete,
            contentDescription = "删除",
            tint = muted,
            modifier = Modifier.size(17.dp).campusClickable(onClick = onDelete)
        )
    }
}

private fun formatMessageTime(epochMs: Long): String {
    if (epochMs <= 0L) return ""
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMs))
}
