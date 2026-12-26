package cn.campora.app.feature.account

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import cn.campora.app.data.*
import cn.campora.app.design.*
import cn.campora.app.school.*

@Composable
private fun rememberProfileAvatarModel(profile: QqProfile?, sizeDp: Int): Any? {
    val context = LocalContext.current
    val avatarSizePx = with(LocalDensity.current) { sizeDp.dp.roundToPx() }.coerceAtLeast(sizeDp)
    val avatarUrl = profile?.avatar?.takeIf { it.isNotBlank() }
    val localAvatarFile = remember(context, avatarUrl) {
        if (profile != null) AvatarLocalCache.cachedFileFor(context, avatarUrl) else null
    }
    val avatarData: Any? = localAvatarFile ?: avatarUrl
    return remember(context, avatarData, avatarSizePx) {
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
}

/** Profile overview page (编辑资料): shows avatar with detached ring, basic info, and entries for ring/nameplate subpages. */
@Composable
internal fun CampusEditProfilePage(
    repo: QqAccountRepository,
    panel: Color,
    outline: Color,
    ink: Color,
    muted: Color,
    onOpenRing: () -> Unit,
    onOpenNameplate: () -> Unit
) {
    val state by repo.state.collectAsStateWithLifecycle()
    val rawCosmetics by repo.cosmetics.collectAsStateWithLifecycle()
    val activeKey = state.profile?.accountUid?.takeIf { it.isNotBlank() }
        ?: state.cloudUserId?.takeIf { it > 0L }?.toString()
    val cosmetics = rawCosmetics.forAccount(activeKey)
    val dark = LocalCampusDark.current
    val divider = CampusPalette.divider(dark)
    val profile = state.profile

    LaunchedEffect(activeKey) {
        if (profile != null) repo.refreshCosmetics()
    }

    if (profile == null) {
        Column(
            Modifier.fillMaxWidth().padding(top = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("请先登录 Campora 账户", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = ink)
            Text("登录后即可查看账户资料。", fontSize = 14.sp, color = muted)
        }
        return
    }

    val avatarModel = rememberProfileAvatarModel(profile, sizeDp = 96)

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        // Centered avatar preview with detached outer ring (轮廓)
        Box(
            Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            AvatarWithRing(
                size = 96.dp,
                ring = cosmetics.activeRing,
                dark = dark,
                avatarModel = avatarModel,
                contentDescription = "当前头像",
                muted = muted,
                placeholderIconSize = 40.dp,
                strokeWidth = 3.dp,
                ringGap = 3.5.dp
            )
        }

        // Section: Basic Info (with live nameplate preview)
        AccountSectionGroup("个人资料", muted) {
            AccountCard(panel, outline) {
                Row(
                    Modifier.fillMaxWidth().settingsRowHeight()
                        .padding(horizontal = SettingsCapsule.horizontal, vertical = SettingsCapsule.vertical),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("昵称", Modifier.weight(1f), fontSize = 16.sp, color = ink)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            profile.nickname.ifBlank { "Campora 用户" },
                            fontSize = 15.sp,
                            color = muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        NameplateChip(cosmetics.activeNameplate, dark = dark)
                    }
                }
                if (state.accountUid.isNotBlank()) {
                    HorizontalDivider(Modifier.padding(horizontal = SettingsCapsule.horizontal), thickness = .5.dp, color = divider)
                    AccountInfoRow("Campora ID", state.accountUid, ink, muted)
                }
            }
        }

        // Section: Cosmetics navigation entries (open dedicated subpages)
        AccountSectionGroup("装扮", muted) {
            AccountCard(panel, outline) {
                CosmeticEntryRow(
                    label = "轮廓",
                    value = cosmetics.activeRing?.name ?: "默认",
                    ink = ink,
                    muted = muted,
                    preview = {
                        Box(Modifier.size(20.dp)) {
                            AvatarRingOverlay(
                                ring = cosmetics.activeRing,
                                dark = dark,
                                strokeWidth = 2.2.dp,
                                showDefaultWhite = true
                            )
                        }
                    },
                    onClick = onOpenRing
                )
                HorizontalDivider(
                    Modifier.padding(horizontal = SettingsCapsule.horizontal),
                    thickness = .5.dp,
                    color = divider
                )
                CosmeticEntryRow(
                    label = "铭牌",
                    value = if (cosmetics.activeNameplate != null) "" else "未佩戴",
                    ink = ink,
                    muted = muted,
                    preview = cosmetics.activeNameplate?.let { plate ->
                        { NameplateChip(plate, dark = dark) }
                    },
                    onClick = onOpenNameplate
                )
            }
        }
    }
}

