package cn.campora.app.feature.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.campora.app.design.CampusPalette
import cn.campora.app.design.LocalCampusDark
import cn.campora.app.design.LocalCampusToast
import cn.campora.app.design.campusClickable
import cn.campora.app.news.CampusNewsItem
import cn.campora.app.news.CampusNewsRepository
import cn.campora.app.news.CampusNewsSourceType
import kotlinx.coroutines.launch

/** Standalone Campus News browser & manual/share import screen.
 *  Works completely without AI configured. */
@Composable
internal fun CampusNewsPage(
    schoolId: String,
    newsRepo: CampusNewsRepository,
    assistant: AiAssistantController,
    onOpenExternal: (String) -> Unit,
    pendingImportText: String? = null,
    onConsumePendingImport: () -> Unit = {}
) {
    val dark = LocalCampusDark.current
    val card = CampusPalette.card(dark)
    val ink = CampusPalette.ink(dark)
    val muted = CampusPalette.muted(dark)
    val accent = CampusPalette.accent(dark)
    val onAccent = CampusPalette.onAccent(dark)
    val toast = LocalCampusToast.current
    val scope = rememberCoroutineScope()

    val state by newsRepo.state.collectAsStateWithLifecycle()
    var selectedItem by remember { mutableStateOf<CampusNewsItem?>(null) }
    var importDialogOpen by remember { mutableStateOf(false) }
    var importUrl by remember { mutableStateOf("") }
    var importTitle by remember { mutableStateOf("") }
    var importBody by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf(false) }

    LaunchedEffect(schoolId) {
        newsRepo.loadSchool(schoolId)
    }

    LaunchedEffect(pendingImportText) {
        if (!pendingImportText.isNullOrBlank()) {
            val trimmed = pendingImportText.trim()
            if (trimmed.startsWith("https://")) {
                importUrl = trimmed
                importTitle = ""
                importBody = ""
            } else {
                importUrl = ""
                importTitle = ""
                importBody = trimmed
            }
            importDialogOpen = true
            onConsumePendingImport()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "news-actions") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(50))
                        .background(accent)
                        .campusClickable(enabled = !state.syncing) {
                            scope.launch {
                                val res = newsRepo.sync(schoolId, forceRefresh = true)
                                toast?.show(
                                    if (res.errors.isEmpty()) "同步完成（共 ${res.items.size} 条）"
                                    else "部分源暂不可用（${res.errors.size} 个）"
                                )
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (state.syncing) "同步中…" else "刷新资讯", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = onAccent)
                }
                Box(
                    Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(50))
                        .background(CampusPalette.control(dark))
                        .campusClickable { importDialogOpen = true },
                    contentAlignment = Alignment.Center
                ) {
                    Text("导入文章", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = ink)
                }
            }
        }

        if (state.sources.none { it.type != CampusNewsSourceType.USER_IMPORT }) {
            item(key = "news-no-official") {
                Text(
                    text = "当前学校暂未接入官方自动资讯源，可通过「导入文章」或系统分享粘贴链接与正文阅读。",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = muted,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(card).padding(14.dp)
                )
            }
        }

        if (state.errors.isNotEmpty()) {
            items(state.errors, key = { "err_${it.sourceId}" }) { err ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(card)
                        .border(0.7.dp, CampusPalette.divider(dark), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(err.message, fontSize = 12.sp, color = muted, modifier = Modifier.weight(1f))
                    Text(
                        "重试",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = accent,
                        modifier = Modifier.campusClickable {
                            scope.launch { newsRepo.sync(schoolId, onlySourceId = err.sourceId, forceRefresh = true) }
                        }
                    )
                }
            }
        }

        if (state.items.isEmpty()) {
            item(key = "news-empty") {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(card).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("暂无资讯", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = ink)
                    Text("点击上方「刷新资讯」或手动导入链接/正文", fontSize = 13.sp, color = muted)
                }
            }
        } else {
            items(state.items, key = { it.id }) { item ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(card)
                        .campusClickable { selectedItem = item }
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(item.title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (item.summary.isNotBlank()) {
                        Text(item.summary, fontSize = 13.sp, lineHeight = 19.sp, color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(item.sourceName, fontSize = 12.sp, color = muted)
                        Text(item.publishedAt, fontSize = 12.sp, color = muted)
                    }
                }
            }
        }
    }

    selectedItem?.let { item ->
        AlertDialog(
            onDismissRequest = { selectedItem = null },
            containerColor = card,
            title = { Text(item.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ink) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${item.publisher} · ${item.publishedAt}", fontSize = 12.sp, color = muted)
                    Text(
                        item.body?.ifBlank { item.summary } ?: item.summary.ifBlank { "仅包含标题与原文链接，可点击打开原文。" },
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = ink,
                        maxLines = 14,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            dismissButton = {
                if (item.sourceUrl.isNotBlank()) {
                    TextButton(onClick = { onOpenExternal(item.sourceUrl) }) { Text("查看原文") }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        selectedItem = null
                        assistant.openNewsQuickSheet(item)
                    }) { Text("AI 总结") }
                    TextButton(onClick = { selectedItem = null }) { Text("关闭") }
                }
            }
        )
    }

    if (importDialogOpen) {
        AlertDialog(
            onDismissRequest = { if (!importing) importDialogOpen = false },
            containerColor = card,
            title = { Text("导入资讯 / 公众号文章", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ink) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("仅支持公开 HTTPS 链接抓取，或直接粘贴正文（不会模拟登录或绕过验证）。", fontSize = 12.sp, color = muted)
                    OutlinedTextField(value = importUrl, onValueChange = { importUrl = it }, label = { Text("公开链接（可选）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = importTitle, onValueChange = { importTitle = it }, label = { Text("标题（手动粘贴时建议填写）") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = importBody, onValueChange = { importBody = it }, label = { Text("正文内容（可选）") }, minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth())
                }
            },
            dismissButton = {
                TextButton(enabled = !importing, onClick = { importDialogOpen = false }) { Text("取消") }
            },
            confirmButton = {
                TextButton(
                    enabled = !importing && (importUrl.isNotBlank() || importBody.isNotBlank()),
                    onClick = {
                        importing = true
                        scope.launch {
                            if (importBody.isNotBlank()) {
                                newsRepo.importText(schoolId, importTitle, importBody, sourceUrl = importUrl.trim())
                                toast?.show("已导入正文")
                                importDialogOpen = false
                            } else {
                                val res = newsRepo.importFromUrl(schoolId, importUrl)
                                res.onSuccess {
                                    toast?.show("已导入：${it.title}")
                                    importDialogOpen = false
                                }.onFailure { err ->
                                    toast?.show(err.message ?: "抓取失败，请直接粘贴正文", isError = true)
                                }
                            }
                            importing = false
                        }
                    }
                ) { Text(if (importing) "导入中…" else "导入") }
            }
        )
    }
}
