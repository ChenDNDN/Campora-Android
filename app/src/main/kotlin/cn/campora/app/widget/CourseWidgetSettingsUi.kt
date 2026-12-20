package cn.campora.app.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.campora.app.CourseWidgetProvider
import cn.campora.app.design.*
import cn.campora.app.school.AccountCard

internal fun samplePreviewState(snapshot: CourseWidgetSnapshot, config: CourseWidgetConfig): CourseWidgetState {
    val real = CourseWidgetLogic.evaluate(snapshot, config, System.currentTimeMillis())
    if (snapshot.connected) return real
    val now = System.currentTimeMillis()
    val start = now + 25L * 60_000L
    val end = start + 95L * 60_000L
    val prev = CourseWidgetLesson("prev", "大学英语", "S201", now - 110L * 60_000L, now - 15L * 60_000L)
    val next = CourseWidgetLesson("sample", "线性代数与几何", "教学楼 S203", start, end)
    return CourseWidgetLogic.evaluate(
        CourseWidgetSnapshot(connected = true, lessons = listOf(prev, next)),
        config,
        now
    )
}

@Composable
internal fun CourseWidgetPreviewCard(
    state: CourseWidgetState,
    config: CourseWidgetConfig,
    compact: Boolean,
    darkWallpaper: Boolean,
    modifier: Modifier = Modifier
) {
    val systemDark = LocalCampusDark.current
    val darkSurface = when (config.theme) {
        CourseWidgetTheme.SYSTEM -> systemDark
        CourseWidgetTheme.LIGHT -> false
        CourseWidgetTheme.DARK -> true
    }
    val lightInk = when (config.textTone) {
        CourseWidgetTextTone.AUTO -> darkSurface
        CourseWidgetTextTone.LIGHT -> true
        CourseWidgetTextTone.DARK -> false
    }
    val bgAlpha = config.opacityPercent.coerceIn(0, 100) / 100f
    val bgColor = (if (darkSurface) Color(0xFF1C1C1E) else Color.White).copy(alpha = bgAlpha)
    val ink = if (lightInk) Color(0xFFF5F5F7) else Color(0xFF1C1C1E)
    val muted = if (lightInk) Color(0xFFA8A8B0) else Color(0xFF6E6E73)
    val success = if (lightInk) Color(0xFF52D18A) else Color(0xFF1F8E56)
    val warning = if (lightInk) Color(0xFFFFB340) else Color(0xFFC96A00)
    val accent = when (state.badgeAccent) {
        CourseWidgetAccent.SUCCESS -> success
        CourseWidgetAccent.WARNING -> warning
        CourseWidgetAccent.NEUTRAL -> muted
    }
    val backdrop = if (darkWallpaper) {
        Brush.linearGradient(listOf(Color(0xFF132421), Color(0xFF1F2D3A), Color(0xFF14171D)))
    } else {
        Brush.linearGradient(listOf(Color(0xFFDDEAE5), Color(0xFFE6E9F2), Color(0xFFF2ECE4)))
    }
    val statusText = when {
        state.chronometerTargetMs != null -> {
            val mins = ((state.chronometerTargetMs - System.currentTimeMillis()).coerceAtLeast(0L) + 59_999L) / 60_000L
            val formatted = if (mins >= 60L) "${mins / 60L}:${"%02d".format(mins % 60L)}:00" else "%02d:00".format(mins)
            "${state.countdownPrefix} $formatted"
        }
        else -> state.staticStatusText
    }

    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(backdrop)
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .then(if (compact) Modifier.width(156.dp).height(156.dp) else Modifier.fillMaxWidth().height(132.dp))
                .clip(RoundedCornerShape(24.dp))
                .background(bgColor)
                .padding(horizontal = if (compact) 16.dp else 18.dp, vertical = 16.dp)
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        state.badgeLabel,
                        fontSize = if (compact) 12.sp else 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (state.badgeAccent == CourseWidgetAccent.NEUTRAL) muted else accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (!compact && statusText.isNotBlank()) {
                        Text(
                            statusText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (state.chronometerTargetMs != null) accent else muted,
                            maxLines = 1
                        )
                    }
                }
                Box(
                    Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp),
                    contentAlignment = if (compact) Alignment.TopStart else Alignment.CenterStart
                ) {
                    Text(
                        state.title,
                        fontSize = if (compact) 17.sp else 21.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = if (compact) 22.sp else 26.sp
                    )
                }
                if (compact) {
                    if (statusText.isNotBlank()) {
                        Text(
                            statusText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (state.chronometerTargetMs != null) accent else muted,
                            maxLines = 1
                        )
                        Spacer(Modifier.height(3.dp))
                    }
                    Text(state.timeText, fontSize = 12.sp, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (state.roomText.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            if (state.roomChanged) "换 · ${state.roomText}" else state.roomText,
                            fontSize = 12.sp,
                            color = if (state.roomChanged) warning else muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            SettingsGlyphs.clock,
                            contentDescription = null,
                            tint = muted,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(state.timeText, fontSize = 13.sp, color = muted, maxLines = 1)
                        if (state.roomText.isNotBlank()) {
                            Spacer(Modifier.width(14.dp))
                            if (state.roomChanged) {
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(warning.copy(alpha = if (lightInk) 0.22f else 0.14f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        "换教室 · ${state.roomText}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = warning,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else {
                                Icon(
                                    SettingsGlyphs.location,
                                    contentDescription = null,
                                    tint = muted,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    state.roomText,
                                    fontSize = 13.sp,
                                    color = muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                if (state.showProgress) {
                    Spacer(Modifier.height(if (compact) 8.dp else 10.dp))
                    val track = if (lightInk) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f)
                    val fraction = state.progressPercent.coerceIn(0, 100) / 100f
                    Canvas(Modifier.fillMaxWidth().height(3.5.dp)) {
                        val r = CornerRadius(size.height / 2f, size.height / 2f)
                        drawRoundRect(color = track, cornerRadius = r)
                        if (fraction > 0f) {
                            drawRoundRect(
                                color = success,
                                topLeft = Offset.Zero,
                                size = Size(size.width * fraction, size.height),
                                cornerRadius = r
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CourseWidgetConfigContent(
    config: CourseWidgetConfig,
    snapshot: CourseWidgetSnapshot,
    panel: Color,
    outline: Color,
    ink: Color,
    muted: Color,
    onChange: (CourseWidgetConfig) -> Unit,
    primaryActionLabel: String? = null,
    onPrimaryAction: (() -> Unit)? = null
) {
    var compactPreview by remember { mutableStateOf(false) }
    var darkWallpaper by remember { mutableStateOf(config.theme == CourseWidgetTheme.DARK) }
    val previewState = remember(snapshot, config) { samplePreviewState(snapshot, config) }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        CourseWidgetPreviewCard(previewState, config, compact = compactPreview, darkWallpaper = darkWallpaper)
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f)) {
                CampusSegmentedControl(
                    options = listOf("wide" to "4×2", "compact" to "2×2"),
                    selectedOption = if (compactPreview) "compact" else "wide",
                    onSelect = { compactPreview = it == "compact" }
                )
            }
            Box(Modifier.weight(1f)) {
                CampusSegmentedControl(
                    options = listOf("light" to "浅壁纸", "dark" to "深壁纸"),
                    selectedOption = if (darkWallpaper) "dark" else "light",
                    onSelect = { darkWallpaper = it == "dark" }
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("外观", style = CampusTypography.caption, color = muted, modifier = Modifier.padding(horizontal = 6.dp))
            AccountCard(panel, outline) {
                Column(Modifier.fillMaxWidth().padding(horizontal = SettingsCapsule.horizontal, vertical = 14.dp)) {
                    Text("主题", style = CampusTypography.listTitle, color = ink)
                    Spacer(Modifier.height(10.dp))
                    CampusSegmentedControl(
                        options = CourseWidgetTheme.entries.map { it.id to it.label },
                        selectedOption = config.theme.id,
                        onSelect = { onChange(config.copy(theme = CourseWidgetTheme.fromId(it))) }
                    )
                }
                SettingsCapsuleDivider()
                Column(Modifier.fillMaxWidth().padding(horizontal = SettingsCapsule.horizontal, vertical = 12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("背景透明度", style = CampusTypography.listTitle, color = ink, modifier = Modifier.weight(1f))
                        Text("${config.opacityPercent}%", style = CampusTypography.secondaryBody, color = muted)
                    }
                    Slider(
                        value = config.opacityPercent.toFloat(),
                        onValueChange = { onChange(config.copy(opacityPercent = it.toInt().coerceIn(0, 100))) },
                        valueRange = 0f..100f,
                        colors = SliderDefaults.colors(
                            thumbColor = ink,
                            activeTrackColor = ink,
                            inactiveTrackColor = ink.copy(alpha = 0.16f)
                        )
                    )
                }
                SettingsCapsuleDivider()
                Column(Modifier.fillMaxWidth().padding(horizontal = SettingsCapsule.horizontal, vertical = 14.dp)) {
                    Text("文字颜色", style = CampusTypography.listTitle, color = ink)
                    Spacer(Modifier.height(10.dp))
                    CampusSegmentedControl(
                        options = CourseWidgetTextTone.entries.map { it.id to it.label },
                        selectedOption = config.textTone.id,
                        onSelect = { onChange(config.copy(textTone = CourseWidgetTextTone.fromId(it))) }
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("内容", style = CampusTypography.caption, color = muted, modifier = Modifier.padding(horizontal = 6.dp))
            AccountCard(panel, outline) {
                WidgetToggleRow("课程进度条", config.showProgress, ink) {
                    onChange(config.copy(showProgress = it))
                }
                SettingsCapsuleDivider()
                WidgetToggleRow("课程倒计时", config.showCountdown, ink) {
                    onChange(config.copy(showCountdown = it))
                }
                SettingsCapsuleDivider()
                WidgetToggleRow("明日第一节课", config.showTomorrow, ink) {
                    onChange(config.copy(showTomorrow = it))
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("隐私", style = CampusTypography.caption, color = muted, modifier = Modifier.padding(horizontal = 6.dp))
            AccountCard(panel, outline) {
                WidgetToggleRow("隐藏课程名称", config.hideCourseName, ink) {
                    onChange(config.copy(hideCourseName = it))
                }
                SettingsCapsuleDivider()
                WidgetToggleRow("隐藏教室位置", config.hideRoom, ink) {
                    onChange(config.copy(hideRoom = it))
                }
            }
        }

        if (!snapshot.connected) {
            CampusHintNote("当前未连接教务，上方展示为示例课表预览。连接教务后自动显示真实课程。", color = muted)
        }

        if (primaryActionLabel != null && onPrimaryAction != null) {
            CampusButton(text = primaryActionLabel, onClick = onPrimaryAction)
        }
    }
}

@Composable
private fun WidgetToggleRow(title: String, checked: Boolean, ink: Color, onToggle: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .settingsRowHeight()
            .toggleable(
                value = checked,
                role = Role.Switch,
                interactionSource = rememberCampusPressSource(),
                indication = LocalIndication.current,
                onValueChange = onToggle
            )
            .padding(horizontal = SettingsCapsule.horizontal, vertical = SettingsCapsule.vertical),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, Modifier.weight(1f), style = CampusTypography.listTitle, color = ink)
        CampusToggle(checked)
    }
}

@Composable
internal fun CourseWidgetSettingsList(
    panel: Color,
    outline: Color,
    ink: Color,
    muted: Color,
    onEditInstance: (Int?) -> Unit,
    onMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var revision by remember { mutableIntStateOf(0) }
    val snapshot = remember(revision) { CourseWidgetStore.readSnapshot(context) }
    val ids = remember(revision) { CourseWidgetEngine.installedIds(context).toList() }
    val defaultConfig = remember(revision) { CourseWidgetStore.readDefaultConfig(context) }
    val previewState = remember(snapshot, defaultConfig) { samplePreviewState(snapshot, defaultConfig) }
    val manager = remember(context) { AppWidgetManager.getInstance(context) }
    val canPin = remember(manager) { manager.isRequestPinAppWidgetSupported }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        CourseWidgetPreviewCard(
            state = previewState,
            config = defaultConfig,
            compact = false,
            darkWallpaper = LocalCampusDark.current
        )
        CampusButton(
            text = "添加到桌面",
            onClick = {
                val vendor = WidgetVendorCompat.detect()
                if (canPin) {
                    val ok = runCatching {
                        manager.requestPinAppWidget(
                            ComponentName(context, CourseWidgetProvider::class.java),
                            null,
                            null
                        )
                    }.getOrDefault(false)
                    if (ok) revision++
                    onMessage(WidgetVendorCompat.pinResultHint(vendor, requested = ok, supported = true))
                } else {
                    onMessage(WidgetVendorCompat.pinResultHint(vendor, requested = false, supported = false))
                }
            }
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("配置", style = CampusTypography.caption, color = muted, modifier = Modifier.padding(horizontal = 6.dp))
            AccountCard(panel, outline) {
                Row(
                    Modifier.fillMaxWidth()
                        .settingsRowHeight()
                        .campusClickable { onEditInstance(null) }
                        .padding(horizontal = SettingsCapsule.horizontal, vertical = SettingsCapsule.vertical),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("默认样式", Modifier.weight(1f), style = CampusTypography.listTitle, color = ink)
                    Text("${defaultConfig.theme.label} · ${defaultConfig.opacityPercent}%", style = CampusTypography.secondaryBody, color = muted)
                    Spacer(Modifier.width(7.dp))
                    Icon(Icons.Default.KeyboardArrowRight, "进入", tint = muted, modifier = Modifier.size(20.dp))
                }
                ids.forEach { id ->
                    SettingsCapsuleDivider()
                    val cfg = CourseWidgetStore.readConfig(context, id)
                    Row(
                        Modifier.fillMaxWidth()
                            .settingsRowHeight()
                            .campusClickable { onEditInstance(id) }
                            .padding(horizontal = SettingsCapsule.horizontal, vertical = SettingsCapsule.vertical),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("课程动态 #$id", Modifier.weight(1f), style = CampusTypography.listTitle, color = ink)
                        Text("${cfg.theme.label} · ${cfg.opacityPercent}%", style = CampusTypography.secondaryBody, color = muted)
                        Spacer(Modifier.width(7.dp))
                        Icon(Icons.Default.KeyboardArrowRight, "进入", tint = muted, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }

        CampusHintNote(
            "桌面组件运行于系统桌面，使用原生倒计时且仅在课程开始、结束、跨天或数据同步时刷新。也可以长按桌面上的组件直接修改单实例样式。",
            color = muted,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
    }
}
