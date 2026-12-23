package cn.campora.app.design

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

internal val LocalCampusToast = compositionLocalOf<CampusToastController?> { null }

internal data class CampusToastEvent(
    val id: Long,
    val message: String,
    val isError: Boolean = false,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
    val pageKey: String = "",
    val onClosed: (() -> Unit)? = null
)

internal class CampusToastController {
    private val seq = AtomicLong(1L)
    private val _current = MutableStateFlow<CampusToastEvent?>(null)
    val current = _current.asStateFlow()
    var currentPageKey: String = ""

    fun show(
        message: String,
        isError: Boolean = false,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
        pageKey: String = currentPageKey,
        onClosed: (() -> Unit)? = null
    ) {
        if (message.isBlank() || (pageKey.isNotEmpty() && pageKey != currentPageKey)) return
        val old = _current.value
        if (old != null && old.message == message && old.pageKey == pageKey &&
            old.isError == isError && old.actionLabel == actionLabel && onAction == null && old.onAction == null) return
        _current.value = CampusToastEvent(seq.getAndIncrement(), message, isError,
            actionLabel, onAction, pageKey, onClosed)
        old?.onClosed?.invoke()
    }

    fun dismiss(id: Long? = null) {
        val cur = _current.value ?: return
        if (id == null || cur.id == id) {
            _current.value = null
            cur.onClosed?.invoke()
        }
    }

    fun dismissPage() {
        _current.value?.takeIf { it.pageKey.isNotEmpty() }?.let { dismiss(it.id) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun CampusFloatingToastBar(
    event: CampusToastEvent?,
    bottomRestingPadding: Dp,
    onDismiss: (Long) -> Unit,
    modifier: Modifier = Modifier,
    imeGap: Dp = 8.dp,
    activePageKey: String = ""
) {
    val dark = LocalCampusDark.current
    val imeVisible = WindowInsets.isImeVisible
    var shownEvent by remember { mutableStateOf<CampusToastEvent?>(null) }
    val matchesPage = event == null || activePageKey.isEmpty() || event.pageKey.isEmpty() || event.pageKey == activePageKey

    LaunchedEffect(event?.id, matchesPage) {
        if (event != null) {
            if (!matchesPage) {
                onDismiss(event.id)
                return@LaunchedEffect
            }
            shownEvent = event
            // Exact auto-dismiss contract: 4s for errors, 2s for non-errors.
            val timeoutMs = if (event.isError) 4_000L else 2_000L
            delay(timeoutMs)
            onDismiss(event.id)
        }
    }

    val visible = event != null && matchesPage
    val active = event?.takeIf { matchesPage } ?: shownEvent
    val pageSwitched = active != null && activePageKey.isNotEmpty() && active.pageKey.isNotEmpty() && active.pageKey != activePageKey
    val resting = if (imeVisible) imeGap else bottomRestingPadding
    var lastPadding by remember { mutableStateOf(resting) }
    if (visible) SideEffect { lastPadding = resting }
    val bottomPad = if (pageSwitched) lastPadding else resting

    Box(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = visible && active != null,
            enter = fadeIn(tween(180)) + slideInVertically(tween(220, easing = FastOutSlowInEasing)) { it / 2 },
            exit = if (pageSwitched) fadeOut(tween(120)) else fadeOut(tween(160)) + slideOutVertically(tween(180, easing = FastOutSlowInEasing)) { it / 2 },
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .padding(bottom = bottomPad)
        ) {
            val current = active ?: return@AnimatedVisibility
            androidx.compose.animation.Crossfade(current, animationSpec = tween(120), label = "toast") { item ->
                val fill = if (dark) CampusPalette.darkPopup else CampusPalette.lightCard
                val border = if (dark) CampusPalette.cardBorder(true) else CampusPalette.divider(false)
                val ink = CampusPalette.ink(dark)
                val badgeColor = when {
                    item.isError -> CampusPalette.danger(dark)
                    item.message.startsWith("下载完成") || item.message.contains("成功") -> CampusPalette.success(dark)
                    else -> CampusPalette.link(dark)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (!dark) Modifier.campusShadow(CampusElevation.Content, 18.dp, strength = 0.8f) else Modifier)
                        .clip(RoundedCornerShape(18.dp))
                        .background(fill)
                        .border(CampusSpacing.dividerThickness, border, RoundedCornerShape(18.dp))
                        .campusClickable { onDismiss(item.id) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        Modifier.size(16.dp)
                            .clip(CircleShape)
                            .background(badgeColor.copy(alpha = 0.14f))
                            .border(1.dp, badgeColor, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "i",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor,
                            lineHeight = 11.sp
                        )
                    }
                    Text(
                        text = item.message,
                        style = CampusTypography.caption,
                        color = if (item.isError) badgeColor else ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (!item.actionLabel.isNullOrBlank() && item.onAction != null) {
                        Text(
                            text = item.actionLabel,
                            style = CampusTypography.caption.copy(fontWeight = FontWeight.SemiBold),
                            color = CampusPalette.link(dark),
                            modifier = Modifier
                                .clip(CampusShapes.pill)
                                .campusClickable(role = Role.Button) {
                                    if (visible && current.id == item.id) {
                                        onDismiss(item.id)
                                        item.onAction.invoke()
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
