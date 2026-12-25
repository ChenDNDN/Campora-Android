package cn.campora.app.feature.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.campora.app.design.CampusPalette
import cn.campora.app.design.LocalCampusDark
import cn.campora.app.design.campusClickable

/** Unified lightweight bottom sheet for cross-page AI quick actions
 *  (News detail, Schedule, Assignments, Exams). Supports direct dismiss or handoff to AI drawer. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AiQuickActionSheet(
    state: AiQuickSheetState,
    onDismiss: () -> Unit,
    onContinueInAssistant: () -> Unit
) {
    val dark = LocalCampusDark.current
    val bg = CampusPalette.card(dark)
    val ink = CampusPalette.ink(dark)
    val muted = CampusPalette.muted(dark)
    val accent = CampusPalette.accent(dark)
    val onAccent = CampusPalette.onAccent(dark)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = bg,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(state.title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = ink)
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(CampusPalette.control(dark))
                        .campusClickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Close, contentDescription = "关闭", tint = ink, modifier = Modifier.size(16.dp))
                }
            }

            Text(
                text = state.attachment.label,
                fontSize = 12.sp,
                color = muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(CampusPalette.control(dark))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            )

            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 380.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                when {
                    state.error != null && state.answer.isBlank() -> {
                        Text(state.error, fontSize = 14.sp, lineHeight = 21.sp, color = muted)
                    }
                    state.answer.isBlank() && state.generating -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 24.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = accent)
                            Text("正在生成分析…", fontSize = 14.sp, color = muted)
                        }
                    }
                    else -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AiMarkdownText(state.answer)
                            if (state.generating) {
                                Text("正在输出…", fontSize = 12.sp, color = muted)
                            }
                            if (state.error != null) {
                                Text(state.error, fontSize = 12.sp, color = muted)
                            }
                        }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(50))
                        .border(0.8.dp, CampusPalette.divider(dark), RoundedCornerShape(50))
                        .campusClickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Text("关闭", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = ink)
                }
                Box(
                    Modifier
                        .weight(1.4f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(50))
                        .background(accent)
                        .campusClickable(onClick = onContinueInAssistant),
                    contentAlignment = Alignment.Center
                ) {
                    Text("在 AI 助手中继续", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = onAccent)
                }
            }
        }
    }
}
