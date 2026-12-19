package cn.campora.app.feature.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import cn.campora.app.data.*
import cn.campora.app.design.*
import cn.campora.app.feature.account.*
import cn.campora.app.motion.*

internal data class DailyDestination(val route: String, val label: String)

internal val dailyDestinations = listOf(
    DailyDestination("schedule", "课程表"),
    DailyDestination("assignments", "作业"),
    DailyDestination("exams", "考试"),
    DailyDestination("rooms", "空教室"),
    DailyDestination("bus", "班车")
)

internal object DailyChannelPolicy {
    private val byRoute = dailyDestinations.associateBy { it.route }

    fun normalize(raw: String?): List<DailyDestination> {
        if (raw.isNullOrBlank()) return dailyDestinations
        val parsed = raw.split(",").map { it.trim() }.mapNotNull { byRoute[it] }.distinctBy { it.route }
        return if (parsed.isEmpty()) dailyDestinations else parsed
    }

    fun normalizeRoutes(routes: List<String>): List<String> {
        val parsed = routes.map { it.trim() }.filter { it in byRoute }.distinct()
        return if (parsed.isEmpty()) dailyDestinations.map { it.route } else parsed
    }

    fun encode(channels: List<DailyDestination>): String =
        normalizeRoutes(channels.map { it.route }).joinToString(",")

    fun hidden(active: List<DailyDestination>): List<DailyDestination> {
        val ids = active.map { it.route }.toSet()
        return dailyDestinations.filter { it.route !in ids }
    }

    fun add(active: List<DailyDestination>, route: String): List<DailyDestination> {
        val target = byRoute[route] ?: return active
        return if (active.any { it.route == route }) active else active + target
    }

    fun remove(active: List<DailyDestination>, route: String): List<DailyDestination> {
        if (active.size <= 1) return active
        val next = active.filterNot { it.route == route }
        return if (next.isEmpty()) active else next
    }

    fun move(active: List<DailyDestination>, from: Int, to: Int): List<DailyDestination> {
        if (from !in active.indices || to !in active.indices || from == to) return active
        val list = active.toMutableList()
        val item = list.removeAt(from)
        list.add(to, item)
        return list
    }
}

internal val LocalDailyPage = staticCompositionLocalOf { false }

/** Horizontal gestures are scoped to this pager. No main tab or drawer gesture is installed here.
 * Nested horizontal scrolls (e.g. a wide timetable) retain their own scroll handling. */
@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun DailyPager(
    pager: PagerState,
    channels: List<DailyDestination> = dailyDestinations,
    content: @Composable (String) -> Unit
) {
    val parentRoute = LocalScrollRoute.current
    val lastIdx = (channels.size - 1).coerceAtLeast(0)
    // Watchdog settle: if an interrupted gesture leaves the pager stranded mid-page, snap cleanly.
    LaunchedEffect(pager.isScrollInProgress) {
        if (!pager.isScrollInProgress) {
            val offset = pager.currentPageOffsetFraction
            if (kotlin.math.abs(offset) > 0.02f) {
                val target = when {
                    offset >= 0.35f -> (pager.currentPage + 1).coerceAtMost(lastIdx)
                    offset <= -0.35f -> (pager.currentPage - 1).coerceAtLeast(0)
                    else -> pager.currentPage
                }
                pager.animateScrollToPage(target)
            }
        }
    }
    HorizontalPager(
        state = pager,
        modifier = Modifier.fillMaxSize(),
        beyondViewportPageCount = 1,
        flingBehavior = androidx.compose.foundation.pager.PagerDefaults.flingBehavior(
            state = pager,
            snapPositionalThreshold = 0.35f
        ),
        key = { index -> channels.getOrNull(index)?.route ?: "daily-$index" }
    ) { index ->
        val route = channels.getOrNull(index)?.route ?: return@HorizontalPager
        CompositionLocalProvider(
            LocalDailyPage provides true,
            LocalScrollRoute provides "$parentRoute/daily/$route"
        ) { content(route) }
    }
}

