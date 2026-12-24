package cn.campora.app.feature.account

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import cn.campora.app.data.*
import cn.campora.app.design.*
import cn.campora.app.school.*

/** Read-only profile page (编辑资料): displays current avatar, nickname, and Campora ID without editing actions. */
@Composable internal fun CampusEditProfilePage(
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
    val context = LocalContext.current
    val dark = LocalCampusDark.current
    val divider = CampusPalette.divider(dark)
    val badgeBg = CampusPalette.control(dark)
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

    val avatarSizePx = with(androidx.compose.ui.platform.LocalDensity.current) { 96.dp.roundToPx() }.coerceAtLeast(96)
    val avatarUrl = profile.avatar?.takeIf { it.isNotBlank() }
    val localAvatarFile = remember(context, avatarUrl) {
        AvatarLocalCache.cachedFileFor(context, avatarUrl)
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

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        // Centered avatar preview with equipped ring (轮廓)
        Box(
            Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.fillMaxSize()
                        .clip(CircleShape)
                        .background(badgeBg)
                        .border(.5.dp, divider, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(SettingsGlyphs.account, null, tint = muted, modifier = Modifier.size(44.dp))
                    if (avatarModel != null) {
                        AsyncImage(
                            model = avatarModel,
                            contentDescription = "当前头像",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }
                }
                AvatarRingOverlay(cosmetics.activeRing, dark = dark, strokeWidth = 3.dp)
            }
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
                        Text(profile.nickname.ifBlank { "Campora 用户" }, fontSize = 15.sp, color = muted)
                        NameplateChip(cosmetics.activeNameplate, dark = dark)
                    }
                }
                if (state.accountUid.isNotBlank()) {
                    HorizontalDivider(Modifier.padding(horizontal = SettingsCapsule.horizontal), thickness = .5.dp, color = divider)
                    AccountInfoRow("Campora ID", state.accountUid, ink, muted)
                }
            }
        }

        // Section: Avatar Ring (轮廓) picker — always shown so users always have an entry point
        AccountSectionGroup("轮廓", muted) {
            AccountCard(panel, outline) {
                val busy = state.cloudBusy
                CosmeticOptionRow(
                    label = "不佩戴",
                    selected = cosmetics.activeRingId == null,
                    ink = ink,
                    muted = muted,
                    enabled = !busy,
                    preview = null,
                    onClick = { repo.equipCosmetics(null, cosmetics.activeNameplateId) }
                )
                if (cosmetics.rings.isEmpty()) {
                    HorizontalDivider(Modifier.padding(horizontal = SettingsCapsule.horizontal), thickness = .5.dp, color = divider)
                    Text(
                        "暂无可用轮廓，领取后将在此处显示",
                        fontSize = 13.sp,
                        color = muted,
                        modifier = Modifier.padding(horizontal = SettingsCapsule.horizontal, vertical = 12.dp)
                    )
                } else {
                    cosmetics.rings.forEach { ring ->
                        HorizontalDivider(Modifier.padding(horizontal = SettingsCapsule.horizontal), thickness = .5.dp, color = divider)
                        CosmeticOptionRow(
                            label = ring.name,
                            selected = cosmetics.activeRingId == ring.id,
                            ink = ink,
                            muted = muted,
                            enabled = !busy,
                            preview = {
                                Box(Modifier.size(22.dp)) {
                                    AvatarRingOverlay(ring, dark = dark, strokeWidth = 2.5.dp)
                                }
                            },
                            onClick = { repo.equipCosmetics(ring.id, cosmetics.activeNameplateId) }
                        )
                    }
                }
            }
        }

        // Section: Nameplate (铭牌) picker — always shown so users always have an entry point
        AccountSectionGroup("铭牌", muted) {
            AccountCard(panel, outline) {
                val busy = state.cloudBusy
                CosmeticOptionRow(
                    label = "不佩戴",
                    selected = cosmetics.activeNameplateId == null,
                    ink = ink,
                    muted = muted,
                    enabled = !busy,
                    preview = null,
                    onClick = { repo.equipCosmetics(cosmetics.activeRingId, null) }
                )
                if (cosmetics.nameplates.isEmpty()) {
                    HorizontalDivider(Modifier.padding(horizontal = SettingsCapsule.horizontal), thickness = .5.dp, color = divider)
                    Text(
                        "暂无可用铭牌，领取后将在此处显示",
                        fontSize = 13.sp,
                        color = muted,
                        modifier = Modifier.padding(horizontal = SettingsCapsule.horizontal, vertical = 12.dp)
                    )
                } else {
                    cosmetics.nameplates.forEach { plate ->
                        HorizontalDivider(Modifier.padding(horizontal = SettingsCapsule.horizontal), thickness = .5.dp, color = divider)
                        CosmeticOptionRow(
                            label = plate.name,
                            selected = cosmetics.activeNameplateId == plate.id,
                            ink = ink,
                            muted = muted,
                            enabled = !busy,
                            preview = { NameplateChip(plate, dark = dark) },
                            onClick = { repo.equipCosmetics(cosmetics.activeRingId, plate.id) }
                        )
                    }
                }
            }
        }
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
    Row(
        Modifier.fillMaxWidth().settingsRowHeight()
            .campusClickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onClick)
            .padding(horizontal = SettingsCapsule.horizontal, vertical = SettingsCapsule.vertical),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (preview != null) preview()
        Text(label, Modifier.weight(1f), fontSize = 16.sp, color = ink)
        if (selected) {
            Text("当前佩戴", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = muted)
        }
    }
}
