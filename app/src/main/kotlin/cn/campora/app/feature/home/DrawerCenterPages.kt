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
    val rawInbox by repo.inbox.collectAsStateWithLifecycle()
    val activeKey = state.profile?.accountUid?.takeIf { it.isNotBlank() }
        ?: state.cloudUserId?.takeIf { it > 0L }?.toString()
    val inbox = rawInbox.forAccount(activeKey)
    val dark = LocalCampusDark.current
    val divider = CampusPalette.divider(dark)
    val accent = MaterialTheme.colorScheme.primary

    LaunchedEffect(activeKey, state.cloudSynced) {
        if (state.profile != null) repo.refreshInbox()
    }

    if (state.profile == null) {
        Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
            Text("登录后即可查看收件箱与领取装扮", fontSize = 14.sp, color = muted)
        }
        return
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!inbox.loaded && inbox.error != null) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(inbox.error, fontSize = 14.sp, color = muted)
                Button(
                    onClick = { repo.refreshInbox() },
                    colors = ButtonDefaults.buttonColors(containerColor = accent)
                ) {
                    Text("重试", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
            }
            return@Column
        }
        if (!inbox.loaded || (inbox.loading && inbox.items.isEmpty())) {
            Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                Text("正在加载…", fontSize = 14.sp, color = muted)
            }
            return@Column
        }
        if (inbox.error != null) {
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(CampusPalette.danger(dark).copy(alpha = if (dark) 0.16f else 0.10f))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(inbox.error, fontSize = 13.sp, color = CampusPalette.danger(dark), modifier = Modifier.weight(1f))
                TextButton(onClick = { repo.refreshInbox() }) {
                    Text("重试", fontSize = 12.sp)
                }
            }
        }
        if (inbox.unreadCount > 0) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { repo.markAllInboxRead() }) {
                    Text("全部标为已读", fontSize = 13.sp)
                }
            }
        }
        if (inbox.items.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                Text("收件箱为空", fontSize = 14.sp, color = muted)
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
                    val atts = msg.resolvedAttachments
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            atts.forEach { att ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (att.ring != null) {
                                        Box(Modifier.size(24.dp)) {
                                            AvatarRingOverlay(att.ring, dark = dark, strokeWidth = 2.2.dp)
                                        }
                                    } else if (att.nameplate != null) {
                                        NameplateChip(att.nameplate, dark = dark)
                                    }
                                    Text(
                                        text = att.name,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = ink
                                    )
                                }
                            }
                        }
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
                                Text(if (atts.size > 1) "全部领取" else "领取", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
