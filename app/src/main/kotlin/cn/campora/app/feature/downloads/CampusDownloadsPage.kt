package cn.campora.app.feature.downloads

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.campora.app.data.CampusDownloadItem
import cn.campora.app.data.CampusDownloadRules
import cn.campora.app.data.CampusDownloadsRepository
import cn.campora.app.data.DownloadStatus
import cn.campora.app.design.*
import cn.campora.app.school.SchoolConfirmationCard

/** Full-screen in-app downloads manager aligned with Settings / Scanner blur header & 27dp grouped capsules. */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun CampusDownloadsPage(
    repo: CampusDownloadsRepository,
    active: Boolean,
    showHeaderButtons: Boolean = true,
    onRequestClearAll: (() -> Unit)? = null,
    onBack: () -> Unit
) {
    val items by repo.items.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val dark = LocalCampusDark.current
    val bg = CampusPalette.background(dark)
    val ink = CampusPalette.ink(dark)
    val muted = CampusPalette.muted(dark)
    val danger = CampusPalette.danger(dark)
    val headerMenu = remember { MutableTransitionState(false) }
    var confirmClearAll by remember { mutableStateOf(false) }

    val headerHeight = 78.dp
    val safeTop = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
    val safeBottom = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()
    val topSpace = maxOf(safeTop + headerHeight, MainChromeMetrics.topBlurDp.dp)

    BackHandler(enabled = active) { onBack() }

    Box(Modifier.fillMaxSize().background(bg)) {
        Box(Modifier.fillMaxSize().blockChromeTouches())
        Box(
            Modifier.fillMaxSize()
                .spatialBlur(1f, top = true, bottomEnabled = false, topHeight = topSpace)
                .background(bg)
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = CampusSpacing.pageHorizontal,
                    end = CampusSpacing.pageHorizontal,
                    top = topSpace + 8.dp,
                    bottom = safeBottom + 28.dp
                ),
                verticalArrangement = Arrangement.Top
            ) {
                if (items.isEmpty()) {
                    item(key = "downloads-empty") {
                        CampusEmptyState(
                            title = "暂无下载内容",
                            subtitle = "在教学云、校园通知或作业中点击附件即可直接下载",
                            icon = SettingsGlyphs.download,
                            modifier = Modifier.padding(top = 64.dp)
                        )
                    }
                } else {
                    itemsIndexed(items, key = { _, item -> "download-${item.id}" }) { idx, item ->
                        val first = idx == 0
                        val last = idx == items.lastIndex
                        val radius = CampusShapes.settingsGroupRadius
                        val top = if (first) radius else 0.dp
                        val bottom = if (last) radius else 0.dp
                        val stroke = CampusPalette.cardBorder(dark)
                        Column(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(top, top, bottom, bottom))
                                .background(CampusPalette.card(dark))
                                .drawWithContent {
                                    drawContent()
                                    if (stroke.alpha > 0f) {
                                        // Extend internal corners beyond each row to avoid seams.
                                        val line = CampusSpacing.dividerThickness.toPx()
                                        val r = radius.toPx()
                                        val y = if (first) 0f else -r
                                        val end = size.height + if (last) 0f else r
                                        clipRect {
                                            drawRoundRect(stroke, Offset(line / 2, y + line / 2),
                                                Size(size.width - line, end - y - line),
                                                CornerRadius(r - line / 2), style = Stroke(line))
                                        }
                                    }
                                }
                        ) {
                            if (idx > 0) CampusDivider(startIndent = CampusSpacing.listTextStart)
                            DownloadItemRow(
                                item = item,
                                onOpen = { repo.openItem(context, item) },
                                onShare = { repo.shareItem(context, item) },
                                onCancel = { repo.cancel(item.id) },
                                onRetry = { repo.retry(item.id) },
                                onDelete = { repo.delete(item.id) }
                            )
                        }
                    }
                    item(key = "downloads-hint") {
                        Spacer(Modifier.height(CampusSpacing.cardGap))
                        CampusHintNote(
                            text = "文件保存在系统「下载 / Campora」目录，退出登录不会自动删除。",
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        CampusPageHeaderBackdrop(headerHeight) {
            Box(Modifier.fillMaxWidth().height(CampusHeaderButtonSize)) {
                Text(
                    text = "下载内容",
                    style = CampusTypography.topBarTitle,
                    color = ink,
                    maxLines = 1,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }

        if (showHeaderButtons) {
            // Pinned top-left 48dp back disc + optional top-right overflow button
            Row(
                Modifier.fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                    .height(68.dp)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(Modifier.size(CampusHeaderButtonSize))
                if (items.isNotEmpty()) {
                    Box {
                        val discFill = CampusPalette.card(dark)
                        val discBorder = CampusPalette.cardBorder(dark)
                        Box(
                            Modifier.size(CampusHeaderButtonSize)
                                .then(if (!dark) Modifier.campusShadow(CampusElevation.Content, CampusHeaderButtonSize, strength = 0.85f) else Modifier)
                                .clip(CircleShape)
                                .background(discFill)
                                .then(if (discBorder.alpha > 0f) Modifier.border(CampusSpacing.dividerThickness, discBorder, CircleShape) else Modifier)
                                .campusClickable(role = Role.Button) { headerMenu.targetState = !headerMenu.targetState }
                                .semantics { contentDescription = "下载菜单" },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = null, tint = ink, modifier = Modifier.size(22.dp))
                        }
                        CampusOverflowMenu(
                            state = headerMenu,
                            belowTrigger = true,
                            menuWidth = campusOverflowWidth(listOf("清空记录"))
                        ) {
                            FloatingMenuRow("清空记录", Icons.Default.Delete, danger, first = true, last = true) {
                                headerMenu.targetState = false
                                onRequestClearAll?.invoke() ?: run { confirmClearAll = true }
                            }
                        }
                    }
                }
            }
            CampusHeaderBackDisc(dark = dark, ink = ink, onClick = onBack)
        }
    }

    if (confirmClearAll) {
        SchoolConfirmationCard(
            title = "清空全部下载记录？",
            message = "将同时移除列表记录与「下载 / Campora」中的对应文件，此操作无法撤销。",
            confirmLabel = "确认清空",
            panel = CampusPalette.panel(dark),
            ink = ink,
            muted = muted,
            confirmInk = danger,
            onDismiss = { confirmClearAll = false },
            onConfirm = {
                confirmClearAll = false
                repo.clearAll()
            }
        )
    }
}

@Composable private fun DownloadItemRow(
    item: CampusDownloadItem,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDelete: () -> Unit
) {
    val dark = LocalCampusDark.current
    val ink = CampusPalette.ink(dark)
    val muted = CampusPalette.muted(dark)
    val danger = CampusPalette.danger(dark)
    val success = CampusPalette.success(dark)
    val control = CampusPalette.control(dark)
    val menuState = remember { MutableTransitionState(false) }

    val rowClickable = item.status == DownloadStatus.COMPLETED
    val subtitle = when (item.status) {
        DownloadStatus.DOWNLOADING -> {
            val progressText = if (item.totalBytes > 0L) {
                "${CampusDownloadRules.formatBytes(item.bytesRead)} / ${CampusDownloadRules.formatBytes(item.totalBytes)}"
            } else {
                CampusDownloadRules.formatBytes(item.bytesRead)
            }
            "${item.sourceLabel} · $progressText"
        }
        DownloadStatus.COMPLETED -> "${item.sourceLabel} · ${CampusDownloadRules.formatBytes(item.totalBytes.takeIf { it > 0L } ?: item.bytesRead)} · ${CampusDownloadRules.formatTimestamp(item.createdAtMs)}"
        DownloadStatus.FAILED -> if (item.url.isBlank()) "下载已中断，请从原页面重新下载" else item.error.ifBlank { "下载失败" }
        DownloadStatus.CANCELLED -> if (item.url.isBlank()) "已取消，请从原页面重新下载" else "${item.sourceLabel} · 已取消"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = CampusSpacing.doubleRowMinHeight)
            .then(if (rowClickable) Modifier.campusClickable(role = Role.Button, onClick = onOpen) else Modifier)
            .padding(horizontal = CampusSpacing.rowHorizontal, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(36.dp)
                .clip(CircleShape)
                .background(control),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = SettingsGlyphs.download,
                contentDescription = null,
                tint = when (item.status) {
                    DownloadStatus.FAILED -> danger
                    DownloadStatus.COMPLETED -> success
                    else -> ink
                },
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = item.fileName,
                style = CampusTypography.listTitleMedium,
                color = ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = CampusTypography.caption,
                color = if (item.status == DownloadStatus.FAILED) danger else muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (item.status == DownloadStatus.DOWNLOADING) {
                val fraction = if (item.totalBytes > 0L) {
                    (item.bytesRead.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
                } else 0.15f
                Box(
                    Modifier.fillMaxWidth()
                        .padding(top = 2.dp)
                        .height(3.dp)
                        .clip(CampusShapes.pill)
                        .background(control)
                ) {
                    Box(
                        Modifier.fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .clip(CampusShapes.pill)
                            .background(CampusPalette.link(dark))
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        when (item.status) {
            DownloadStatus.DOWNLOADING -> {
                Box(
                    Modifier.size(36.dp)
                        .clip(CircleShape)
                        .campusClickable(role = Role.Button, onClick = onCancel)
                        .semantics { contentDescription = "取消下载" },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Close, contentDescription = null, tint = muted, modifier = Modifier.size(18.dp))
                }
            }
            DownloadStatus.FAILED, DownloadStatus.CANCELLED -> {
                Box(
                    Modifier.size(36.dp)
                        .clip(CircleShape)
                        .campusClickable(role = Role.Button, onClick = if (item.url.isBlank()) onDelete else onRetry)
                        .semantics { contentDescription = if (item.url.isBlank()) "删除记录" else "重新下载" },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(if (item.url.isBlank()) Icons.Default.Delete else Icons.Default.Refresh, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
                }
            }
            DownloadStatus.COMPLETED -> {
                Box {
                    Box(
                        Modifier.size(36.dp)
                            .clip(CircleShape)
                            .campusClickable(role = Role.Button) { menuState.targetState = !menuState.targetState }
                            .semantics { contentDescription = "文件操作" },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.MoreVert, contentDescription = null, tint = muted, modifier = Modifier.size(18.dp))
                    }
                    CampusOverflowMenu(
                        state = menuState,
                        belowTrigger = true,
                        menuWidth = campusOverflowWidth(listOf("重新下载", "分享", "打开", "删除"))
                    ) {
                        FloatingMenuRow("打开", SettingsGlyphs.download, ink, first = true) {
                            menuState.targetState = false
                            onOpen()
                        }
                        FloatingMenuRow("分享", Icons.Default.Share, ink) {
                            menuState.targetState = false
                            onShare()
                        }
                        if (item.url.isNotBlank()) FloatingMenuRow("重新下载", Icons.Default.Refresh, ink) {
                            menuState.targetState = false
                            onRetry()
                        }
                        FloatingMenuRow("删除", Icons.Default.Delete, danger, last = true) {
                            menuState.targetState = false
                            onDelete()
                        }
                    }
                }
            }
        }
    }
}
