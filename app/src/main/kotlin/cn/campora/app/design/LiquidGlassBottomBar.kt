package cn.campora.app.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Pure optical specification for Campora's Liquid Glass bottom bar (`io.github.kyant0:backdrop`).
 *  Fully replaces Glasmio's hardcoded AGSL black lift so dark mode renders as crisp smoked obsidian. */
internal data class LiquidGlassBarSpec(
    val blurRadiusDp: Float,
    val surfaceColor: Color,
    val borderColor: Color,
    val lensSurfaceColor: Color,
    val pressHighlightColor: Color,
    val restingRefractionHeightDp: Float,
    val restingRefractionAmountDp: Float,
    val lensRefractionHeightDp: Float,
    val lensRefractionAmountDp: Float,
    val restingChromaticAberration: Boolean,
    val lensChromaticAberration: Boolean
)

internal fun liquidGlassBarSpec(dark: Boolean): LiquidGlassBarSpec = if (dark) {
    // Smoked obsidian (清透黑晶): ultra-low fog, deep translucent surface, subtle press glow.
    LiquidGlassBarSpec(
        blurRadiusDp = 12f,
        surfaceColor = Color(0xFF0B0B0E).copy(alpha = 0.52f),
        borderColor = Color.White.copy(alpha = 0.10f),
        lensSurfaceColor = Color(0xFF16161B).copy(alpha = 0.34f),
        pressHighlightColor = Color.White.copy(alpha = 0.12f),
        restingRefractionHeightDp = 10f,
        restingRefractionAmountDp = 16f,
        lensRefractionHeightDp = 16f,
        lensRefractionAmountDp = 28f,
        restingChromaticAberration = false,
        lensChromaticAberration = true
    )
} else {
    // Crisp frosted white crystal (通透白晶).
    LiquidGlassBarSpec(
        blurRadiusDp = 16f,
        surfaceColor = Color(0xFFF8F8FA).copy(alpha = 0.62f),
        borderColor = Color.White.copy(alpha = 0.65f),
        lensSurfaceColor = Color.White.copy(alpha = 0.54f),
        pressHighlightColor = Color.White.copy(alpha = 0.28f),
        restingRefractionHeightDp = 12f,
        restingRefractionAmountDp = 18f,
        lensRefractionHeightDp = 18f,
        lensRefractionAmountDp = 30f,
        restingChromaticAberration = false,
        lensChromaticAberration = true
    )
}

