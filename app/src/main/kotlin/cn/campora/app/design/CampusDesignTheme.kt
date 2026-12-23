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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.GlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.defaultGlassColors
import io.github.neoruaa.glasmio.core.glasmioColorScheme
import io.github.neoruaa.glasmio.glass.*
import io.github.neoruaa.glasmio.icons.GlasmioIconProvider
import io.github.neoruaa.glasmio.icons.GlasmioIconResolver
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.*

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

/** Only the home tab bar samples the real page. Keep app Material3 styles. */
@Composable internal fun CampusPageLayers(
    modifier: Modifier,
    glassNavigation: Boolean = false,
    sampled: @Composable BoxScope.() -> Unit,
    overlay: @Composable BoxScope.() -> Unit
) {
    if (!glassNavigation) {
        Box(modifier) { sampled(); overlay() }
    } else {
        val colors = MaterialTheme.colorScheme
        val shapes = MaterialTheme.shapes
        val typography = MaterialTheme.typography
        val dark = LocalCampusDark.current
        val glassAccent = CampusPalette.ink(dark)
        val appearance = remember(dark) { glassBarAppearance(dark) }
        val glassColors = remember(dark) { glassBarColors(dark) }
        GlasmioTheme(
            isDark = dark,
            colorScheme = glasmioColorScheme(isDark = dark, accent = glassAccent),
            colors = glassColors,
            appearance = appearance
        ) {
            GlasmioBackdropHost(
                modifier = modifier,
                sampledContent = {
                    MaterialTheme(colorScheme = colors, shapes = shapes, typography = typography) {
                        Box(Modifier.fillMaxSize().background(colors.background)) { sampled() }
                    }
                },
                overlayContent = {
                    MaterialTheme(colorScheme = colors, shapes = shapes, typography = typography) { overlay() }
                }
            )
        }
    }
}

// Dark mode uses slightly higher diffusion (0.22f) for clearer depth over OLED #000000;
// light mode keeps clear-frosted 0.18f diffusion untouched.
internal fun glassBarAppearance(dark: Boolean) = GlassAppearance(
    adaptiveColorScheme = false,
    glassDiffusion = if (dark) 0.22f else 0.18f
)

internal fun glassBarColors(dark: Boolean) = defaultGlassColors(
    isDark = dark,
    accent = CampusPalette.ink(dark)
).copy(
    content = CampusPalette.ink(dark),
    secondaryContent = CampusPalette.muted(dark),
    container = if (dark) Color(0xFF242426).copy(alpha = 0.60f) else Color(0xFFF8F8FA).copy(alpha = 0.64f)
)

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

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun CampusGlasmioBottomBar(
    route: String,
    aiButtonSide: String = "right",
    onBounds: (Rect) -> Unit,
    onOpenAi: () -> Unit,
    onSelect: (String) -> Unit
) {
    val items = remember {
        listOf(
            GlasmioTabItem("home", "首页", SfSymbol.House),
            GlasmioTabItem("schedule", "日常", SfSymbol.SquareStack),
            GlasmioTabItem("services", "功能", SfSymbol.Ellipsis),
            GlasmioTabItem("my", "我的", SfSymbol.PersonFilled)
        )
    }
    val feedback = rememberCampusTapFeedback()
    val expanded = remember { mutableFloatStateOf(0f) }
    val homeTab = ClassicTabVectors.get("home")
    val scheduleTab = ClassicTabVectors.get("schedule")
    val servicesTab = ClassicTabVectors.get("services")
    val myTab = ClassicTabVectors.get("my")
    val resolver = remember(homeTab, scheduleTab, servicesTab, myTab) {
        GlasmioIconResolver { name ->
            when (name) {
                "house", "house.fill" -> homeTab
                "square.stack", "square.stack.fill" -> scheduleTab
                "ellipsis" -> servicesTab
                "person", "person.fill" -> myTab
                else -> null
            }
        }
    }
    val dark = LocalCampusDark.current
    val navigationColors = remember(dark) { glassBarColors(dark) }
    // Render every route in the lens source with true transparent cutout for inner lines.
    val lensIcon: @Composable (GlasmioTabItem<*>, Modifier) -> Unit = { item, slot ->
        BottomGlyph(
            route = item.key as String,
            selected = true,
            color = navigationColors.accent,
            cutout = Color.Transparent,
            modifier = slot,
            trueCutout = true
        )
    }
    Box(
        Modifier.fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.navigationBarsIgnoringVisibility.union(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)
                )
            )
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        CompositionLocalProvider(
            LocalCampusHaptics provides false,
            LocalGlassColors provides navigationColors,
            LocalNavigationLensIcon provides lensIcon
        ) {
            BottomNavigationContact(
                backdrop = LocalGlassBackdrop.current,
                modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth()
            ) {
                val aiBtn: @Composable () -> Unit = {
                    GlasmioIconButton(
                        onClick = { feedback(); onOpenAi() },
                        size = NavigationBarSurfaceHeight,
                        nativeNavigationFlex = true,
                        modifier = Modifier.semantics { contentDescription = "AI 助手" }
                    ) {
                        AiSparkleIcon(color = navigationColors.content, modifier = Modifier.size(23.dp))
                    }
                }
                if (aiButtonSide == "left") {
                    aiBtn()
                    Spacer(Modifier.width(8.dp))
                }
                GlasmioIconProvider(resolver = resolver) {
                    GlasmioNavigationBar(
                        items = items,
                        selectedKey = route,
                        onSelected = { feedback(); onSelect(it) },
                        onReselect = { feedback(); onSelect(it) },
                        onExpand = {},
                        compactProgress = expanded,
                        compactSize = 44.dp,
                        modifier = Modifier.weight(1f)
                            .onGloballyPositioned { onBounds(it.boundsInRoot()) }
                    )
                }
                if (aiButtonSide != "left") {
                    Spacer(Modifier.width(8.dp))
                    aiBtn()
                }
            }
        }
    }
}
