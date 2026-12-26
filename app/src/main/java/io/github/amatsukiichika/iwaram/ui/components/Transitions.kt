package io.github.amatsukiichika.iwaram.ui.components

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/**
 * 横滑切页的统一转场规格（把多处重复的 slide+fade 收口到一处）。
 * 动画参数与既有实现一致（进 = 300ms 滑入 + 220ms 淡入，出 = 300ms 滑出 + 220ms 淡出），
 * 只把"方向怎么算"留给调用方 —— 各页的状态形态不同（enum.ordinal / 自定义 index / Comparable）。
 */
internal fun <T> horizontalSlideSpec(
    dirOf: (target: T, initial: T) -> Int
): AnimatedContentTransitionScope<T>.() -> ContentTransform = {
    val dir = dirOf(targetState, initialState)
    (slideInHorizontally(tween(300)) { full -> dir * full } + fadeIn(tween(220))) togetherWith
        (slideOutHorizontally(tween(300)) { full -> -dir * full } + fadeOut(tween(220)))
}

/** 固定页面切换（轻移 · 标准 · 标准）的时长与缓动。 */
private const val PAGE_EXIT_MS = 110
private const val PAGE_ENTER_MS = 250
private const val PAGE_ENTER_DELAY_MS = 80
private val PAGE_SHIFT = 14.dp
private val PageEnterEase = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private val PageExitEase = CubicBezierEasing(0.3f, 0f, 1f, 1f)

/**
 * 主 tab / 内部分段共用的切页转场（固定为「轻移 · 标准 · 标准」）。
 *
 * 旧页 110ms 向反方向轻移 14dp、缩到 0.992 并淡出（退出曲线）；
 * 80ms 后新页从切换方向 14dp 外滑回并淡入（250ms，进入曲线）。
 * - [dirOf] = +1 表示向右切（新页从右侧来），-1 镜像；
 * - 旧页与新页通过 [PageSurface] 各自铺不透明页面底色，旧页不再透出来叠成重影；
 * - 顶栏与底栏不在这里动。
 */
internal fun <T> pageSwitchSpec(
    density: Density,
    dirOf: (target: T, initial: T) -> Int
): AnimatedContentTransitionScope<T>.() -> ContentTransform = {
    val dir = dirOf(targetState, initialState)
    val shiftPx = with(density) { PAGE_SHIFT.roundToPx() }
    (slideInHorizontally(
        tween(PAGE_ENTER_MS, delayMillis = PAGE_ENTER_DELAY_MS, easing = PageEnterEase)
    ) { dir * shiftPx } +
        scaleIn(
            tween(PAGE_ENTER_MS, delayMillis = PAGE_ENTER_DELAY_MS, easing = PageEnterEase),
            initialScale = 0.99f
        ) +
        fadeIn(tween(PAGE_ENTER_MS, delayMillis = PAGE_ENTER_DELAY_MS, easing = PageEnterEase))) togetherWith
        (slideOutHorizontally(tween(PAGE_EXIT_MS, easing = PageExitEase)) { -dir * shiftPx } +
            scaleOut(tween(PAGE_EXIT_MS, easing = PageExitEase), targetScale = 0.992f) +
            fadeOut(tween(PAGE_EXIT_MS, easing = PageExitEase)))
}

/**
 * 切页内容页的统一外壳：每页先铺不透明页面底色（与 Scaffold 同色）——两页都透明时
 * 过渡期间卡片会互相透出来叠成重影；同时把进入页压在退场页之上（zIndex）。
 */
@Composable
internal fun AnimatedVisibilityScope.PageSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val exiting = transition.targetState == EnterExitState.PostExit
    Box(
        modifier
            .fillMaxSize()
            .zIndex(if (exiting) 0f else 1f)
            .background(MaterialTheme.colorScheme.background)
    ) {
        content()
    }
}
