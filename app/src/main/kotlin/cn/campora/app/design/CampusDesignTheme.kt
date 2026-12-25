package cn.campora.app.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

internal enum class CampusDesignTheme(val id: String, val label: String) {
    CLASSIC("classic", "经典"), LIQUID_GLASS("liquid_glass", "Liquid Glass");

    companion object {
        fun fromId(id: String?) = when (id) {
            "glass", "liquid_glass" -> LIQUID_GLASS
            else -> CLASSIC
        }
    }
}

internal val LocalCampusDesign = staticCompositionLocalOf { CampusDesignTheme.CLASSIC }
internal val LocalCampusDark = staticCompositionLocalOf { false }
internal val LocalLiquidGlassBackdrop = compositionLocalOf<LayerBackdrop?> { null }

/** Only the home tab bar samples the real page. Keep app Material3 styles untouched. */
@Composable internal fun CampusPageLayers(
    modifier: Modifier,
    glassNavigation: Boolean = false,
    sampled: @Composable BoxScope.() -> Unit,
    overlay: @Composable BoxScope.() -> Unit
) {
    if (!glassNavigation) {
        Box(modifier) { sampled(); overlay() }
    } else {
        val bg = MaterialTheme.colorScheme.background
        val backdrop = rememberLayerBackdrop {
            drawRect(bg)
            drawContent()
        }
        Box(modifier) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(bg)
                    .layerBackdrop(backdrop)
            ) {
                sampled()
            }
            CompositionLocalProvider(LocalLiquidGlassBackdrop provides backdrop) {
                overlay()
            }
        }
    }
}

/**
 * Pure scroll-delta accumulator driving bottom bar minimization.
 * Content scrolling down yields negative [consumedY]; scrolling up yields positive [consumedY].
 */
internal class GlassBarScrollReducer(
    private val collapseThresholdPx: Float,
    private val expandThresholdPx: Float
) {
    var compact: Boolean = false
        private set
    private var downwardAccum = 0f
    private var upwardAccum = 0f

    fun onPostScroll(consumedY: Float): Boolean {
        if (consumedY < -0.5f) {
            upwardAccum = 0f
            downwardAccum += -consumedY
            if (!compact && downwardAccum >= collapseThresholdPx) {
                compact = true
                downwardAccum = 0f
            }
        } else if (consumedY > 0.5f) {
            downwardAccum = 0f
            upwardAccum += consumedY
            if (compact && upwardAccum >= expandThresholdPx) {
                compact = false
                upwardAccum = 0f
            }
        }
        return compact
    }

    fun expand(): Boolean {
        compact = false
        downwardAccum = 0f
        upwardAccum = 0f
        return false
    }
}

/** Crisp monochrome 4-point sparkle glyph for the AI assistant entry button. */
@Composable internal fun AiSparkleIcon(color: Color, modifier: Modifier = Modifier.size(24.dp)) {
    Canvas(modifier) {
        scale(size.width / 24f, size.height / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            val star = Path().apply {
                moveTo(12f, 2.8f)
                cubicTo(12.6f, 8.2f, 15.8f, 11.4f, 21.2f, 12f)
                cubicTo(15.8f, 12.6f, 12.6f, 15.8f, 12f, 21.2f)
                cubicTo(11.4f, 15.8f, 8.2f, 12.6f, 2.8f, 12f)
                cubicTo(8.2f, 11.4f, 11.4f, 8.2f, 12f, 2.8f)
                close()
            }
            drawPath(
                path = star,
                color = color,
                style = Stroke(width = 1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(path = star, color = color.copy(alpha = 0.16f))
        }
    }
}

/** Floating circular AI entry button used on Home when Classic bottom bar is active. */
@Composable internal fun CampusClassicAiFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dark = LocalCampusDark.current
    val fill = CampusPalette.card(dark)
    val border = CampusPalette.cardBorder(dark)
    val ink = CampusPalette.ink(dark)
    val source = rememberCampusPressSource()
    val pressed by source.collectIsPressedAsState()
    val overlay = if (dark) Color.White else Color.Black
    Box(
        modifier
            .size(52.dp)
            .then(if (!dark) Modifier.campusShadow(CampusElevation.Content, 26.dp, strength = 0.85f) else Modifier)
            .clip(CircleShape)
            .background(fill)
            .then(if (border.alpha > 0f) Modifier.border(0.5.dp, border, CircleShape) else Modifier)
            .background(overlay.copy(alpha = if (pressed) 0.10f else 0f))
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "AI 助手" },
        contentAlignment = Alignment.Center
    ) {
        AiSparkleIcon(color = ink, modifier = Modifier.size(23.dp))
    }
}
