package cn.campora.app.feature.ai

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.campora.app.design.CampusDesignTheme
import cn.campora.app.design.CampusPalette
import cn.campora.app.design.LocalCampusDark
import cn.campora.app.design.campusClickable

/** Bottom pill message composer sharing Campora's Classic / Liquid Glass smoked-obsidian visual
 *  language so it morphs seamlessly from the bottom navigation bar. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AiComposerBar(
    draft: String,
    generating: Boolean,
    style: CampusDesignTheme,
    attachment: AiContextAttachment?,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onAttachClick: () -> Unit,
    onPreviewAttachment: () -> Unit,
    onClearAttachment: () -> Unit,
    onInputFocused: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val dark = LocalCampusDark.current
    val ink = CampusPalette.ink(dark)
    val muted = CampusPalette.muted(dark)
    val accent = CampusPalette.accent(dark)
    val onAccent = CampusPalette.onAccent(dark)
    val isGlass = style == CampusDesignTheme.LIQUID_GLASS

    val capsuleFill = when {
        isGlass && dark -> Color(0xFF0B0B0E).copy(alpha = 0.78f)
        isGlass -> Color(0xFFF8F8FA).copy(alpha = 0.86f)
        dark -> CampusPalette.card(true)
        else -> Color.White
    }
    val capsuleBorder = when {
        dark -> Color.White.copy(alpha = if (isGlass) 0.10f else 0.05f)
        else -> Color.Black.copy(alpha = if (isGlass) 0.07f else 0.06f)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AnimatedVisibility(
            visible = attachment != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            attachment?.let { ctx ->
                Row(
                    Modifier
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(50))
                        .background(capsuleFill)
                        .border(0.75.dp, capsuleBorder, RoundedCornerShape(50))
                        .campusClickable(onClick = onPreviewAttachment)
                        .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = ctx.label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .campusClickable(role = Role.Button, onClick = onClearAttachment)
                            .semantics { contentDescription = "移除本次上下文" },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Close, contentDescription = null, tint = muted, modifier = Modifier.size(13.dp))
                    }
                }
            }
        }

        val capsuleBorderBrush = CampusPalette.cardBorderBrush(dark)
        Row(
            Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .then(
                    if (!dark) Modifier.shadow(
                        elevation = if (isGlass) 14.dp else 6.dp,
                        shape = RoundedCornerShape(28.dp),
                        ambientColor = Color.Black.copy(alpha = 0.08f),
                        spotColor = Color.Black.copy(alpha = 0.12f)
                    ) else Modifier
                )
                .clip(RoundedCornerShape(28.dp))
                .background(capsuleFill)
                .then(
                    if (capsuleBorderBrush != null) Modifier.border(0.75.dp, capsuleBorderBrush, RoundedCornerShape(28.dp))
                    else Modifier.border(0.75.dp, capsuleBorder, RoundedCornerShape(28.dp))
                )
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Attach / campus news trigger
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (dark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.05f))
                    .campusClickable(role = Role.Button, onClick = onAttachClick)
                    .semantics { contentDescription = "引用校园资讯" },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Add, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
            }

            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 40.dp, max = 128.dp)
                    .padding(horizontal = 6.dp, vertical = 9.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (draft.isEmpty()) {
                    Text(
                        text = "问点什么，或讨论你的课程安排…",
                        color = muted.copy(alpha = 0.8f),
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    textStyle = TextStyle(
                        color = ink,
                        fontSize = 15.sp,
                        lineHeight = 21.sp
                    ),
                    cursorBrush = SolidColor(accent),
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        if (!generating && draft.isNotBlank()) onSend()
                    }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { if (it.isFocused) onInputFocused() }
                )
            }

            val canSend = draft.isNotBlank() && !generating
            val btnFill = when {
                generating -> if (dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.10f)
                canSend -> accent
                else -> CampusPalette.control(dark)
            }
            val btnTint = when {
                generating -> ink
                canSend -> onAccent
                else -> muted
            }
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(btnFill)
                    .campusClickable(enabled = generating || canSend, role = Role.Button) {
                        if (generating) onStop() else onSend()
                    }
                    .semantics { contentDescription = if (generating) "停止生成" else "发送" },
                contentAlignment = Alignment.Center
            ) {
                if (generating) {
                    Box(
                        Modifier
                            .size(12.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(btnTint)
                    )
                } else {
                    Canvas(Modifier.size(18.dp)) {
                        scale(size.width / 24f, size.height / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
                            val arrow = Path().apply {
                                moveTo(12f, 19.5f)
                                lineTo(12f, 5.2f)
                                moveTo(6.2f, 11f)
                                lineTo(12f, 5.2f)
                                lineTo(17.8f, 11f)
                            }
                            drawPath(
                                path = arrow,
                                color = btnTint,
                                style = Stroke(width = 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }
                    }
                }
            }
        }
    }
}
