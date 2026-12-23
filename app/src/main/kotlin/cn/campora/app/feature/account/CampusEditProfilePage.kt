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
    val context = LocalContext.current
    val dark = LocalCampusDark.current
    val divider = CampusPalette.divider(dark)
    val badgeBg = CampusPalette.control(dark)
    val profile = state.profile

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
        // Centered read-only avatar preview
        Box(
            Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier.size(96.dp)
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
        }

        // Section: Basic Info (read-only)
        AccountSectionGroup("个人资料", muted) {
            AccountCard(panel, outline) {
                AccountInfoRow("昵称", profile.nickname.ifBlank { "Campora 用户" }, ink, muted)
                if (state.accountUid.isNotBlank()) {
                    HorizontalDivider(Modifier.padding(horizontal = SettingsCapsule.horizontal), thickness = .5.dp, color = divider)
                    AccountInfoRow("Campora ID", state.accountUid, ink, muted)
                }
            }
        }
    }
}
