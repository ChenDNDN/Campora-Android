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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import cn.campora.app.data.AvatarLocalCache
import cn.campora.app.data.QqProfile
import cn.campora.app.design.*
import cn.campora.app.school.CampusSchools

internal data class DrawerMenuItem(
    val key: String,
    val label: String,
    val icon: ImageVector,
    val badgeCount: Int = 0
)

/** Redesigned push drawer panel acting as the user's minimal personal space.
 *  Reserves clean extension slots for avatar ring (轮廓), nameplate (铭牌), and message badges. */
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
    ringOverlay: (@Composable BoxScope.() -> Unit)? = null,
    nameplateSlot: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val surface = MaterialTheme.colorScheme.surface
    val controlBg = CampusPalette.control(dark)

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

    // Data-driven quick entries.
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
            .background(surface)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 14.dp)
    ) {
        // Scrollable top + middle so small screens, landscape, and large fonts never clip the bottom bar.
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            // Top personal showcase (cardless, no background/border/shadow)
            Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 26.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .campusClickable(role = Role.Button, onClick = onOpenProfile)
                        .padding(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.fillMaxSize()
                                .clip(CircleShape)
                                .background(controlBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(SettingsGlyphs.account, null, tint = muted, modifier = Modifier.size(32.dp))
                            if (avatarModel != null) {
                                AsyncImage(
                                    model = avatarModel,
                                    contentDescription = "用户头像",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            }
                        }
                        // Reserved extension slot for future Avatar Ring (轮廓).
                        ringOverlay?.invoke(this)
                    }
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
                            // Reserved extension slot for future Nameplate (铭牌).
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
            }

            // Middle quick actions (24dp icon, 52dp row height, no card, no chevron, no extra dividers)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                quickEntries.forEach { entry ->
                    DrawerActionRow(
                        icon = entry.icon,
                        label = entry.label,
                        ink = ink,
                        muted = muted,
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

        // Bottom pinned actions (do not scroll with middle content)
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            DrawerActionRow(
                icon = SettingsGlyphs.info,
                label = "帮助与反馈",
                ink = ink,
                muted = muted,
                onClick = onOpenHelpFeedback
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DrawerActionRow(
                    icon = Icons.Outlined.Settings,
                    label = "设置",
                    ink = ink,
                    muted = muted,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenSettings
                )
                Spacer(Modifier.width(8.dp))
                val themeDesc = if (dark) "切换到浅色模式（长按跟随系统）" else "切换到深色模式（长按跟随系统）"
                // rememberCampusPressSource() already fires a single press haptic — do not fire twice.
                Box(
                    modifier = Modifier
                        .size(44.dp)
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
    muted: Color,
    modifier: Modifier = Modifier,
    badgeCount: Int = 0,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .campusClickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(24.dp))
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
