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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.campora.app.data.CamporaCloudNotice
import cn.campora.app.data.InboxMessage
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
        if (inbox.items.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                Text("收件箱为空", fontSize = 14.sp, color = muted)
            }
            return@Column
        }

        // Compact aligned toolbar: unread/total count on the left, pill action on the right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val summaryText = if (inbox.unreadCount > 0) {
                "${inbox.unreadCount} 封未读"
            } else {
                "共 ${inbox.items.size} 封邮件"
            }
            Text(
                text = summaryText,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = muted,
                modifier = Modifier.weight(1f)
            )
            if (inbox.unreadCount > 0) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(CampusPalette.control(dark).copy(alpha = if (dark) 0.72f else 0.65f))
                        .border(0.5.dp, divider, RoundedCornerShape(50))
                        .campusClickable(enabled = !inbox.busy, role = Role.Button) {
                            repo.markAllInboxRead()
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "全部已读",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ink
                    )
                }
            }
        }

        inbox.items.forEach { msg ->
            InboxMessageCard(
                msg = msg,
                dark = dark,
                panel = panel,
                outline = outline,
                divider = divider,
                ink = ink,
                muted = muted,
                accent = accent,
                busy = inbox.busy,
                onRead = { if (!msg.isRead) repo.markInboxRead(msg.id) },
                onClaim = {
                    repo.claimInboxMessage(msg.id) { ok, err ->
                        if (ok) onToast("领取成功，已加入编辑资料", false)
                        else onToast(err ?: "领取失败", true)
                    }
                },
                onDelete = {
                    repo.deleteInboxMessage(msg.id) { ok ->
                        if (ok) onToast("已删除邮件", false)
                    }
                }
            )
        }
    }
}

@Composable
private fun InboxMessageCard(
    msg: InboxMessage,
    dark: Boolean,
    panel: Color,
    outline: Color,
    divider: Color,
    ink: Color,
    muted: Color,
    accent: Color,
    busy: Boolean,
    onRead: () -> Unit,
    onClaim: () -> Unit,
    onDelete: () -> Unit
) {
    val isUnreadOrClaimable = !msg.isRead || msg.canClaim
    val senderText = msg.senderName.trim().ifBlank { "系统邮件" }
    val titleText = msg.title.trim().ifBlank { "无标题邮件" }
    val bodyText = msg.content.trim()
    val timeText = fmtTimestamp(msg.createdAtSec)
    val subCardBg = if (dark) Color.White.copy(alpha = 0.05f) else CampusPalette.lightBackground.copy(alpha = 0.78f)
    val hasFooterActions = msg.hasAttachment || msg.canDelete

    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(panel)
            .border(if (dark) 0.5.dp else 0.dp, outline, RoundedCornerShape(20.dp))
            .campusClickable(enabled = !msg.isRead, onClick = onRead)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header: unread indicator + flexible 2-line title + non-squeezed timestamp
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isUnreadOrClaimable) {
                    Box(
                        Modifier
                            .padding(top = 7.dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(CampusPalette.danger(dark))
                    )
                }
                Text(
                    text = titleText,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    fontWeight = if (!msg.isRead) FontWeight.Bold else FontWeight.SemiBold,
                    color = ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (timeText.isNotBlank()) {
                    Text(
                        text = timeText,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = muted,
                        maxLines = 1,
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
            }
            Text(
                text = senderText,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = if (isUnreadOrClaimable) 15.dp else 0.dp)
            )
        }

        // Body: natural wrapping with comfortable line height
        if (bodyText.isNotBlank()) {
            Text(
                text = bodyText,
                fontSize = 14.sp,
                lineHeight = 21.sp,
                color = ink.copy(alpha = if (msg.isRead) 0.80f else 0.90f),
                overflow = TextOverflow.Visible
            )
        }

        // Attachments block: dedicated soft inner container so multiple items never crowd action buttons
        if (msg.hasAttachment) {
            val atts = msg.resolvedAttachments
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(subCardBg)
                    .border(0.5.dp, divider, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (atts.size > 1) "包含 ${atts.size} 件装扮附件" else "包含装扮附件",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = muted
                )
                atts.forEachIndexed { index, att ->
                    if (index > 0) {
                        HorizontalDivider(thickness = 0.5.dp, color = divider)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (att.ring != null) {
                            Box(Modifier.size(24.dp)) {
                                AvatarRingOverlay(att.ring, dark = dark, strokeWidth = 2.4.dp)
                            }
                        } else if (att.nameplate != null) {
                            NameplateChip(att.nameplate, dark = dark)
                        }
                        Text(
                            text = att.name,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Footer actions: unified right-aligned row; omitted entirely for pure read-only messages
        if (hasFooterActions) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                if (msg.canDelete) {
                    TextButton(
                        onClick = onDelete,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text("删除", fontSize = 13.sp, color = muted)
                    }
                }
                if (msg.hasAttachment) {
                    val attsCount = msg.resolvedAttachments.size
                    when {
                        msg.isClaimed -> Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(CampusPalette.control(dark).copy(alpha = 0.55f))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("已领取", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = muted)
                        }
                        msg.expired -> Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(CampusPalette.danger(dark).copy(alpha = if (dark) 0.16f else 0.10f))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("已过期", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = CampusPalette.danger(dark))
                        }
                        else -> Button(
                            onClick = onClaim,
                            enabled = !busy,
                            shape = RoundedCornerShape(50),
                            colors = ButtonDefaults.buttonColors(containerColor = accent),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Text(
                                text = if (attsCount > 1) "全部领取" else "领取",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}
