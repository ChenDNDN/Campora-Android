package cn.campora.app.feature.account

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.campora.app.data.*

/** Draws a solid or dual-color gradient avatar ring (轮廓) around a circular avatar box. */
@Composable
internal fun AvatarRingOverlay(
    ring: AvatarRingItem?,
    dark: Boolean,
    strokeWidth: Dp = 2.5.dp,
    modifier: Modifier = Modifier.fillMaxSize()
) {
    if (ring == null) return
    val startColor = Color(CosmeticsCodec.parseColorArgb(if (dark) ring.darkStartHex else ring.lightStartHex, 0xFF299D7CL))
    val endColor = Color(CosmeticsCodec.parseColorArgb(if (dark) ring.darkEndHex else ring.lightEndHex, startColor.toArgb().toLong() and 0xFFFFFFFFL))
    Canvas(modifier) {
        val strokePx = strokeWidth.toPx()
        val inset = strokePx / 2f
        val radius = (size.minDimension - strokePx) / 2f
        if (radius <= 0f) return@Canvas
        if (ring.style == AvatarRingStyle.GRADIENT && startColor != endColor) {
            drawCircle(
                brush = Brush.linearGradient(listOf(startColor, endColor)),
                radius = radius,
                style = Stroke(width = strokePx)
            )
        } else {
            drawCircle(
                color = startColor,
                radius = radius,
                style = Stroke(width = strokePx)
            )
        }
        // Keep inset referenced to make intent explicit for lint/readers.
        if (inset < 0f) return@Canvas
    }
}

/** Renders a user nameplate (铭牌) beside a nickname in text, pill, or gradient-text style. */
@Composable
internal fun NameplateChip(
    nameplate: NameplateItem?,
    dark: Boolean,
    modifier: Modifier = Modifier
) {
    if (nameplate == null) return
    val fgStart = Color(CosmeticsCodec.parseColorArgb(if (dark) nameplate.darkFgHex else nameplate.lightFgHex, 0xFF1C1C1EL))
    val fgEnd = Color(CosmeticsCodec.parseColorArgb(if (dark) nameplate.darkEndFgHex else nameplate.lightEndFgHex, fgStart.toArgb().toLong() and 0xFFFFFFFFL))
    val bgRaw = if (dark) nameplate.darkBgHex else nameplate.lightBgHex
    when (nameplate.style) {
        NameplateStyle.PILL -> {
            val bgColor = if (bgRaw.isNotBlank()) {
                Color(CosmeticsCodec.parseColorArgb(bgRaw, fgStart.copy(alpha = if (dark) 0.22f else 0.14f).toArgb().toLong() and 0xFFFFFFFFL))
            } else {
                fgStart.copy(alpha = if (dark) 0.22f else 0.12f)
            }
            Box(
                modifier = modifier
                    .clip(RoundedCornerShape(50))
                    .background(bgColor)
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = nameplate.label,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = fgStart,
                    maxLines = 1
                )
            }
        }
        NameplateStyle.GRADIENT_TEXT -> {
            Text(
                text = nameplate.label,
                style = TextStyle(
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    brush = Brush.linearGradient(listOf(fgStart, fgEnd))
                ),
                maxLines = 1,
                modifier = modifier
            )
        }
        NameplateStyle.TEXT -> {
            Text(
                text = nameplate.label,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = fgStart,
                maxLines = 1,
                modifier = modifier
            )
        }
    }
}
