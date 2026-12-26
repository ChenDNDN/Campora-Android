package cn.campora.app.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.GlassAppearance
import io.github.neoruaa.glasmio.core.GlassColors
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

// Match iOS 26 .regular optical balance on light mode while using Clear-smoked tuning on dark
// OLED canvases so the bar never washes out to gray; adaptiveColorScheme stays off.
internal fun glassBarAppearance(dark: Boolean) = GlassAppearance(
    adaptiveColorScheme = false,
    glassDiffusion = if (dark) 0.24f else 0.42f
)

// Keep Glasmio's native light container (#F8F8FA @ 64%) while deepening the dark container to
// smoked obsidian (#0A0A0C @ 56%) with a subtle 8% highlight stroke. Dark AGSL black-lift and
// press-highlight dodge gain are patched directly in gradle/glasmio-dark-glass.patch.
internal fun glassBarColors(dark: Boolean): GlassColors {
    val base = defaultGlassColors(
        isDark = dark,
        accent = CampusPalette.ink(dark)
    )
    return if (dark) {
        base.copy(
            container = Color(0xFF0A0A0C).copy(alpha = 0.56f),
            subtleStroke = Color.White.copy(alpha = 0.08f),
            content = CampusPalette.ink(true),
            secondaryContent = CampusPalette.muted(true)
        )
    } else {
        base.copy(
            content = CampusPalette.ink(false),
            secondaryContent = CampusPalette.muted(false)
        )
    }
}

/**
 * Pure scroll-delta accumulator driving iOS 26-style bottom bar minimization.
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

/** Mochi Sprite mascot icon for the AI assistant entry button, with optional live eye-gaze tracking and blinking. */
@Composable internal fun AiSparkleIcon(
    color: Color,
    modifier: Modifier = Modifier.size(24.dp),
    gazeEnabled: Boolean = false
) {
    val bodyPath = remember {
        Path().apply {
            moveTo(12f, 4.2f)
            cubicTo(17.5f, 4.2f, 20.4f, 8.2f, 20.4f, 13.4f)
            cubicTo(20.4f, 17.6f, 17.4f, 19.8f, 12f, 19.8f)
            cubicTo(6.6f, 19.8f, 3.6f, 17.6f, 3.6f, 13.4f)
            cubicTo(3.6f, 8.2f, 6.5f, 4.2f, 12f, 4.2f)
            close()
        }
    }
    val gazeState = if (gazeEnabled) LocalAiPetGaze.current else null
    var iconCenterRoot by remember { mutableStateOf<Offset?>(null) }
    val eyeDx = remember { Animatable(0f) }
    val eyeDy = remember { Animatable(0f) }
    val blinkScaleY = remember { Animatable(1f) }

    if (gazeEnabled) {
        LaunchedEffect(gazeState?.interactionSeq, gazeState?.isPointerActive, gazeState?.targetRootOffset, iconCenterRoot) {
            val target = gazeState?.targetRootOffset
            val center = iconCenterRoot
            val pointerActive = gazeState?.isPointerActive == true
            val gazeSpec = spring<Float>(dampingRatio = 0.72f, stiffness = 520f)
            val returnSpec = spring<Float>(dampingRatio = 0.78f, stiffness = 260f)
            if (target != null && center != null) {
                val offset = AiPetGazeMath.computeEyeOffset(
                    targetRootX = target.x,
                    targetRootY = target.y,
                    iconCenterRootX = center.x,
                    iconCenterRootY = center.y
                )
                launch { eyeDx.animateTo(offset.x, gazeSpec) }
                launch { eyeDy.animateTo(offset.y, gazeSpec) }
                if (!pointerActive) {
                    delay(AiPetGazeMath.IDLE_RETURN_MS)
                    launch { eyeDx.animateTo(0f, returnSpec) }
                    launch { eyeDy.animateTo(0f, returnSpec) }
                }
            } else {
                launch { eyeDx.animateTo(0f, returnSpec) }
                launch { eyeDy.animateTo(0f, returnSpec) }
            }
        }
        LaunchedEffect(Unit) {
            while (true) {
                delay(Random.nextLong(3400L, 5400L))
                blinkScaleY.animateTo(0.12f, tween(durationMillis = 75))
                blinkScaleY.animateTo(1f, tween(durationMillis = 115))
            }
        }
    }

    val canvasModifier = if (gazeEnabled) {
        modifier.onGloballyPositioned { iconCenterRoot = it.boundsInRoot().center }
    } else {
        modifier
    }

    Canvas(canvasModifier) {
        scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) {
            drawPath(path = bodyPath, color = color.copy(alpha = 0.10f))
            drawPath(
                path = bodyPath,
                color = color,
                style = Stroke(width = 1.85f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            val dx = if (gazeEnabled) eyeDx.value else 0f
            val dy = if (gazeEnabled) eyeDy.value else 0f
            val blink = if (gazeEnabled) blinkScaleY.value else 1f
            val eyeW = 2.3f
            val eyeH = (3.6f * blink).coerceAtLeast(0.45f)
            val eyeY = 12.6f + dy - eyeH / 2f
            val radius = CornerRadius(1.15f, (eyeH / 2f).coerceAtMost(1.15f))
            drawRoundRect(
                color = color,
                topLeft = Offset(8.9f + dx - eyeW / 2f, eyeY),
                size = Size(eyeW, eyeH),
                cornerRadius = radius
            )
            drawRoundRect(
                color = color,
                topLeft = Offset(15.1f + dx - eyeW / 2f, eyeY),
                size = Size(eyeW, eyeH),
                cornerRadius = radius
            )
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
        AiSparkleIcon(color = ink, modifier = Modifier.size(28.dp), gazeEnabled = true)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun CampusGlasmioBottomBar(
    route: String,
    aiButtonSide: String = "right",
    onBounds: (Rect) -> Unit,
    onOpenAi: () -> Unit,
    compact: Boolean = false,
    onExpand: () -> Unit = {},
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
    val expanded = animateFloatAsState(
        targetValue = if (compact) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f),
        label = "glassBarCompact"
    )
    val isWide = LocalConfiguration.current.screenWidthDp >= 600
    val barStyle = if (isWide) GlasmioNavigationBarStyle.Horizontal else GlasmioNavigationBarStyle.Portrait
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
                        size = barStyle.surfaceHeight,
                        nativeNavigationFlex = true,
                        modifier = Modifier.semantics { contentDescription = "AI 助手" }
                    ) {
                        AiSparkleIcon(color = navigationColors.content, modifier = Modifier.size(28.dp), gazeEnabled = true)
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
                        onExpand = { feedback(); onExpand() },
                        compactProgress = expanded,
                        compactSize = 44.dp,
                        style = barStyle,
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