/** Reserve enough space for the scaled text and underline without shifting the standard header. */
@Composable internal fun dailyFloatingHeaderHeight(): androidx.compose.ui.unit.Dp {
    val density = LocalDensity.current
    return maxOf(78.dp, CampusHeaderButtonSize / 2 + with(density) { 22.sp.toDp() / 2 + 4.sp.toDp() } + 27.dp)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun DailyTabStrip(
    channels: List<DailyDestination>,
    selected: Int,
    settled: Int,
    onSelect: (Int) -> Unit,
    position: () -> Float = { selected.toFloat() },
    onLongPressManage: () -> Unit = {}
) {
    val scroll = rememberScrollState()
    val dark = LocalCampusDark.current
    val glass = LocalCampusDesign.current == CampusDesignTheme.LIQUID_GLASS
    val ink = MaterialTheme.colorScheme.onSurface
    val density = LocalDensity.current
    val fontSize = 16.sp
    val underlineGapPx = with(density) { (fontSize.toPx() * DailyHeaderMetrics.underlineGapFraction) }
    val lineHeightPx = with(density) { 3.dp.toPx().coerceAtLeast(1f) }
    val scope = rememberCoroutineScope()
    val tapFeedback = rememberCampusTapFeedback()
    val longPressFeedback = rememberCampusLongPressFeedback()
    // Stable size-only caches (never mutated inside layout/measure) so 120Hz swipes cause zero relayout loops.
    val tabWidths = remember(channels) { mutableStateMapOf<Int, Int>() }
    val labelWidths = remember(channels) { mutableStateMapOf<Int, Int>() }
    val labelHeights = remember(channels) { mutableStateMapOf<Int, Int>() }
    val arrowSlotDp = 30.dp
    val arrowSlotPx = with(density) { arrowSlotDp.toPx() }
    val activeInk = CampusPalette.tabInk(dark, true, glass, ink)
    val inactiveInk = CampusPalette.tabInk(dark, false, glass, ink)
    val backAlpha by remember(scroll, arrowSlotPx, channels) {
        derivedStateOf {
            val w0 = tabWidths[0] ?: 0
            val l0 = labelWidths[0] ?: 0
            if (w0 <= 0 || !scroll.canScrollBackward) 0f
            else {
                val firstTextRight = (w0 + l0) / 2f
                val w1 = tabWidths[1] ?: 0
                val l1 = labelWidths[1] ?: 0
                val secondTextLeft = if (w1 > 0) w0 + (w1 - l1) / 2f else firstTextRight + arrowSlotPx * 1.5f
                val revealStart = firstTextRight.coerceAtLeast(1f)
                val idealEnd = secondTextLeft - arrowSlotPx
                val revealEnd = if (idealEnd > revealStart + 8f) idealEnd else (revealStart + arrowSlotPx * 0.55f)
                ((scroll.value.toFloat() - revealStart) / (revealEnd - revealStart)).coerceIn(0f, 1f)
            }
        }
    }
    val left = scroll.canScrollBackward
    val right = scroll.canScrollForward
    val leftOffsetPx = arrowSlotPx * backAlpha
    val latestPosition by rememberUpdatedState(position)

    BoxWithConstraints(Modifier.fillMaxWidth().clipToBounds()) {
        val count = channels.size.coerceAtLeast(1)
        val minimum = maxWidth / count
        val leftFade by animateFloatAsState(if (left) 1f else 0f, label = "daily left")
        val rightFade by animateFloatAsState(if (right) 1f else 0f, label = "daily right")
        Box(
            Modifier.fillMaxWidth()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val w = size.width.coerceAtLeast(1f)
                    val edge = minOf(26.dp.toPx() / w, .22f)
                    val startFrac = (leftOffsetPx / w).coerceIn(0f, .35f)
                    val leftEnd = (startFrac + edge).coerceAtMost(.5f)
                    val rightStart = (1f - edge).coerceAtLeast(.5f)
                    val opaque = Color.Black
                    val stops = buildList {
                        if (startFrac > 0.001f) {
                            add(0f to Color.Transparent)
                            add(startFrac to opaque.copy(alpha = (1f - leftFade).coerceIn(0f, 1f)))
                        } else {
                            add(0f to opaque.copy(alpha = (1f - leftFade).coerceIn(0f, 1f)))
                        }
                        add((startFrac + (leftEnd - startFrac) * .45f) to opaque.copy(alpha = (1f - .38f * leftFade).coerceIn(0f, 1f)))
                        add(leftEnd to opaque)
                        add(rightStart to opaque)
                        add((rightStart + (1f - rightStart) * .55f) to opaque.copy(alpha = (1f - .38f * rightFade).coerceIn(0f, 1f)))
                        add(1f to opaque.copy(alpha = (1f - rightFade).coerceIn(0f, 1f)))
                    }
                    drawRect(Brush.horizontalGradient(*stops.toTypedArray()), blendMode = BlendMode.DstIn)
                }
                .dailyEdgeBlur(left, right, leftOffsetPx)
        ) {
            // Draw the continuous sliding pill underline in the draw phase so swiping causes zero recomposition.
            Row(
                Modifier.fillMaxWidth()
                    .horizontalScroll(scroll)
                    .selectableGroup()
                    .drawWithContent {
                        drawContent()
                        val lastIdx = (channels.size - 1).coerceAtLeast(0)
                        val p = latestPosition().coerceIn(0f, lastIdx.toFloat())
                        val i0 = kotlin.math.floor(p).toInt().coerceIn(0, lastIdx)
                        val i1 = (i0 + 1).coerceIn(0, lastIdx)
                        val f = (p - i0).coerceIn(0f, 1f)
                        val w0 = tabWidths[i0] ?: return@drawWithContent
                        val l0 = labelWidths[i0] ?: return@drawWithContent
                        val lh0 = labelHeights[i0] ?: return@drawWithContent
                        val w1 = tabWidths[i1] ?: w0
                        val l1 = labelWidths[i1] ?: l0
                        val x0 = (0 until i0).sumOf { tabWidths[it] ?: 0 }
                        val x1 = (0 until i1).sumOf { tabWidths[it] ?: 0 }
                        val c0 = x0 + w0 / 2f
                        val c1 = x1 + w1 / 2f
                        val lw = ((l0 + (l1 - l0) * f) * 0.85f).coerceAtLeast(1f)
                        val cx = c0 + (c1 - c0) * f
                        val labelY = DailyHeaderMetrics.labelTop(CampusHeaderButtonSize.roundToPx(), lh0)
                        val y = labelY + lh0 + underlineGapPx
                        drawRoundRect(
                            color = activeInk,
                            topLeft = Offset(cx - lw / 2f, y),
                            size = androidx.compose.ui.geometry.Size(lw, lineHeightPx),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(lineHeightPx / 2f, lineHeightPx / 2f)
                        )
                    },
                verticalAlignment = Alignment.Top
            ) {
                channels.forEachIndexed { index, item ->
                    val active = index == selected
                    val requester = remember(item.route) { BringIntoViewRequester() }
                    val source = remember { MutableInteractionSource() }
                    LaunchedEffect(settled, channels) {
                        if (settled == index) requester.bringIntoView()
                    }
                    Layout(
                        modifier = Modifier
                            .onSizeChanged { if (tabWidths[index] != it.width) tabWidths[index] = it.width }
                            .widthIn(min = minimum)
                            .bringIntoViewRequester(requester)
                            .semantics { this.selected = active }
                            .combinedClickable(
                                interactionSource = source,
                                indication = null,
                                role = Role.Tab,
                                hapticFeedbackEnabled = false,
                                onClick = {
                                    tapFeedback()
                                    onSelect(index)
                                },
                                onLongClick = {
                                    longPressFeedback()
                                    onLongPressManage()
                                }
                            )
                            .padding(horizontal = 8.dp),
                        content = {
                            Text(
                                item.label,
                                fontSize = fontSize,
                                lineHeight = 22.sp,
                                color = if (active) activeInk else inactiveInk,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                modifier = Modifier
                                    .onSizeChanged {
                                        if (labelWidths[index] != it.width) labelWidths[index] = it.width
                                        if (labelHeights[index] != it.height) labelHeights[index] = it.height
                                    }
                                    .graphicsLayer {
                                        val pos = latestPosition().coerceIn(0f, (channels.size - 1).coerceAtLeast(0).toFloat())
                                        val focus = (1f - kotlin.math.abs(index - pos)).coerceIn(0f, 1f)
                                        alpha = if (active) 0.72f + 0.28f * focus else 0.78f + 0.22f * focus
                                    }
                            )
                        }
                    ) { measurables, constraints ->
                        val label = measurables[0].measure(constraints.copy(minWidth = 0, minHeight = 0))
                        val labelY = DailyHeaderMetrics.labelTop(CampusHeaderButtonSize.roundToPx(), label.height)
                        val underlineBottom = labelY + label.height + underlineGapPx.toInt() + lineHeightPx.toInt() + 4.dp.roundToPx()
                        val width = label.width.coerceIn(constraints.minWidth, constraints.maxWidth)
                        val height = maxOf(CampusHeaderButtonSize.roundToPx(), underlineBottom)
                            .coerceIn(constraints.minHeight, constraints.maxHeight)
                        layout(width, height) {
                            label.placeRelative((width - label.width) / 2, labelY)
                        }
                    }
                }
            }
        }
        // Backgroundless circular arrow: fades in strictly after leftmost tab exits left edge,
        // and clicking it returns both scroll position and active pager page to the first channel.
        if (backAlpha > 0.01f) {
            Box(
                Modifier.align(Alignment.TopStart)
                    .size(arrowSlotDp, CampusHeaderButtonSize)
                    .graphicsLayer { alpha = backAlpha }
                    .clip(CircleShape)
                    .campusClickable(enabled = backAlpha > 0.35f, role = Role.Button) {
                        tapFeedback()
                        onSelect(0)
                        scope.launch { scroll.animateScrollTo(0) }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.KeyboardArrowLeft, "回到第一个频道", tint = ink, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable private fun DragHandleGlyph(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(18.dp)) {
        val stroke = 1.6.dp.toPx()
        val x0 = size.width * .15f
        val x1 = size.width * .85f
        listOf(.28f, .50f, .72f).forEach { frac ->
            val y = size.height * frac
            drawLine(tint, Offset(x0, y), Offset(x1, y), strokeWidth = stroke, cap = StrokeCap.Round)
        }
    }
}

@Composable internal fun DailyChannelManagerContent(
    channels: List<DailyDestination>,
    panel: Color,
    outline: Color,
    ink: Color,
    muted: Color,
    onUpdate: (List<DailyDestination>) -> Unit
) {
    val dark = LocalCampusDark.current
    val density = LocalDensity.current
    val tapFeedback = rememberCampusTapFeedback()
    val longPressFeedback = rememberCampusLongPressFeedback()
    val latestChannels by rememberUpdatedState(channels)
    val latestUpdate by rememberUpdatedState(onUpdate)
    var draftChannels by remember { mutableStateOf(channels) }
    var draggingRoute by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(channels, draggingRoute) {
        if (draggingRoute == null) draftChannels = channels
    }
    val hidden = DailyChannelPolicy.hidden(draftChannels)
    val rowHeightPx = with(density) { SettingsCapsule.smallHeight.toPx() }
    var measuredRowHeight by remember { mutableFloatStateOf(rowHeightPx) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "已显示频道（${draftChannels.size}/${dailyDestinations.size}）· 长按拖动排序",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = muted,
                modifier = Modifier.padding(horizontal = SettingsCapsule.horizontal)
            )
            Column(
                Modifier.fillMaxWidth()
                    .settingsCapsule(panel)
                    .pointerInput(Unit) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { startOffset ->
                                val list = draftChannels
                                if (list.size <= 1) return@detectDragGesturesAfterLongPress
                                val step = measuredRowHeight.coerceAtLeast(1f)
                                val startIdx = (startOffset.y / step).toInt().coerceIn(0, list.lastIndex)
                                longPressFeedback()
                                draggingRoute = list[startIdx].route
                                dragOffsetY = 0f
                            },
                            onDragEnd = {
                                val committed = draftChannels
                                draggingRoute = null
                                dragOffsetY = 0f
                                if (committed != latestChannels) {
                                    latestUpdate(committed)
                                }
                            },
                            onDragCancel = {
                                draggingRoute = null
                                dragOffsetY = 0f
                                draftChannels = latestChannels
                            },
                            onDrag = { change, dragAmount ->
                                val activeRoute = draggingRoute ?: return@detectDragGesturesAfterLongPress
                                change.consume()
                                val currentList = draftChannels
                                val currentIndex = currentList.indexOfFirst { it.route == activeRoute }
                                if (currentIndex < 0) return@detectDragGesturesAfterLongPress
                                val step = measuredRowHeight.coerceAtLeast(1f)
                                var nextOffset = dragOffsetY + dragAmount.y
                                var targetIndex = currentIndex
                                while (nextOffset > step * .5f && targetIndex < currentList.lastIndex) {
                                    targetIndex++
                                    nextOffset -= step
                                }
                                while (nextOffset < -step * .5f && targetIndex > 0) {
                                    targetIndex--
                                    nextOffset += step
                                }
                                if (targetIndex != currentIndex) {
                                    tapFeedback()
                                    draftChannels = DailyChannelPolicy.move(currentList, currentIndex, targetIndex)
                                }
                                val maxUp = -targetIndex * step * .35f
                                val maxDown = (currentList.lastIndex - targetIndex) * step * .35f
                                dragOffsetY = nextOffset.coerceIn(minOf(-step * .55f, maxUp), maxOf(step * .55f, maxDown))
                            }
                        )
                    }
            ) {
                draftChannels.forEachIndexed { index, item ->
                    val isDragging = draggingRoute == item.route
                    val liftScale by animateFloatAsState(if (isDragging) 1.02f else 1f, label = "channel drag scale")
                    if (index > 0) SettingsCapsuleDivider()
                    Row(
                        Modifier.fillMaxWidth()
                            .zIndex(if (isDragging) 2f else 0f)
                            .onSizeChanged { if (it.height > 0) measuredRowHeight = it.height.toFloat() }
                            .graphicsLayer {
                                translationY = if (isDragging) dragOffsetY else 0f
                                scaleX = liftScale
                                scaleY = liftScale
                            }
                            .then(
                                if (isDragging) {
                                    Modifier
                                        .then(if (!dark) Modifier.campusShadow(CampusElevation.Content, 16.dp, strength = .85f) else Modifier)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(if (dark) CampusPalette.darkPopup else CampusPalette.lightCard)
                                } else Modifier
                            )
                            .settingsRowHeight()
                            .padding(horizontal = SettingsCapsule.horizontal, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        DragHandleGlyph(
                            tint = if (draftChannels.size > 1) (if (isDragging) ink else muted.copy(alpha = .75f)) else muted.copy(alpha = .28f)
                        )
                        Text(item.label, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = ink)
                        val canRemove = draftChannels.size > 1
                        Box(
                            Modifier.size(34.dp).clip(CircleShape)
                                .background(if (canRemove) CampusDanger.copy(alpha = if (dark) .2f else .12f) else Color.Transparent)
                                .campusClickable(enabled = canRemove && draggingRoute == null, role = Role.Button) {
                                    val next = DailyChannelPolicy.remove(draftChannels, item.route)
                                    draftChannels = next
                                    onUpdate(next)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Close,
                                "移除 ${item.label}",
                                tint = if (canRemove) CampusDanger else muted.copy(alpha = .28f),
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
            }
            CampusHintNote(
                "长按任意频道行并上下拖动，松手后确认排序；至少保留 1 个频道。",
                color = muted,
                modifier = Modifier.padding(horizontal = SettingsCapsule.horizontal)
            )
        }
        if (hidden.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "未添加频道",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = muted,
                    modifier = Modifier.padding(horizontal = SettingsCapsule.horizontal)
                )
                Column(Modifier.fillMaxWidth().settingsCapsule(panel)) {
                    hidden.forEachIndexed { index, item ->
                        if (index > 0) SettingsCapsuleDivider()
                        Row(
                            Modifier.fillMaxWidth()
                                .settingsRowHeight()
                                .campusClickable(enabled = draggingRoute == null, role = Role.Button) {
                                    val next = DailyChannelPolicy.add(draftChannels, item.route)
                                    draftChannels = next
                                    onUpdate(next)
                                }
                                .padding(horizontal = SettingsCapsule.horizontal, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(item.label, Modifier.weight(1f), fontSize = 16.sp, color = ink)
                            Box(
                                Modifier.size(32.dp).clip(CircleShape).background(CampusPalette.control(dark)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Add, "添加 ${item.label}", tint = ink, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun DailyChannelSheet(
    channels: List<DailyDestination>,
    onUpdate: (List<DailyDestination>) -> Unit,
    onDismiss: () -> Unit
) {
    val dark = LocalCampusDark.current
    val sheetBg = CampusPalette.background(dark)
    val panel = CampusPalette.panel(dark)
    val outline = CampusPalette.divider(dark)
    val ink = CampusPalette.ink(dark)
    val muted = CampusPalette.muted(dark)
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        sheetGesturesEnabled = false,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = sheetBg,
        contentColor = ink,
        tonalElevation = 0.dp,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        Column(
            Modifier.fillMaxWidth()
                .wrapContentHeight()
                .semantics { paneTitle = "管理日常频道" }
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(top = 18.dp, bottom = 22.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("日常频道", Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = ink)
                Box(
                    Modifier.size(32.dp).clip(CircleShape).background(CampusPalette.control(dark))
                        .campusClickable(role = Role.Button) {
                            scope.launch { state.hide(); if (!state.isVisible) onDismiss() }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Close, "关闭频道管理", tint = ink, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            DailyChannelManagerContent(channels, panel, outline, ink, muted, onUpdate)
        }
    }
}