/** Dedicated subpage for choosing an avatar ring (轮廓) with live avatar preview. */
@Composable
internal fun AvatarRingPickerPage(
    repo: QqAccountRepository,
    panel: Color,
    outline: Color,
    ink: Color,
    muted: Color
) {
    val state by repo.state.collectAsStateWithLifecycle()
    val rawCosmetics by repo.cosmetics.collectAsStateWithLifecycle()
    val activeKey = state.profile?.accountUid?.takeIf { it.isNotBlank() }
        ?: state.cloudUserId?.takeIf { it > 0L }?.toString()
    val cosmetics = rawCosmetics.forAccount(activeKey)
    val dark = LocalCampusDark.current
    val divider = CampusPalette.divider(dark)
    val profile = state.profile
    val busy = state.cloudBusy

    LaunchedEffect(activeKey) {
        if (profile != null) repo.refreshCosmetics()
    }

    if (profile == null) {
        Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
            Text("请先登录 Campora 账户", fontSize = 14.sp, color = muted)
        }
        return
    }

    val avatarModel = rememberProfileAvatarModel(profile, sizeDp = 96)
    var previewLockedRingId by remember(activeKey) { mutableStateOf<String?>(null) }
    val previewLockedRing = previewLockedRingId?.let { id ->
        cosmetics.lockedRings.firstOrNull { it.id == id }
    }
    LaunchedEffect(previewLockedRingId, cosmetics.lockedRings) {
        if (previewLockedRingId != null && cosmetics.lockedRings.none { it.id == previewLockedRingId }) {
            previewLockedRingId = null
        }
    }
    val displayedRing = previewLockedRing ?: cosmetics.activeRing

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        // Live preview card
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(panel)
                .border(if (dark) 0.5.dp else 0.dp, outline, RoundedCornerShape(20.dp))
                .padding(vertical = 24.dp, horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AvatarWithRing(
                size = 96.dp,
                ring = displayedRing,
                dark = dark,
                avatarModel = avatarModel,
                contentDescription = "轮廓预览",
                muted = muted,
                placeholderIconSize = 40.dp,
                strokeWidth = 3.dp,
                ringGap = 3.5.dp
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = previewLockedRing?.name ?: cosmetics.activeRing?.name ?: "默认轮廓",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = ink
                )
                if (previewLockedRing != null) {
                    Text(
                        text = "未解锁 · 仅预览",
                        fontSize = 12.sp,
                        color = muted
                    )
                }
            }
        }

        AccountSectionGroup("可用轮廓", muted) {
            AccountCard(panel, outline) {
                CosmeticOptionRow(
                    label = "不佩戴（默认）",
                    selected = previewLockedRing == null && cosmetics.activeRingId == null,
                    ink = ink,
                    muted = muted,
                    enabled = !busy,
                    preview = {
                        Box(Modifier.size(22.dp)) {
                            AvatarRingOverlay(
                                ring = null,
                                dark = dark,
                                strokeWidth = 2.4.dp,
                                showDefaultWhite = true
                            )
                        }
                    },
                    onClick = {
                        previewLockedRingId = null
                        repo.equipCosmetics(null, cosmetics.activeNameplateId)
                    }
                )
                if (cosmetics.rings.isEmpty()) {
                    HorizontalDivider(Modifier.padding(horizontal = SettingsCapsule.horizontal), thickness = .5.dp, color = divider)
                    Text(
                        "暂无更多可用轮廓，领取后将在此处显示",
                        fontSize = 13.sp,
                        color = muted,
                        modifier = Modifier.padding(horizontal = SettingsCapsule.horizontal, vertical = 14.dp)
                    )
                } else {
                    cosmetics.rings.forEach { ring ->
                        HorizontalDivider(Modifier.padding(horizontal = SettingsCapsule.horizontal), thickness = .5.dp, color = divider)
                        CosmeticOptionRow(
                            label = ring.name,
                            selected = previewLockedRing == null && cosmetics.activeRingId == ring.id,
                            ink = ink,
                            muted = muted,
                            enabled = !busy,
                            preview = {
                                Box(Modifier.size(22.dp)) {
                                    AvatarRingOverlay(ring, dark = dark, strokeWidth = 2.4.dp)
                                }
                            },
                            onClick = {
                                previewLockedRingId = null
                                repo.equipCosmetics(ring.id, cosmetics.activeNameplateId)
                            }
                        )
                    }
                }
            }
        }

        if (cosmetics.lockedRings.isNotEmpty()) {
            AccountSectionGroup("未解锁", muted) {
                AccountCard(panel, outline) {
                    cosmetics.lockedRings.forEachIndexed { index, ring ->
                        if (index > 0) {
                            HorizontalDivider(Modifier.padding(horizontal = SettingsCapsule.horizontal), thickness = .5.dp, color = divider)
                        }
                        LockedCosmeticOptionRow(
                            label = ring.name,
                            previewing = previewLockedRingId == ring.id,
                            ink = ink,
                            muted = muted,
                            preview = {
                                Box(Modifier.size(22.dp)) {
                                    AvatarRingOverlay(ring, dark = dark, strokeWidth = 2.4.dp)
                                }
                            },
                            onClick = {
                                previewLockedRingId = if (previewLockedRingId == ring.id) null else ring.id
                            }
                        )
                    }
                }
            }
        }
    }
}

