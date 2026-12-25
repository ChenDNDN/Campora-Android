package cn.campora.app.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import org.json.JSONObject
import cn.campora.app.data.objects
import cn.campora.app.data.text
import cn.campora.app.design.*
import cn.campora.app.navigation.BusinessGroup
import cn.campora.app.navigation.BusinessNavigation

@Composable internal fun destinationGlyph(route: String): ImageVector = when (route) {
    "schedule" -> SettingsGlyphs.clock
    "grades" -> SettingsGlyphs.identity
    "exams" -> SettingsGlyphs.academic
    "assignments" -> SettingsGlyphs.homework
    "rooms" -> SettingsGlyphs.classroom
    "official_academic" -> SettingsGlyphs.academic
    "official_cloud" -> SettingsGlyphs.database
    "map" -> SettingsGlyphs.map
    "bus" -> SettingsGlyphs.bus
    "library" -> SettingsGlyphs.terms
    "dining" -> SettingsGlyphs.location
    "notices" -> SettingsGlyphs.info
    else -> SettingsGlyphs.info
}

/** Top-level Functions tab (功能): holds the Campus Services entry card now, leaving room for future features. */
@Composable internal fun FunctionsHubPage(
    context: CampusBusinessContext,
    go: (String) -> Unit
) {
    Page {
        item(key = "functions-campus-services") {
            CampusListGroup {
                CampusListRow(
                    icon = SettingsGlyphs.campus,
                    title = "校园服务",
                    subtitle = if (context.stage == CampusStage.NO_SCHOOL) "选择学校后查看可用服务" else "首页快捷入口与本校服务",
                    large = true,
                    onClick = { go("services/detail") }
                )
            }
        }
        item(key = "functions-campus-news") {
            CampusListGroup {
                CampusListRow(
                    icon = SettingsGlyphs.info,
                    title = "校园资讯",
                    subtitle = "公开通知聚合、文章导入与 AI 总结（不配置 AI 亦可浏览）",
                    large = true,
                    onClick = { go("news") }
                )
            }
        }
    }
}

/** Rebuilt Campus Services page (校园服务): grouped white/dark cards matching Home style (no per-icon
 *  white borders), clear 12sp labels under every icon, 4-column grid excluding the 5 Daily items,
 *  one-tap add from All Services (dimmed once added), and long-press drag reorder in Home Shortcuts. */
