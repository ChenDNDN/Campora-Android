package cn.campora.app.feature.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.campora.app.design.*

/** Native placeholder screen for the upcoming AI assistant feature.
 * No fabricated chat history, mock responses, or non-functional action buttons. */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun CampusAiPage() {
    val dark = LocalCampusDark.current
    val bg = CampusPalette.background(dark)
    val card = CampusPalette.card(dark)
    val ink = CampusPalette.ink(dark)
    val muted = CampusPalette.muted(dark)
    val safeTop = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
    val safeBottom = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()
    val topSpace = maxOf(safeTop + 78.dp, MainChromeMetrics.topBlurDp.dp)

    Box(Modifier.fillMaxSize().background(bg)) {
        Box(
            Modifier.fillMaxSize()
                .spatialBlur(1f, top = true, bottomEnabled = false, topHeight = topSpace)
                .background(bg)
                .padding(top = topSpace, bottom = safeBottom + 24.dp, start = 24.dp, end = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    Modifier.size(64.dp).clip(CircleShape).background(card),
                    contentAlignment = Alignment.Center
                ) {
                    AiSparkleIcon(color = ink, modifier = Modifier.size(30.dp))
                }
                Text(
                    text = "AI 助手",
                    style = CampusTypography.pageTitle,
                    color = ink,
                    textAlign = TextAlign.Center
                )
                Box(
                    Modifier
                        .clip(CampusShapes.pill)
                        .background(CampusPalette.control(dark))
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "功能接入中",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = muted
                    )
                }
                Text(
                    text = "校园 AI 能力正在准备中，接入完成后将在此开放。",
                    style = CampusTypography.secondaryBody,
                    color = muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 280.dp)
                )
            }
        }
        Box(
            Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
                .height(68.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "AI 助手",
                style = CampusTypography.topBarTitle,
                color = ink
            )
        }
    }
}
