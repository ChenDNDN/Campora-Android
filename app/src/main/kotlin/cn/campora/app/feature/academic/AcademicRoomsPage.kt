package cn.campora.app.feature.academic

import cn.campora.app.school.api.*

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.time.LocalDate
import cn.campora.app.data.objects
import cn.campora.app.data.text
import cn.campora.app.design.CampusHintNote
import cn.campora.app.design.*
import cn.campora.app.design.LocalCampusDark
import cn.campora.app.design.campusClickable
import cn.campora.app.feature.account.CampusDanger
import cn.campora.app.feature.home.CampusPillChip
import cn.campora.app.feature.home.External
import cn.campora.app.feature.home.LocalSchoolProvider
import cn.campora.app.feature.home.Page
import cn.campora.app.feature.home.campusName
import cn.campora.app.motion.CampusAnimatedMorphIcon
import cn.campora.app.motion.CampusMorphPair

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun Rooms(
    data: JSONObject,
    campus: String,
    open: (String) -> Unit,
    mobile: MobileAcademicState? = null,
    repo: AcademicProvider? = null
) {
    val dark = LocalCampusDark.current
    val cardFill = CampusPalette.card(dark)
    val cardStroke = CampusPalette.cardBorder(dark)
    val controlFill = CampusPalette.control(dark)
    val divider = CampusPalette.divider(dark)
    val ink = CampusPalette.ink(dark)
    val muted = CampusPalette.muted(dark)
    val success = CampusPalette.success(dark)

    val now by rememberCampusMinuteClock()
    val todayDate = now.toLocalDate()
    val nowTime = now.toLocalTime()

    val online = mobile != null && repo != null && mobile.account != null && (mobile.connected || mobile.savedPassword)
    val provider = LocalSchoolProvider.current
    val campuses = provider.school.campuses
    var selectedCampus by rememberSaveable(campus, campuses) {
        mutableStateOf(campus.takeIf { id -> campuses.any { it.first == id } } ?: campuses.firstOrNull()?.first.orEmpty())
    }
    val snapshot = mobile?.rooms?.get(selectedCampus)
        ?: data.optJSONArray("classroomSnapshots").objects().find { it.text("campus") == selectedCampus }
    val snapshotDateText = snapshot?.text("date").orEmpty()
    val snapshotDate = remember(snapshotDateText) { runCatching { LocalDate.parse(snapshotDateText) }.getOrNull() }
    val isSnapshotToday = snapshotDate == todayDate
    val isLiveToday = snapshot?.optBoolean("mobileLive") == true && isSnapshotToday

    var autoQueriedCampuses by remember(mobile?.account, mobile?.connected, mobile?.savedPassword, todayDate) { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(selectedCampus, online, todayDate, mobile?.account) {
        if (online && mobile.rooms[selectedCampus]?.text("date") != todayDate.toString() && selectedCampus !in autoQueriedCampuses) {
            autoQueriedCampuses = autoQueriedCampuses + selectedCampus
            repo.query(MobileQuery.ROOMS, "", selectedCampus)
        }
    }

    val occupiedSlots = remember(data, todayDate) { AcademicRoomsLogic.occupiedSlotsToday(data, todayDate) }
    val hasTodayCourseTable = remember(data, todayDate) { AcademicRoomsLogic.hasTodaySchedule(data, todayDate) }

    var query by rememberSaveable(selectedCampus) { mutableStateOf("") }
    var upcomingOnly by rememberSaveable { mutableStateOf(false) }
    var avoidBusy by rememberSaveable(hasTodayCourseTable) { mutableStateOf(false) }

    val sections = remember(snapshot, query, avoidBusy, occupiedSlots, upcomingOnly, todayDate, nowTime) {
        AcademicRoomsLogic.buildSections(
            snapshot = snapshot,
            query = query,
            avoidBusy = avoidBusy && hasTodayCourseTable,
            occupiedSlots = occupiedSlots,
            upcomingOnly = upcomingOnly,
            today = todayDate,
            nowTime = nowTime
        )
    }
    val totalRooms = remember(selectedCampus, sections) {
        AcademicRoomsLogic.countUniqueRooms(selectedCampus, sections)
    }
    val refreshing = mobile != null && selectedCampus in mobile.queryingCampuses
    val roomError = mobile?.roomErrors?.get(selectedCampus)
    val focusManager = LocalFocusManager.current

    var expandedKeys by rememberSaveable(selectedCampus) { mutableStateOf<List<String>>(emptyList()) }
    var userCollapsedAll by rememberSaveable(selectedCampus) { mutableStateOf(false) }
    LaunchedEffect(sections, userCollapsedAll) {
        if (!userCollapsedAll && sections.isNotEmpty() && expandedKeys.none { k -> sections.any { it.key == k } }) {
            expandedKeys = listOf(sections.first().key)
        }
    }

    Page {
        item(key = "rooms-toolbar") {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CampusSegmentedControl(
                        options = campuses,
                        selectedOption = selectedCampus,
                        modifier = Modifier.weight(1f),
                        onSelect = { id ->
                            selectedCampus = id
                            userCollapsedAll = false
                        }
                    )
                    if (online) {
                        CampusRefreshButton(
                            busy = refreshing,
                            enabled = !refreshing,
                            contentDescription = "刷新空教室",
                            onClick = { repo.query(MobileQuery.ROOMS, "", selectedCampus) }
                        )
                    }
                }

                // Capsule search bar matching Campora's search field aesthetics
                Row(
                    Modifier.fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(50))
                        .background(cardFill)
                        .then(if (cardStroke.alpha > 0f) Modifier.border(.5.dp, cardStroke, RoundedCornerShape(50)) else Modifier)
                        .padding(horizontal = 15.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.Search, null, tint = muted, modifier = Modifier.size(19.dp))
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        textStyle = TextStyle(color = ink, fontSize = 15.sp),
                        cursorBrush = SolidColor(ink),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                        decorationBox = { inner ->
                            Box {
                                if (query.isEmpty()) Text("搜索教学楼或教室号", fontSize = 15.sp, color = muted)
                                inner()
                            }
                        }
                    )
                    if (query.isNotEmpty()) {
                        Box(
                            Modifier.size(24.dp)
                                .clip(CircleShape)
                                .background(controlFill)
                                .campusClickable(role = Role.Button) { query = "" },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Close, "清空搜索", tint = muted, modifier = Modifier.size(13.dp))
                        }
                    }
                }

                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CampusPillChip(
                        selected = isSnapshotToday && upcomingOnly,
                        label = "仅看当前起",
                        enabled = isSnapshotToday
                    ) {
                        upcomingOnly = !upcomingOnly
                        userCollapsedAll = false
                    }
                    CampusPillChip(
                        selected = isSnapshotToday && avoidBusy && hasTodayCourseTable,
                        label = if (isSnapshotToday && hasTodayCourseTable && occupiedSlots.isNotEmpty()) {
                            "避开我有课（${occupiedSlots.size}节）"
                        } else "避开我有课",
                        enabled = isSnapshotToday && hasTodayCourseTable
                    ) {
                        avoidBusy = !avoidBusy
                        userCollapsedAll = false
                    }
                }
            }
        }

        if (!roomError.isNullOrBlank()) {
            item(key = "rooms-error") {
                val shape = RoundedCornerShape(18.dp)
                Box(
                    Modifier.fillMaxWidth()
                        .clip(shape)
                        .background(CampusDanger.copy(alpha = if (dark) .16f else .10f))
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text(roomError, fontSize = 13.sp, lineHeight = 18.sp, color = CampusDanger)
                }
            }
        }

        if (snapshot != null) {
            item(key = "rooms-summary") {
                val summaryShape = RoundedCornerShape(24.dp)
                val dateText = snapshotDateText
                val isToday = isLiveToday
                Row(
                    Modifier.fillMaxWidth()
                        .clip(summaryShape)
                        .background(cardFill)
                        .then(if (cardStroke.alpha > 0f) Modifier.border(.5.dp, cardStroke, summaryShape) else Modifier)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            if (sections.isNotEmpty()) "${sections.size} 个时段可用 · 空余 $totalRooms 间"
                            else "当前筛选下暂无空教室",
                            style = CampusTypography.listTitleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = ink
                        )
                        Text(
                            listOfNotNull(
                                campusName(provider, selectedCampus),
                                dateText.takeIf { it.isNotBlank() }?.let { if (!isSnapshotToday) "历史数据 $it" else it },
                                if (isSnapshotToday && avoidBusy && hasTodayCourseTable && occupiedSlots.isNotEmpty()) "已过滤有课时段" else null
                            ).joinToString(" · "),
                            style = CampusTypography.caption,
                            color = muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val badgeInk = if (isToday) success else muted
                    CampusStatusBadge(
                        text = when {
                            roomError != null -> "上次同步"
                            isToday -> "今日在线"
                            !isSnapshotToday && dateText.isNotBlank() -> "历史"
                            else -> "离线参考"
                        },
                        tint = badgeInk,
                        containerColor = badgeInk.copy(alpha = if (dark) .20f else .12f)
                    )
                }
            }
        }

        if (sections.isEmpty()) {
            item(key = "rooms-empty") {
                val containerShape = RoundedCornerShape(24.dp)
                Column(
                    Modifier.fillMaxWidth()
                        .clip(containerShape)
                        .background(cardFill)
                        .then(if (cardStroke.alpha > 0f) Modifier.border(.5.dp, cardStroke, containerShape) else Modifier)
                        .padding(horizontal = 20.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val hasAnyPeriod = (snapshot?.optJSONArray("periods")?.length() ?: 0) > 0
                    Text(
                        when {
                            refreshing -> "正在查询空教室…"
                            roomError != null && snapshot == null -> "未能获取空教室"
                            snapshot == null -> "尚未获取${campusName(provider, selectedCampus)}空教室"
                            query.isNotBlank() -> "未找到匹配“$query”的教室"
                            hasAnyPeriod -> "当前时段筛选下暂无可用教室"
                            else -> "${campusName(provider, selectedCampus)}今日暂无空教室"
                        },
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = ink
                    )
                    Text(
                        when {
                            snapshot == null && online -> "点击右上角刷新按钮从学校移动教务获取"
                            snapshot == null -> "连接移动教务后在此查看"
                            hasAnyPeriod && (upcomingOnly || avoidBusy) -> "可关闭「仅看当前起」或「避开我有课」查看全天时段"
                            else -> "请以学校官方教务系统实时安排为准"
                        },
                        fontSize = 13.sp,
                        color = muted
                    )
                    if (snapshot == null && !online) {
                        LocalSchoolProvider.current.academicPortals["rooms"]?.let { url ->
                            Spacer(Modifier.height(4.dp))
                            External(url, open = open)
                        }
                    }
                }
            }
        } else {
            sections.forEach { section ->
                item(key = "rooms-period-${selectedCampus}-${section.key}") {
                    val expanded = query.isNotBlank() || section.key in expandedKeys
                    val containerShape = RoundedCornerShape(24.dp)
                    val accentBar = section.periodNum?.let { courseColor("period-$it") } ?: success
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(containerShape)
                            .background(cardFill)
                            .then(if (cardStroke.alpha > 0f) Modifier.border(.5.dp, cardStroke, containerShape) else Modifier)
                    ) {
                        Row(
                            Modifier.fillMaxWidth()
                                .campusClickable(role = Role.Button) {
                                    if (query.isBlank()) {
                                        val next = if (section.key in expandedKeys) {
                                            expandedKeys - section.key
                                        } else {
                                            expandedKeys + section.key
                                        }
                                        expandedKeys = next
                                        userCollapsedAll = next.isEmpty()
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                Modifier.size(width = 3.dp, height = 30.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(accentBar)
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    section.name,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ink
                                )
                                if (section.time.isNotBlank()) {
                                    Text(
                                        section.time,
                                        fontSize = 12.5.sp,
                                        color = muted
                                    )
                                }
                            }
                            Box(
                                Modifier.clip(RoundedCornerShape(50))
                                    .background(success.copy(alpha = if (dark) .18f else .11f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    "空余 ${section.totalRooms} 间",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = success
                                )
                            }
                            if (query.isBlank()) {
                                CampusAnimatedMorphIcon(
                                    CampusMorphPair.ChevronFlip,
                                    expanded,
                                    muted,
                                    Modifier.size(18.dp),
                                    if (expanded) "收起" else "展开"
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = expanded,
                            enter = fadeIn(tween(180, easing = FastOutSlowInEasing)) + expandVertically(
                                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                            ),
                            exit = fadeOut(tween(130, easing = FastOutSlowInEasing)) + shrinkVertically(
                                animationSpec = tween(180, easing = FastOutSlowInEasing)
                            )
                        ) {
                            Column(
                                Modifier.fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                HorizontalDivider(thickness = .5.dp, color = divider)
                                section.groups.forEach { group ->
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (section.groups.size > 1 || group.building != "教学楼教室") {
                                            Text(
                                                "${group.building} · ${group.rooms.size} 间",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = muted
                                            )
                                        }
                                        FlowRow(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            group.rooms.forEach { room ->
                                                Row(
                                                    Modifier.clip(RoundedCornerShape(12.dp))
                                                        .background(controlFill)
                                                        .padding(horizontal = 11.dp, vertical = 7.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    Text(
                                                        room.label,
                                                        fontSize = 13.5.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = ink
                                                    )
                                                    if (room.capacity.isNotBlank()) {
                                                        Text(
                                                            room.capacity,
                                                            fontSize = 11.sp,
                                                            color = muted
                                                        )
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
            }
        }

        item(key = "rooms-footer") {
            val fetched = snapshot?.text("fetchedAt").orEmpty().ifBlank { "尚未同步" }
            val meta = listOf(
                if (snapshot?.optBoolean("mobileLive") == true) "学校移动教务" else "上次同步",
                campusName(provider, selectedCampus),
                "获取时间：$fetched"
            ).joinToString(" · ")
            CampusHintNote(
                text = "$meta\n空闲教室数据仅供参考，请以学校官方教务系统为准。",
                color = muted,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}