@Composable internal fun MorePage(
    context: CampusBusinessContext,
    homeShortcuts: List<String> = listOf("grades", "rooms", "map", "bus"),
    onUpdateHomeShortcuts: (List<String>) -> Unit = {},
    go: (String) -> Unit
) {
    val dark = LocalCampusDark.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val ink = MaterialTheme.colorScheme.onSurface
    val toast = LocalCampusToast.current
    val tapFeedback = rememberCampusTapFeedback()
    val groups = CampusBusinessPolicy.visibleGroups(context)
    val allAvailableEntries = groups.flatMap { it.entries }.distinctBy { it.route }
    val dailyRoutes = dailyDestinations.map { it.route }.toSet()
    val serviceGroups = groups.mapNotNull { g ->
        val filtered = g.entries.filter { it.route !in dailyRoutes }
        if (filtered.isEmpty()) null else g.copy(entries = filtered)
    }
    val defaultShortcuts = listOf("grades", "rooms", "map", "bus").filter { r ->
        allAvailableEntries.any { it.route == r }
    }.ifEmpty { allAvailableEntries.take(4).map { it.route } }
    var editing by remember { mutableStateOf(false) }

    val selectedEntries = homeShortcuts.mapNotNull { route ->
        allAvailableEntries.firstOrNull { it.route == route }
    }.take(8)
    val selectedRoutes = selectedEntries.map { it.route }
    val selectedSet = selectedRoutes.toSet()

    @Composable
    fun ServiceIconTile(
        title: String,
        icon: ImageVector,
        badge: String? = null,
        dimmed: Boolean = false,
        dragging: Boolean = false,
        dragOffsetX: Float = 0f,
        dragOffsetY: Float = 0f,
        modifier: Modifier = Modifier,
        onClick: (() -> Unit)? = null
    ) {
        val chipBg = if (dark) CampusPalette.control(dark) else CampusPalette.background(dark)
        val badgeFill = when (badge) {
            "−" -> CampusPalette.danger(dark)
            "↗" -> if (dark) CampusPalette.darkPopup else Color.White
            else -> CampusPalette.accent(dark)
        }
        val badgeInk = when (badge) {
            "−" -> if (dark) CampusPalette.darkInk else Color.White
            "↗" -> muted
            else -> CampusPalette.onAccent(dark)
        }
        Column(
            modifier = modifier
                .zIndex(if (dragging) 2f else 0f)
                .graphicsLayer {
                    val s = if (dragging) 1.08f else 1f
                    scaleX = s
                    scaleY = s
                    translationX = dragOffsetX
                    translationY = dragOffsetY
                    alpha = if (dimmed) 0.42f else 1f
                }
                .clip(RoundedCornerShape(16.dp))
                .then(if (onClick != null) Modifier.campusClickable(role = Role.Button, onClick = onClick) else Modifier)
                .padding(horizontal = 3.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(Modifier.size(54.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.size(50.dp)
                        .background(chipBg, RoundedCornerShape(15.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = if (dimmed) muted else ink,
                        modifier = Modifier.size(23.dp)
                    )
                }
                if (badge != null) {
                    Box(
                        Modifier.align(Alignment.TopEnd)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(badgeFill),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            badge,
                            fontSize = 12.sp,
                            lineHeight = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = badgeInk
                        )
                    }
                }
            }
            Text(
                text = title,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Medium,
                color = if (dimmed) muted else ink,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    Page {
        if (!context.ready) {
            item(key = "more-loading") {
                CampusListGroup {
                    CampusListRow(title = "正在恢复学校状态", trailing = CampusRowTrailing.NONE)
                }
            }
        } else if (context.stage == CampusStage.NO_SCHOOL) {
            item(key = "more-select-school") {
                CampusListGroup {
                    CampusListRow(
                        icon = SettingsGlyphs.campus,
                        title = "选择学校",
                        subtitle = "根据学校展示可用功能",
                        large = true,
                        onClick = { go("my/school") }
                    )
                }
            }
        } else if (allAvailableEntries.isEmpty()) {
            item(key = "more-empty") {
                CampusListGroup {
                    CampusListRow(
                        icon = SettingsGlyphs.shield,
                        title = "统一身份认证",
                        subtitle = "本校校园服务尚未接入",
                        large = true,
                        onClick = { go("my/auth") }
                    )
                }
            }
        } else {
            item(key = "home-shortcuts-editor") {
                val latestRoutes by rememberUpdatedState(selectedRoutes)
                val latestOnUpdate by rememberUpdatedState(onUpdateHomeShortcuts)
                var gridSize by remember { mutableStateOf(IntSize.Zero) }
                var draggedIndex by remember { mutableIntStateOf(-1) }
                var dragOffset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
                val rowsCount = ((selectedEntries.size + 3) / 4).coerceAtLeast(1)

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (editing) "首页展示（${selectedEntries.size}/8 · 长按拖动排序）" else "首页展示（${selectedEntries.size}/8）",
                            Modifier.weight(1f),
                            style = CampusTypography.caption.copy(fontWeight = FontWeight.Medium),
                            color = muted
                        )
                        if (editing && defaultShortcuts.size >= 4) {
                            Text(
                                "恢复默认",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = muted,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .campusClickable(role = Role.Button) {
                                        tapFeedback()
                                        onUpdateHomeShortcuts(defaultShortcuts)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        Text(
                            if (editing) "完成" else "编辑",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = CampusPalette.accent(dark),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .campusClickable(role = Role.Button) {
                                    draggedIndex = -1
                                    dragOffset = androidx.compose.ui.geometry.Offset.Zero
                                    editing = !editing
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    HomeSurface {
                        Column(
                            Modifier.fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 8.dp)
                                .onSizeChanged { gridSize = it }
                                .pointerInput(editing, rowsCount) {
                                    if (!editing) return@pointerInput
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { start ->
                                            val count = latestRoutes.size
                                            if (count < 2 || gridSize.width <= 0 || gridSize.height <= 0) return@detectDragGesturesAfterLongPress
                                            val cellW = gridSize.width / 4f
                                            val cellH = gridSize.height / rowsCount.toFloat()
                                            val col = (start.x / cellW).toInt().coerceIn(0, 3)
                                            val row = (start.y / cellH).toInt().coerceIn(0, rowsCount - 1)
                                            val idx = row * 4 + col
                                            if (idx in 0 until count) {
                                                draggedIndex = idx
                                                dragOffset = androidx.compose.ui.geometry.Offset.Zero
                                            }
                                        },
                                        onDragEnd = {
                                            draggedIndex = -1
                                            dragOffset = androidx.compose.ui.geometry.Offset.Zero
                                        },
                                        onDragCancel = {
                                            draggedIndex = -1
                                            dragOffset = androidx.compose.ui.geometry.Offset.Zero
                                        },
                                        onDrag = { change, amount ->
                                            val from = draggedIndex
                                            val list = latestRoutes
                                            if (from < 0 || from !in list.indices || gridSize.width <= 0 || gridSize.height <= 0) return@detectDragGesturesAfterLongPress
                                            change.consume()
                                            dragOffset += amount
                                            val cellW = gridSize.width / 4f
                                            val cellH = gridSize.height / rowsCount.toFloat()
                                            val centerX = (from % 4 + 0.5f) * cellW + dragOffset.x
                                            val centerY = (from / 4 + 0.5f) * cellH + dragOffset.y
                                            val col = (centerX / cellW).toInt().coerceIn(0, 3)
                                            val row = (centerY / cellH).toInt().coerceIn(0, rowsCount - 1)
                                            val to = (row * 4 + col).coerceIn(0, list.lastIndex)
                                            if (to != from) {
                                                val moved = list.toMutableList()
                                                val item = moved.removeAt(from)
                                                moved.add(to, item)
                                                val dx = ((from % 4) - (to % 4)) * cellW
                                                val dy = ((from / 4) - (to / 4)) * cellH
                                                dragOffset = androidx.compose.ui.geometry.Offset(dragOffset.x + dx, dragOffset.y + dy)
                                                draggedIndex = to
                                                tapFeedback()
                                                latestOnUpdate(moved)
                                            }
                                        }
                                    )
                                },
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            selectedEntries.chunked(4).forEachIndexed { rowIndex, rowItems ->
                                Row(Modifier.fillMaxWidth()) {
                                    rowItems.forEachIndexed { colIndex, entry ->
                                        val globalIndex = rowIndex * 4 + colIndex
                                        val isDragging = draggedIndex == globalIndex
                                        ServiceIconTile(
                                            title = entry.title,
                                            icon = destinationGlyph(entry.route),
                                            badge = when {
                                                editing && selectedEntries.size > 4 -> "−"
                                                !editing && entry.external -> "↗"
                                                else -> null
                                            },
                                            dragging = isDragging,
                                            dragOffsetX = if (isDragging) dragOffset.x else 0f,
                                            dragOffsetY = if (isDragging) dragOffset.y else 0f,
                                            modifier = Modifier.weight(1f),
                                            onClick = if (isDragging) null else ({
                                                if (editing) {
                                                    if (selectedEntries.size > 4) {
                                                        onUpdateHomeShortcuts(selectedRoutes.filterNot { it == entry.route })
                                                    } else {
                                                        toast?.show("首页至少保留 4 个服务")
                                                    }
                                                } else go(entry.route)
                                            })
                                        )
                                    }
                                    repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }

            items(serviceGroups, key = { "service-group-${it.route}" }) { group ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (editing) "${group.title}（点击添加，已添加项已置灰）" else group.title,
                        Modifier.padding(start = 4.dp, top = 4.dp),
                        style = CampusTypography.caption.copy(fontWeight = FontWeight.Medium),
                        color = muted
                    )
                    HomeSurface {
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            group.entries.chunked(4).forEach { rowItems ->
                                Row(Modifier.fillMaxWidth()) {
                                    rowItems.forEach { entry ->
                                        val added = entry.route in selectedSet
                                        ServiceIconTile(
                                            title = entry.title,
                                            icon = destinationGlyph(entry.route),
                                            badge = when {
                                                editing && !added -> "+"
                                                !editing && entry.external -> "↗"
                                                else -> null
                                            },
                                            dimmed = editing && added,
                                            modifier = Modifier.weight(1f),
                                            onClick = {
                                                if (editing) {
                                                    if (added) {
                                                        toast?.show("已在首页展示")
                                                    } else if (selectedRoutes.size < 8) {
                                                        tapFeedback()
                                                        onUpdateHomeShortcuts(selectedRoutes + entry.route)
                                                    } else {
                                                        toast?.show("首页最多展示 8 个服务")
                                                    }
                                                } else go(entry.route)
                                            }
                                        )
                                    }
                                    repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable internal fun GatedBusiness(
    context: CampusBusinessContext,
    route: String,
    go: (String) -> Unit,
    content: @Composable () -> Unit
) {
    val gate = CampusBusinessPolicy.gate(context, route)
    if (gate == AccessGate.OPEN) {
        CompositionLocalProvider(
            LocalSchoolProvider provides context.provider
        ) { content() }
    } else Page {
        item { Heading(if (route == "schedule") "课程表" else BusinessNavigation.titles[route] ?: "校园服务") }
        item {
            val label = when (gate) {
                AccessGate.LOADING -> "正在恢复学校状态"
                AccessGate.SELECT_SCHOOL -> "请先选择学校"
                AccessGate.VERIFY_IDENTITY -> "请先完成学校统一身份认证"
                AccessGate.CONNECT_ACADEMIC -> "请连接学校教务"
                AccessGate.SELECT_CAMPUS -> "请先选择常用校区"
                else -> "当前学校尚未接入此服务"
            }
            CampusListGroup {
                CampusListRow(title = label, trailing = CampusRowTrailing.NONE)
                CampusBusinessPolicy.recoveryRoute(gate)?.let { target ->
                    CampusDivider(startIndent = CampusSpacing.rowHorizontal)
                    CampusListRow(
                        title = when (gate) {
                            AccessGate.SELECT_SCHOOL -> "选择学校"
                            AccessGate.VERIFY_IDENTITY -> "统一身份认证"
                            AccessGate.CONNECT_ACADEMIC -> "教务查询"
                            AccessGate.SELECT_CAMPUS -> "选择常用校区"
                            else -> "返回学校管理"
                        },
                        onClick = { go(target) }
                    )
                }
            }
        }
    }
}

@Composable internal fun BusinessCategory(
    group: BusinessGroup,
    go: (String) -> Unit,
) = Page {
    item { Heading(group.title) }
    item {
        CampusListGroup {
            group.entries.forEachIndexed { i, d ->
                if (i > 0) CampusDivider()
                CampusListRow(
                    icon = destinationGlyph(d.route),
                    title = d.title,
                    trailing = if (d.external) CampusRowTrailing.EXTERNAL else CampusRowTrailing.CHEVRON,
                    onClick = { go(d.route) }
                )
            }
        }
    }
}

@Composable internal fun Notices(
    ref: JSONObject,
    open: (String) -> Unit,
    go: (String) -> Unit = {},
    webAuthenticated: Boolean = false
) = Page {
    item {
        Heading("校园通知", "内置参考通知，非实时列表")
        Spacer(Modifier.height(10.dp))
        if (webAuthenticated) {
            CampusButton(text = "免密查看学校官方通知") { go("school_web/notices") }
            Spacer(Modifier.height(8.dp))
        }
        External(LocalSchoolProvider.current.noticesUrl, "浏览器打开官方通知", open)
    }
    val notices = ref.optJSONArray("notices").objects()
    if (notices.isEmpty()) item { Text("没有内置参考通知", color = MaterialTheme.colorScheme.onSurfaceVariant) }
    else item {
        CampusListGroup {
            notices.forEachIndexed { idx, n ->
                if (idx > 0) CampusDivider(startIndent = CampusSpacing.rowHorizontal)
                CampusListRow(
                    title = n.text("title"),
                    subtitle = "${n.text("department")} · ${n.text("date")}",
                    large = true,
                    trailing = CampusRowTrailing.EXTERNAL,
                    onClick = { open(n.text("url")) }
                )
            }
        }
    }
}

@Composable
internal fun EmptyDailyPage(context: CampusBusinessContext, go: (String) -> Unit) {
    if (!context.ready || context.stage == CampusStage.NO_SCHOOL) {
        GatedBusiness(context, "daily", go) {}
        return
    }
    Page {
        item { Heading("日常") }
        item { CampusListGroup { CampusListRow(title = "当前学校暂无可用的日常服务", trailing = CampusRowTrailing.NONE) } }
    }
}
