package cn.campora.app.feature.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Keep page animations and in-flight jobs scoped to a single school and tab visit. */
@Composable
internal fun rememberDailyNavigation(channels: List<DailyDestination>): DailyNavigation {
    val latest by rememberUpdatedState(channels)
    val pager = rememberPagerState { latest.size.coerceAtLeast(1) }
    val scope = rememberCoroutineScope()
    val navigation = remember(pager, scope) { DailyNavigation(pager, scope) }
    LaunchedEffect(navigation, channels) {
        navigation.reset()
        val last = (channels.size - 1).coerceAtLeast(0)
        if (pager.currentPage > last) pager.scrollToPage(last)
    }
    LaunchedEffect(navigation) {
        pager.interactionSource.interactions.collect {
            if (it is DragInteraction.Start) navigation.reset()
        }
    }
    return navigation
}

internal class DailyNavigation(val pager: PagerState, private val scope: CoroutineScope) {
    private var jump: Job? = null
    private val fade = Animatable(1f)
    private val indicator = Animatable(0f)
    private var overridePosition by mutableStateOf(false)

    val alpha get() = fade.value
    val position get() = if (overridePosition) indicator.value
        else pager.currentPage + pager.currentPageOffsetFraction

    suspend fun reset() {
        jump?.cancel()
        overridePosition = false
        fade.snapTo(1f)
    }

    fun returnToFirst() {
        jump?.cancel()
        overridePosition = false
        pager.requestScrollToPage(0)
        jump = scope.launch { fade.snapTo(1f) }
    }

    fun select(page: Int) {
        val last = (pager.pageCount - 1).coerceAtLeast(0)
        val target = page.coerceIn(0, last)
        val current = pager.currentPage.coerceIn(0, last)
        jump?.cancel()
        if (target == current && abs(pager.currentPageOffsetFraction) < 0.01f) {
            overridePosition = false
            if (pager.isScrollInProgress || pager.currentPageOffsetFraction != 0f) {
                pager.requestScrollToPage(target)
            }
            jump = scope.launch { fade.snapTo(1f) }
            return
        }
        jump = scope.launch {
            if (abs(target - current) <= 1) {
                overridePosition = false
                fade.snapTo(1f)
                pager.animateScrollToPage(target)
            } else {
                val start = position.coerceIn(0f, last.toFloat())
                overridePosition = true
                indicator.snapTo(start)
                val slide = launch {
                    indicator.animateTo(target.toFloat(), tween(220, easing = FastOutSlowInEasing))
                }
                fade.animateTo(0f, tween(95, easing = FastOutSlowInEasing))
                pager.scrollToPage(target)
                fade.animateTo(1f, tween(145, easing = FastOutSlowInEasing))
                slide.join()
                overridePosition = false
            }
        }
    }
}