/** Campora Liquid Glass bottom navigation bar built directly on `io.github.kyant0:backdrop`.
 *  Features:
 *  - Smoked obsidian dark surface with zero forced black-lift graying (both resting & pressed).
 *  - Sliding liquid lens indicator supporting tap & horizontal press-drag switching.
 *  - Subtle chromatic dispersion enabled strictly while the lens is pressed/dragged. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CampusLiquidGlassBottomBar(
    route: String,
    aiButtonSide: String = "right",
    onBounds: (Rect) -> Unit,
    onOpenAi: () -> Unit,
    compact: Boolean = false,
    onExpand: () -> Unit = {},
    onSelect: (String) -> Unit
) {
    val dark = LocalCampusDark.current
    val spec = remember(dark) { liquidGlassBarSpec(dark) }
    val backdrop = LocalLiquidGlassBackdrop.current
    val feedback = rememberCampusTapFeedback()
    val isWide = LocalConfiguration.current.screenWidthDp >= 600
    val barHeight = if (isWide) 56.dp else 64.dp
    val capsuleShape = remember { RoundedCornerShape(50) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.navigationBarsIgnoringVisibility.union(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)
                )
            )
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val aiButton: @Composable () -> Unit = {
                LiquidGlassAiButton(
                    backdrop = backdrop,
                    spec = spec,
                    dark = dark,
                    size = barHeight,
                    onClick = {
                        feedback()
                        onOpenAi()
                    }
                )
            }
            if (aiButtonSide == "left") {
                aiButton()
            }
            LiquidGlassTabBar(
                backdrop = backdrop,
                spec = spec,
                dark = dark,
                route = route,
                isWide = isWide,
                barHeight = barHeight,
                shape = capsuleShape,
                onSelect = { key ->
                    feedback()
                    onSelect(key)
                },
                modifier = Modifier
                    .weight(1f)
                    .onGloballyPositioned { onBounds(it.boundsInRoot()) }
            )
            if (aiButtonSide != "left") {
                aiButton()
            }
        }
    }
}

@Composable
private fun LiquidGlassTabBar(
    backdrop: LayerBackdrop?,
    spec: LiquidGlassBarSpec,
    dark: Boolean,
    route: String,
    isWide: Boolean,
    barHeight: androidx.compose.ui.unit.Dp,
    shape: RoundedCornerShape,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val items = destinations
    val count = items.size
    val selectedIndex = remember(route) { items.indexOfFirst { it.route == route }.coerceAtLeast(0) }

    val indicatorFraction = remember { Animatable(selectedIndex.toFloat()) }
    val pressProgress = remember { Animatable(0f) }
    var barWidthPx by remember { mutableFloatStateOf(0f) }
    var touchXFraction by remember { mutableFloatStateOf(0.5f) }
    var dragging by remember { mutableStateOf(false) }

    LaunchedEffect(selectedIndex, dragging) {
        if (!dragging) {
            indicatorFraction.animateTo(
                targetValue = selectedIndex.toFloat(),
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f)
            )
        }
    }

    val barGlassModifier = if (backdrop != null) {
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                vibrancy()
                blur(spec.blurRadiusDp * density.density)
                lens(
                    refractionHeight = spec.restingRefractionHeightDp * density.density,
                    refractionAmount = spec.restingRefractionAmountDp * density.density,
                    depthEffect = true,
                    chromaticAberration = spec.restingChromaticAberration
                )
            },
            highlight = {
                Highlight.Default.copy(
                    alpha = if (dark) 0.28f else 0.72f
                )
            },
            shadow = {
                Shadow.Default.copy(
                    alpha = if (dark) 0.45f else 0.16f
                )
            },
            onDrawSurface = {
                drawRect(spec.surfaceColor)
            }
        )
    } else {
        Modifier
            .clip(shape)
            .background(spec.surfaceColor)
    }

    val innerPaddingDp = 4.dp
    val innerPaddingPx = with(density) { innerPaddingDp.toPx() }
    val latestOnSelect by rememberUpdatedState(onSelect)

    Box(
        modifier = modifier
            .height(barHeight)
            .then(barGlassModifier)
            .border(0.75.dp, spec.borderColor, shape)
            .onSizeChanged { barWidthPx = it.width.toFloat() }
            .pointerInput(count) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val width = (size.width - innerPaddingPx * 2f).coerceAtLeast(1f)
                    val startLocalX = (down.position.x - innerPaddingPx).coerceIn(0f, width)
                    touchXFraction = (down.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val targetSlot = ((startLocalX / width) * count).toInt().coerceIn(0, count - 1)
                    dragging = true
                    scope.launch {
                        pressProgress.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 520f))
                    }
                    scope.launch {
                        indicatorFraction.animateTo(
                            targetValue = targetSlot.toFloat(),
                            animationSpec = spring(dampingRatio = 0.80f, stiffness = 520f)
                        )
                    }
                    var lastSlot = targetSlot
                    var totalDx = 0f
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            dragging = false
                            scope.launch {
                                pressProgress.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 420f))
                            }
                            scope.launch {
                                indicatorFraction.animateTo(
                                    targetValue = lastSlot.toFloat(),
                                    animationSpec = spring(dampingRatio = 0.76f, stiffness = 440f)
                                )
                            }
                            latestOnSelect(items[lastSlot].route)
                            break
                        }
                        totalDx += change.positionChange().x
                        touchXFraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        if (abs(totalDx) > 4f) {
                            val currentLocalX = (change.position.x - innerPaddingPx).coerceIn(0f, width)
                            val continuous = ((currentLocalX / width) * count - 0.5f).coerceIn(0f, (count - 1).toFloat())
                            lastSlot = continuous.roundToInt().coerceIn(0, count - 1)
                            scope.launch { indicatorFraction.snapTo(continuous) }
                            change.consume()
                        }
                    }
                }
            }
            .padding(innerPaddingDp)
    ) {
        val innerWidthPx = (barWidthPx - innerPaddingPx * 2f).coerceAtLeast(0f)
        val slotWidthPx = if (count > 0) innerWidthPx / count else 0f
        val p = pressProgress.value.coerceIn(0f, 1f)
        val lensActive = p > 0.12f

        // Sliding liquid lens indicator (purely refractive & dispersion-tinted only while pressed/dragged).
        if (slotWidthPx > 0f) {
            val lensScaleX = 1f + 0.08f * p
            val lensScaleY = 1f + 0.10f * p
            val lensGlassModifier = if (backdrop != null && lensActive) {
                Modifier.drawBackdrop(
                    backdrop = backdrop,
                    shape = { shape },
                    effects = {
                        blur(spec.blurRadiusDp * 0.55f * density.density)
                        lens(
                            refractionHeight = spec.lensRefractionHeightDp * density.density * p,
                            refractionAmount = spec.lensRefractionAmountDp * density.density * p,
                            depthEffect = true,
                            chromaticAberration = spec.lensChromaticAberration
                        )
                    },
                    highlight = {
                        Highlight.Default.copy(
                            alpha = if (dark) 0.36f * p else 0.85f * p
                        )
                    },
                    onDrawSurface = {
                        drawRect(spec.lensSurfaceColor)
                        // Subtle directional press shimmer kept strictly restrained in dark mode.
                        drawRect(
                            Brush.radialGradient(
                                colors = listOf(spec.pressHighlightColor.copy(alpha = spec.pressHighlightColor.alpha * p), Color.Transparent),
                                center = Offset(size.width * 0.5f, size.height * 0.35f),
                                radius = size.maxDimension * 0.85f
                            )
                        )
                    }
                )
            } else {
                Modifier
                    .clip(shape)
                    .background(spec.lensSurfaceColor)
                    .border(
                        width = 0.6.dp,
                        color = if (dark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.7f),
                        shape = shape
                    )
            }

            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(with(density) { slotWidthPx.toDp() })
                    .offset {
                        IntOffset(x = (indicatorFraction.value * slotWidthPx).roundToInt(), y = 0)
                    }
                    .graphicsLayer {
                        scaleX = lensScaleX
                        scaleY = lensScaleY
                    }
                    .then(lensGlassModifier)
            )
        }

        // Foreground icons & labels rendered crisply above the sliding lens.
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val activeIndex = indicatorFraction.value.roundToInt().coerceIn(0, count - 1)
            val activeInk = CampusPalette.ink(dark)
            val inactiveInk = CampusPalette.muted(dark)
            items.forEachIndexed { idx, item ->
                val isSelected = idx == activeIndex
                val fgColor = if (isSelected) activeInk else inactiveInk
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .semantics {
                            selected = (item.route == route)
                            contentDescription = item.label
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (isWide) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            BottomGlyph(
                                route = item.route,
                                selected = isSelected,
                                color = fgColor,
                                cutout = Color.Transparent,
                                modifier = Modifier.size(21.dp),
                                trueCutout = true
                            )
                            Text(
                                text = item.label,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = fgColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            BottomGlyph(
                                route = item.route,
                                selected = isSelected,
                                color = fgColor,
                                cutout = Color.Transparent,
                                modifier = Modifier.size(22.dp),
                                trueCutout = true
                            )
                            Text(
                                text = item.label,
                                fontSize = 10.5.sp,
                                lineHeight = 12.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = fgColor,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiquidGlassAiButton(
    backdrop: LayerBackdrop?,
    spec: LiquidGlassBarSpec,
    dark: Boolean,
    size: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit
) {
    val density = LocalDensity.current
    val source = rememberCampusPressSource()
    val pressed by source.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 1.06f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "aiBtnScale"
    )
    val pressGlow by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 520f),
        label = "aiBtnGlow"
    )

    val glassModifier = if (backdrop != null) {
        Modifier.drawBackdrop(
            backdrop = backdrop,
            shape = { CircleShape },
            effects = {
                vibrancy()
                blur(spec.blurRadiusDp * density.density)
                lens(
                    refractionHeight = (if (pressed) spec.lensRefractionHeightDp else spec.restingRefractionHeightDp) * density.density,
                    refractionAmount = (if (pressed) spec.lensRefractionAmountDp else spec.restingRefractionAmountDp) * density.density,
                    depthEffect = true,
                    chromaticAberration = pressed && spec.lensChromaticAberration
                )
            },
            highlight = {
                Highlight.Default.copy(
                    alpha = if (dark) 0.28f + 0.14f * pressGlow else 0.72f + 0.18f * pressGlow
                )
            },
            shadow = {
                Shadow.Default.copy(
                    alpha = if (dark) 0.45f else 0.16f
                )
            },
            onDrawSurface = {
                drawRect(spec.surfaceColor)
                if (pressGlow > 0.01f) {
                    drawRect(
                        Brush.radialGradient(
                            colors = listOf(
                                spec.pressHighlightColor.copy(alpha = spec.pressHighlightColor.alpha * pressGlow),
                                Color.Transparent
                            ),
                            center = Offset(this.size.width * 0.5f, this.size.height * 0.35f),
                            radius = this.size.maxDimension * 0.85f
                        )
                    )
                }
            }
        )
    } else {
        Modifier
            .clip(CircleShape)
            .background(spec.surfaceColor)
    }

    Box(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .then(glassModifier)
            .border(0.75.dp, spec.borderColor, CircleShape)
            .clickable(
                interactionSource = source,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .semantics { contentDescription = "AI 助手" },
        contentAlignment = Alignment.Center
    ) {
        AiSparkleIcon(color = CampusPalette.ink(dark), modifier = Modifier.size(23.dp))
    }
}