/** Dedicated subpage for choosing a nameplate (铭牌) with live nickname preview. */
@Composable
internal fun NameplatePickerPage(
    repo: QqAccountRepository,
    panel: Color,
    outline: Color,
    ink: Color,
    muted: Color
) {
    val state by repo.state.collectAsStateWithLifecycle()
    val rawCosmetics by repo.cosmetics.collectAsStateWithLifecycle()
    val activeKey = state.profile?.accountUid?.takeIf { it.isNotBlank() }
        ?: state.cloudUserId?.takeIf { it > 0L }?.toString()
    val cosmetics = rawCosmetics.forAccount(activeKey)
    val dark = LocalCampusDark.current
    val divider = CampusPalette.divider(dark)
    val profile = state.profile
    val busy = state.cloudBusy

    LaunchedEffect(activeKey) {
        if (profile != null) repo.refreshCosmetics()
    }

    if (profile == null) {
        Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
            Text("请先登录 Campora 账户", fontSize = 14.sp, color = muted)
        }
        return
    }

    val avatarModel = rememberProfileAvatarModel(profile, sizeDp = 52)
    var previewLockedPlateId by remember(activeKey) { mutableStateOf<String?>(null) }
    val previewLockedPlate = previewLockedPlateId?.let { id ->
        cosmetics.lockedNameplates.firstOrNull { it.id == id }
    }
    LaunchedEffect(previewLockedPlateId, cosmetics.lockedNameplates) {
        if (previewLockedPlateId != null && cosmetics.lockedNameplates.none { it.id == previewLockedPlateId }) {
            previewLockedPlateId = null
        }
    }
    val displayedPlate = previewLockedPlate ?: cosmetics.activeNameplate

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        // Live preview card
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(panel)
                .border(if (dark) 0.5.dp else 0.dp, outline, RoundedCornerShape(20.dp))
                .padding(horizontal = 18.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            AvatarWithRing(
                size = 52.dp,
                ring = cosmetics.activeRing,
                dark = dark,
                avatarModel = avatarModel,
                contentDescription = "头像预览",
                muted = muted,
                placeholderIconSize = 24.dp,
                strokeWidth = 2.2.dp,
                ringGap = 2.dp
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = profile.nickname.ifBlank { "Campora 用户" },
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    NameplateChip(displayedPlate, dark = dark)
                }
                Text(
                    text = if (previewLockedPlate != null) {
                        "${previewLockedPlate.name} · 未解锁（仅预览）"
                    } else {
                        cosmetics.activeNameplate?.name ?: "当前未佩戴铭牌"
                    },
                    fontSize = 13.sp,
                    color = muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        AccountSectionGroup("可用铭牌", muted) {
            AccountCard(panel, outline) {
                CosmeticOptionRow(
                    label = "不佩戴",
                    selected = previewLockedPlate == null && cosmetics.activeNameplateId == null,
                    ink = ink,
                    muted = muted,
                    enabled = !busy,
                    preview = null,
                    onClick = {
                        previewLockedPlateId = null
                        repo.equipCosmetics(cosmetics.activeRingId, null)
                    }
                )
                if (cosmetics.nameplates.isEmpty()) {
                    HorizontalDivider(Modifier.padding(horizontal = SettingsCapsule.horizontal), thickness = .5.dp, color = divider)
                    Text(
                        "暂无可用铭牌，领取后将在此处显示",
                        fontSize = 13.sp,
                        color = muted,
                        modifier = Modifier.padding(horizontal = SettingsCapsule.horizontal, vertical = 14.dp)
                    )
                } else {
                    cosmetics.nameplates.forEach { plate ->
                        HorizontalDivider(Modifier.padding(horizontal = SettingsCapsule.horizontal), thickness = .5.dp, color = divider)
                        CosmeticOptionRow(
                            label = plate.name,
                            selected = previewLockedPlate == null && cosmetics.activeNameplateId == plate.id,
                            ink = ink,
                            muted = muted,
                            enabled = !busy,
                            preview = { NameplateChip(plate, dark = dark) },
                            onClick = {
                                previewLockedPlateId = null
                                repo.equipCosmetics(cosmetics.activeRingId, plate.id)
                            }
                        )
                    }
                }
            }
        }

        if (cosmetics.lockedNameplates.isNotEmpty()) {
            AccountSectionGroup("未解锁", muted) {
                AccountCard(panel, outline) {
                    cosmetics.lockedNameplates.forEachIndexed { index, plate ->
                        if (index > 0) {
                            HorizontalDivider(Modifier.padding(horizontal = SettingsCapsule.horizontal), thickness = .5.dp, color = divider)
                        }
                        LockedCosmeticOptionRow(
                            label = plate.name,
                            previewing = previewLockedPlateId == plate.id,
                            ink = ink,
                            muted = muted,
                            preview = { NameplateChip(plate, dark = dark) },
                            onClick = {
                                previewLockedPlateId = if (previewLockedPlateId == plate.id) null else plate.id
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CosmeticEntryRow(
    label: String,
    value: String,
    ink: Color,
    muted: Color,
    preview: (@Composable () -> Unit)?,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().settingsRowHeight()
            .campusClickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = SettingsCapsule.horizontal, vertical = SettingsCapsule.vertical),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(label, Modifier.weight(1f), fontSize = 16.sp, color = ink)
        if (preview != null) preview()
        if (value.isNotBlank()) {
            Text(
                text = value,
                fontSize = 14.sp,
                color = muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = muted.copy(alpha = 0.65f),
            modifier = Modifier.size(CampusSpacing.listChevronSize)
        )
    }
}

@Composable
private fun CosmeticOptionRow(
    label: String,
    selected: Boolean,
    ink: Color,
    muted: Color,
    enabled: Boolean,
    preview: (@Composable () -> Unit)?,
    onClick: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        Modifier.fillMaxWidth().settingsRowHeight()
            .campusClickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = SettingsCapsule.horizontal, vertical = SettingsCapsule.vertical),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (preview != null) preview()
        Text(label, Modifier.weight(1f), fontSize = 16.sp, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (selected) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = "已选中",
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun LockedCosmeticOptionRow(
    label: String,
    previewing: Boolean,
    ink: Color,
    muted: Color,
    preview: (@Composable () -> Unit)?,
    onClick: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        Modifier.fillMaxWidth().settingsRowHeight()
            .campusClickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = SettingsCapsule.horizontal, vertical = SettingsCapsule.vertical),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (preview != null) preview()
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            fontSize = 16.sp,
            color = if (previewing) ink else ink.copy(alpha = 0.72f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (previewing) {
            Text(
                text = "预览中",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = accent
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = "未解锁",
                    tint = muted.copy(alpha = 0.78f),
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "未解锁",
                    fontSize = 13.sp,
                    color = muted
                )
            }
        }
    }
}
