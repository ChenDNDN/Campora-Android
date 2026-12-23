package cn.campora.app.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

/** Rebuilt Campus Services page (校园服务): customizable Home shortcuts (4-8 icons) on top,
 *  and independent 4-column square icon grid below excluding the 5 items already in Daily. */
@Composable internal fun MorePage(
    context: CampusBusinessContext,
    homeShortcuts: List<String> = listOf("grades", "rooms", "map", "bus"),
    onUpdateHomeShortcuts: (List<String>) -> Unit = {},
    go: (String) -> Unit
) {
    val dark = LocalCampusDark.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val ink = MaterialTheme.colorScheme.onSurface
    val card = CampusPalette.card(dark)
    val border = CampusPalette.cardBorder(dark)
    val groups = CampusBusinessPolicy.visibleGroups(context)
    val allAvailableEntries = groups.flatMap { it.entries }.distinctBy { it.route }
    val dailyRoutes = dailyDestinations.map { it.route }.toSet()
    val serviceEntries = allAvailableEntries.filter { it.route !in dailyRoutes }
    var editing by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }

    val selectedEntries = homeShortcuts.mapNotNull { route ->
        allAvailableEntries.firstOrNull { it.route == route }
    }.take(8)
    val selectedSet = selectedEntries.map { it.route }.toSet()
    val candidateEntries = allAvailableEntries.filter { it.route !in selectedSet }

    @Composable
    fun ServiceSquareTile(
        title: String,
        icon: ImageVector,
        badge: String? = null,
        dimmed: Boolean = false,
        onClick: () -> Unit
    ) {
        val tileShape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)
        Column(
            modifier = Modifier
                .aspectRatio(1f)
                .clip(tileShape)
                .background(card.copy(alpha = if (dimmed) 0.55f else 1f))
                .then(if (border.alpha > 0f) Modifier.border(0.5.dp, border, tileShape) else Modifier)
                .campusClickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(contentAlignment = Alignment.TopEnd) {
                Box(Modifier.padding(4.dp)) {
                    HomeGlyph(icon)
                }
                if (badge != null) {
                    Text(
                        badge,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (badge == "−") CampusPalette.danger(dark) else CampusPalette.accent(dark)
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                title,
                style = CampusTypography.badge,
                color = if (dimmed) muted else ink,
                maxLines = 1
            )
        }
    }

    Page {
        item(key = "services-heading") {
            Heading("校园服务", "首页快捷入口与全部服务")
        }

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
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "首页展示（${selectedEntries.size}/8）",
                            Modifier.weight(1f),
                            style = CampusTypography.caption.copy(fontWeight = FontWeight.Medium),
                            color = muted
                        )
                        Text(
                            if (editing) "完成" else "编辑",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = CampusPalette.accent(dark),
                            modifier = Modifier
                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(50))
                                .campusClickable(role = Role.Button) { editing = !editing }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        selectedEntries.chunked(4).forEach { rowItems ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                rowItems.forEach { entry ->
                                    Box(Modifier.weight(1f)) {
                                        ServiceSquareTile(
                                            title = entry.title,
                                            icon = destinationGlyph(entry.route),
                                            badge = if (editing && selectedEntries.size > 4) "−" else null,
                                            onClick = {
                                                if (editing) {
                                                    if (selectedEntries.size > 4) {
                                                        onUpdateHomeShortcuts(selectedEntries.map { it.route }.filterNot { it == entry.route })
                                                    }
                                                } else go(entry.route)
                                            }
                                        )
                                    }
                                }
                                repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                    if (editing && candidateEntries.isNotEmpty() && selectedEntries.size < 8) {
                        Text(
                            "点击添加到首页（最多 8 个，最少 4 个）",
                            style = CampusTypography.caption,
                            color = muted,
                            modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            candidateEntries.chunked(4).forEach { rowItems ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    rowItems.forEach { entry ->
                                        Box(Modifier.weight(1f)) {
                                            ServiceSquareTile(
                                                title = entry.title,
                                                icon = destinationGlyph(entry.route),
                                                badge = "+",
                                                dimmed = true,
                                                onClick = {
                                                    if (selectedEntries.size < 8) {
                                                        onUpdateHomeShortcuts(selectedEntries.map { it.route } + entry.route)
                                                    }
                                                }
                                            )
                                        }
                                    }
                                    repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }

            if (serviceEntries.isNotEmpty()) {
                item(key = "all-services-grid") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "全部服务",
                            Modifier.padding(start = 4.dp, top = 4.dp),
                            style = CampusTypography.caption.copy(fontWeight = FontWeight.Medium),
                            color = muted
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            serviceEntries.chunked(4).forEach { rowItems ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    rowItems.forEach { entry ->
                                        Box(Modifier.weight(1f)) {
                                            ServiceSquareTile(
                                                title = entry.title,
                                                icon = destinationGlyph(entry.route),
                                                onClick = { go(entry.route) }
                                            )
                                        }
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
