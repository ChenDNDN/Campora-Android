package cn.campora.app.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.campora.app.data.CamporaCloudNotice
import cn.campora.app.data.QqAccountRepository
import cn.campora.app.design.*
import cn.campora.app.feature.account.AvatarRingOverlay
import cn.campora.app.feature.account.NameplateChip
import java.time.Instant

private fun fmtTimestamp(sec: Long?): String {
    if (sec == null || sec <= 0L) return ""
    return runCatching {
        val dt = Instant.ofEpochSecond(sec).atZone(CampusClock.zone)
        "${dt.monthValue}月${dt.dayOfMonth}日 ${"%02d:%02d".format(dt.hour, dt.minute)}"
    }.getOrDefault("")
}

/** Shows ALL active cloud notices (pinned + non-pinned) opened from the push drawer. */
@Composable
internal fun CloudNoticesCenterPage(
    notices: List<CamporaCloudNotice>,
    onMarkSeen: () -> Unit,
    panel: Color,
    outline: Color,
    ink: Color,
    muted: Color
) {
    val dark = LocalCampusDark.current
    LaunchedEffect(notices) { onMarkSeen() }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (notices.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                Text("暂无公告通知", fontSize = 14.sp, color = muted)
            }
            return@Column
        }
        notices.forEach { notice ->
            val (accent, label) = when (notice.level.lowercase()) {
                "warn" -> (if (dark) Color(0xFFF6C667) else Color(0xFFB7790A)) to "重要通知"
                "error" -> (if (dark) Color(0xFFFF8379) else Color(0xFFC93428)) to "紧急通知"
                else -> (if (dark) Color(0xFF34D399) else Color(0xFF0E6B58)) to if (notice.pinned) "置顶公告" else "常规公告"
            }
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(panel)
                    .border(if (dark) 0.5.dp else 0.dp, outline, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        Modifier.clip(RoundedCornerShape(6.dp))
                            .background(accent.copy(alpha = if (dark) 0.18f else 0.12f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = accent)
                    }
                    if (notice.pinned) {
                        Text("已置顶", fontSize = 11.sp, color = muted)
                    }
                    Spacer(Modifier.weight(1f))
                    Text(fmtTimestamp(notice.publishedAtSec), fontSize = 11.sp, color = muted)
                }
                Text(notice.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ink)
                Text(notice.content, fontSize = 14.sp, lineHeight = 20.sp, color = muted)
            }
        }
    }
}

/** User inbox page opened from the push drawer: read mails and manually claim cosmetic attachments. */
@Composable
internal fun InboxCenterPage(
    repo: QqAccountRepository,
    panel: Color,
    outline: Color,
    ink: Color,
    muted: Color,
    onToast: (String, Boolean) -> Unit
) {
    val state by repo.state.collectAsStateWithLifecycle()
    val inbox by repo.inbox.collectAsStateWithLifecycle()
    val dark = LocalCampusDark.current
    val divider = CampusPalette.divider(dark)
    val accent = MaterialTheme.colorScheme.primary

    LaunchedEffect(state.profile?.accountUid) {
        if (state.profile != null) repo.refreshInbox()
    }

    if (state.profile == null) {
        Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
            Text("登录后即可查看收件箱与领取装扮", fontSize = 14.sp, color = muted)
        }
        return
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (inbox.unreadCount > 0) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { repo.markAllInboxRead() }) {
                    Text("全部标为已读", fontSize = 13.sp)
                }
            }
        }
        if (inbox.items.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                Text(if (inbox.loaded) "收件箱为空" else "正在加载…", fontSize = 14.sp, color = muted)
            }
            return@Column
        }
        inbox.items.forEach { msg ->
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(panel)
                    .border(if (dark) 0.5.dp else 0.dp, outline, RoundedCornerShape(20.dp))
                    .campusClickable {
                        if (!msg.isRead) repo.markInboxRead(msg.id)
                    }
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!msg.isRead || msg.canClaim) {
                        Box(
                            Modifier.size(7.dp)
                                .clip(CircleShape)
                                .background(CampusPalette.danger(dark))
                        )
                    }
                    Text(msg.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = ink, modifier = Modifier.weight(1f))
                    Text(fmtTimestamp(msg.createdAtSec), fontSize = 11.sp, color = muted)
                }
                Text("发件人：${msg.senderName}", fontSize = 12.sp, color = muted)
                Text(msg.content, fontSize = 14.sp, lineHeight = 20.sp, color = ink.copy(alpha = 0.85f))

                if (msg.hasAttachment) {
                    HorizontalDivider(thickness = 0.5.dp, color = divider)
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (msg.ring != null) {
                            Box(Modifier.size(28.dp)) {
                                AvatarRingOverlay(msg.ring, dark = dark, strokeWidth = 2.5.dp)
                            }
                        } else if (msg.nameplate != null) {
                            NameplateChip(msg.nameplate, dark = dark)
                        }
                        Text(
                            text = msg.cosmeticName ?: msg.cosmeticId.orEmpty(),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = ink,
                            modifier = Modifier.weight(1f)
                        )
                        when {
                            msg.isClaimed -> Text("已领取", fontSize = 12.sp, color = muted)
                            msg.expired -> Text("已过期", fontSize = 12.sp, color = CampusPalette.danger(dark))
                            else -> Button(
                                onClick = {
                                    repo.claimInboxMessage(msg.id) { ok, err ->
                                        if (ok) onToast("领取成功，已加入编辑资料", false)
                                        else onToast(err ?: "领取失败", true)
                                    }
                                },
                                enabled = !inbox.busy,
                                colors = ButtonDefaults.buttonColors(containerColor = accent),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Text("领取", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                if (msg.canDelete) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(
                            onClick = {
                                repo.deleteInboxMessage(msg.id) { ok ->
                                    if (ok) onToast("已删除邮件", false)
                                }
                            }
                        ) {
                            Text("删除", fontSize = 12.sp, color = muted)
                        }
                    }
                }
            }
        }
    }
}
