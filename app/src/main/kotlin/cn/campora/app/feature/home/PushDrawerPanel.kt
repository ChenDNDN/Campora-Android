package cn.campora.app.feature.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import cn.campora.app.data.AvatarLocalCache
import cn.campora.app.data.AvatarRingItem
import cn.campora.app.data.QqProfile
import cn.campora.app.design.*
import cn.campora.app.feature.account.AvatarWithRing
import cn.campora.app.school.CampusSchools

internal data class DrawerMenuItem(
    val key: String,
    val label: String,
    val icon: ImageVector,
    val badgeCount: Int = 0
)

/** Redesigned push drawer panel acting as the user's minimal personal space.
 *  Matches Campora's neutral light/OLED dark hierarchy with full-width capsule press highlights. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PushDrawerPanel(
    profile: QqProfile?,
    business: CampusBusinessContext,
    dark: Boolean,
    themeMode: String,
    hasUnreadNotices: Boolean = false,
    hasUnreadInbox: Boolean = false,
    onOpenProfile: () -> Unit,
    onOpenNotices: () -> Unit,
    onOpenInbox: () -> Unit,
    onOpenPersonalization: () -> Unit,
    onOpenHelpFeedback: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleTheme: () -> Unit,
    onResetThemeSystem: () -> Unit,
    modifier: Modifier = Modifier,
    activeRing: AvatarRingItem? = null,
    nameplateSlot: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val drawerBg = CampusPalette.background(dark)
    val divider = CampusPalette.divider(dark)

    val avatarSizePx = with(density) { 64.dp.roundToPx() }.coerceAtLeast(64)
    val avatarUrl = profile?.avatar?.takeIf { it.isNotBlank() }
    val localAvatarFile = remember(context, avatarUrl) {
        if (profile != null) AvatarLocalCache.cachedFileFor(context, avatarUrl) else null
    }
    val avatarData: Any? = localAvatarFile ?: avatarUrl
    val avatarModel = remember(context, avatarData, avatarSizePx) {
        avatarData?.let { data ->
            ImageRequest.Builder(context)
                .data(data)
                .size(avatarSizePx, avatarSizePx)
                .memoryCacheKey("campora-avatar:${avatarUrl ?: data}@$avatarSizePx")
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .build()
        }
    }

    val schoolLabel = remember(business.school.id, business.school.name, business.campus) {
        if (!CampusSchools.isSelected(business.school.id)) ""
        else {
            val campusLabel = business.school.campuses.firstOrNull { it.first == business.campus }?.second.orEmpty()
            listOf(business.school.name, campusLabel).filter { it.isNotBlank() }.joinToString(" · ")
        }
    }

    val appearanceIcon = SettingsGlyphs.appearance
    val quickEntries = remember(appearanceIcon, hasUnreadNotices, hasUnreadInbox) {
        listOf(
            DrawerMenuItem("notices", "通知", Icons.Outlined.Notifications, if (hasUnreadNotices) 1 else 0),
            DrawerMenuItem("inbox", "收件箱", Icons.Outlined.MailOutline, if (hasUnreadInbox) 1 else 0),
            DrawerMenuItem("personalization", "个性化", appearanceIcon)
        )
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(drawerBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 14.dp)
    ) {
        // Scrollable top + middle so small screens, landscape, and large fonts never clip the bottom bar.
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            // Top personal showcase with comfortable rounded press target
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 14.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .campusClickable(role = Role.Button, onClick = onOpenProfile)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AvatarWithRing(
                    size = 64.dp,
                    ring = activeRing,
                    dark = dark,
                    avatarModel = avatarModel,
                    contentDescription = "用户头像",
                    muted = muted,
                    placeholderIconSize = 28.dp,
                    strokeWidth = 2.5.dp,
                    ringGap = 2.5.dp
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = profile?.nickname?.ifBlank { "Campora 用户" } ?: "登录 / 注册",
                            fontSize = 20.sp,
                            lineHeight = 26.sp,
                            fontWeight = FontWeight.Bold,
                            color = ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        nameplateSlot?.invoke()
                    }
                    if (schoolLabel.isNotBlank()) {
                        Text(
                            text = schoolLabel,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                thickness = 0.5.dp,
                color = divider
            )

            // Middle quick actions with full-width capsule press highlight
            Column(
                modifier = Modifier.padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                quickEntries.forEach { entry ->
                    DrawerActionRow(
                        icon = entry.icon,
                        label = entry.label,
                        ink = ink,
                        badgeCount = entry.badgeCount,
                        onClick = {
                            when (entry.key) {
                                "notices" -> onOpenNotices()
                                "inbox" -> onOpenInbox()
                                "personalization" -> onOpenPersonalization()
                            }
                        }
                    )
                }
            }
        }

        // Bottom pinned actions separated by a hairline divider
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                thickness = 0.5.dp,
                color = divider
            )
            DrawerActionRow(
                icon = SettingsGlyphs.info,
                label = "帮助与反馈",
                ink = ink,
                onClick = onOpenHelpFeedback
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                DrawerActionRow(
                    icon = Icons.Outlined.Settings,
                    label = "设置",
                    ink = ink,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenSettings
                )
                val themeDesc = if (dark) "切换到浅色模式（长按跟随系统）" else "切换到深色模式（长按跟随系统）"
                // rememberCampusPressSource() already fires a single press haptic — do not fire twice.
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .combinedClickable(
                            interactionSource = rememberCampusPressSource(),
                            indication = androidx.compose.foundation.LocalIndication.current,
                            role = Role.Button,
                            onClick = onToggleTheme,
                            onLongClick = onResetThemeSystem
                        )
                        .semantics { contentDescription = themeDesc },
                    contentAlignment = Alignment.Center
                ) {
                    DrawerThemeIcon(
                        isDark = dark,
                        isSystem = themeMode == "system",
                        color = ink,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun DrawerActionRow(
    icon: ImageVector,
    label: String,
    ink: Color,
    modifier: Modifier = Modifier,
    badgeCount: Int = 0,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(50))
            .campusClickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(22.dp))
        Text(
            text = label,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (badgeCount > 0) {
            Box(
                Modifier.size(8.dp)
                    .clip(CircleShape)
                    .background(CampusPalette.danger(LocalCampusDark.current))
            )
        }
    }
}

@Composable
private fun DrawerThemeIcon(isDark: Boolean, isSystem: Boolean, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val u = size.minDimension / 24f
        val stroke = Stroke(width = 1.9f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        if (isSystem) {
            // Distinct half-filled contrast circle representing "Follow System"
            drawCircle(color, radius = 8.4f * u, center = Offset(12f * u, 12f * u), style = stroke)
            drawArc(
                color = color,
                startAngle = 90f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = Offset(3.6f * u, 3.6f * u),
                size = androidx.compose.ui.geometry.Size(16.8f * u, 16.8f * u)
            )
        } else if (isDark) {
            // Crescent moon
            val moon = Path().apply {
                moveTo(19.5f * u, 14.5f * u)
                cubicTo(14.5f * u, 16.5f * u, 9.5f * u, 11.5f * u, 11.5f * u, 4.5f * u)
                cubicTo(6.8f * u, 5.2f * u, 3.8f * u, 9.6f * u, 4.5f * u, 14.3f * u)
                cubicTo(5.2f * u, 19.0f * u, 9.6f * u, 21.8f * u, 14.3f * u, 20.8f * u)
                cubicTo(16.8f * u, 20.2f * u, 18.8f * u, 17.8f * u, 19.5f * u, 14.5f * u)
                close()
            }
            drawPath(moon, color, style = stroke)
        } else {
            // Minimal sun
            drawCircle(color, radius = 4.4f * u, center = Offset(12f * u, 12f * u), style = stroke)
            val dirs = listOf(0.0, 45.0, 90.0, 135.0, 180.0, 225.0, 270.0, 315.0)
            dirs.forEach { deg ->
                val rad = Math.toRadians(deg)
                val sx = (12f + kotlin.math.cos(rad).toFloat() * 7.6f) * u
                val sy = (12f + kotlin.math.sin(rad).toFloat() * 7.6f) * u
                val ex = (12f + kotlin.math.cos(rad).toFloat() * 9.8f) * u
                val ey = (12f + kotlin.math.sin(rad).toFloat() * 9.8f) * u
                drawLine(color, Offset(sx, sy), Offset(ex, ey), strokeWidth = 1.9f * u, cap = StrokeCap.Round)
            }
        }
    }
}
