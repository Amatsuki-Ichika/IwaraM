package io.github.amatsukiichika.iwaram.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/*
 * 排序切换的「逐卡上翻」过渡（预览 07 场景① C）：
 *   ① 点击排序项的同一帧，当前可见卡片按顺序依次上翻退场（rotateX −16°、上移 26dp、淡出，190ms，12ms/张）；
 *   ② 全部退场后由列表层跳到顶部并按新顺序重排；
 *   ③ 新顺序的顶端 8 张卡片下翻入场（rotateX 12°→0、18dp 上浮、淡入，220ms，12ms/张）。
 * 这里只负责每张卡片的局部动画；「何时开始 / 何时换序」由 LibraryScreen 编排。
 */

internal const val SORT_FLIP_OUT_MS = 190
internal const val SORT_FLIP_STAGGER_MS = 12
internal const val SORT_FLIP_IN_MS = 220
internal const val SORT_FLIP_IN_COUNT = 8

private val SortFlipOutEase = CubicBezierEasing(0.4f, 0f, 0.6f, 1f)
private val SortFlipInEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * 某张卡片本轮的有效进度：只有效果里已经按本轮 token 起跑（先 snapTo(0)）才读动画值，
 * 否则一律当作 0。上一轮切换留下的 Animatable 可能停在 1（已淡出），不屏蔽的话下一次点击的
 * 第一帧会直接按旧值把卡片画成透明 / 下倾（「点下去闪一下」），随后 snapTo 才把它拉回。
 */
internal fun sortFlipProgress(startedToken: Int, token: Int, value: Float): Float =
    if (startedToken == token) value.coerceIn(0f, 1f) else 0f

/** 排序切换过渡的共享状态：由 LibraryScreen 驱动，VideoGrid 的每张卡片读取。 */
internal class SortFlipController {
    /** 上翻退场的可见卡片顺序（itemKey → 序号）。 */
    var outOrders by mutableStateOf<Map<String, Int>>(emptyMap())
        private set
    var outActive by mutableStateOf(false)
        private set
    var inActive by mutableStateOf(false)
        private set
    var outToken by mutableIntStateOf(0)
        private set
    var inToken by mutableIntStateOf(0)
        private set

    fun startOut(visibleKeysInOrder: List<String>) {
        outOrders = visibleKeysInOrder.withIndex().associate { it.value to it.index }
        outActive = true
        inActive = false
        outToken++
    }

    fun startIn() {
        outOrders = emptyMap()
        outActive = false
        inActive = true
        inToken++
    }

    fun finish() {
        outActive = false
        inActive = false
        outOrders = emptyMap()
    }
}

/** 单张卡片的逐卡上翻包装；[index] 是新列表里的位置（决定下翻入场的先后与 8 张上限）。 */
@Composable
internal fun SortFlipCard(
    controller: SortFlipController,
    itemKey: String,
    index: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val out = remember(itemKey) { Animatable(0f) }
    val inP = remember(itemKey) { Animatable(0f) }
    val startedOutToken = remember(itemKey) { mutableIntStateOf(-1) }
    val startedInToken = remember(itemKey) { mutableIntStateOf(-1) }

    LaunchedEffect(controller.outToken) {
        if (!controller.outActive) return@LaunchedEffect
        val order = controller.outOrders[itemKey] ?: return@LaunchedEffect
        out.snapTo(0f)
        // 先 snapTo(0) 再认本轮 token：在此之前（含点击第一帧）按 0 画，不会读到上一轮停在 1 的旧值。
        startedOutToken.intValue = controller.outToken
        delay(order.toLong() * SORT_FLIP_STAGGER_MS)
        out.animateTo(1f, tween(SORT_FLIP_OUT_MS, easing = SortFlipOutEase))
    }
    LaunchedEffect(controller.inToken) {
        if (!controller.inActive) return@LaunchedEffect
        if (index >= SORT_FLIP_IN_COUNT) return@LaunchedEffect
        inP.snapTo(0f)
        delay(index.toLong() * SORT_FLIP_STAGGER_MS)
        startedInToken.intValue = controller.inToken
        inP.animateTo(1f, tween(SORT_FLIP_IN_MS, easing = SortFlipInEase))
    }

    val useOut = controller.outActive && controller.outOrders.containsKey(itemKey)
    val useIn = controller.inActive && index < SORT_FLIP_IN_COUNT
    Box(
        modifier.graphicsLayer {
            // 透视距离：Compose 默认 8f 在卡片尺寸下透视过陡（翻一下就「塌」），取常见翻牌档 12 × density。
            cameraDistance = 12f * density
            if (useOut) {
                val p = sortFlipProgress(startedOutToken.intValue, controller.outToken, out.value)
                rotationX = -16f * p
                translationY = -26.dp.toPx() * p
                alpha = 1f - p
            } else if (useIn) {
                // 本轮入场开始前保持首帧（隐藏 + 下倾），避免换序后的新卡片先闪一帧。
                val p = sortFlipProgress(startedInToken.intValue, controller.inToken, inP.value)
                rotationX = 12f * (1f - p)
                translationY = 18.dp.toPx() * (1f - p)
                alpha = p
            } else {
                rotationX = 0f
                translationY = 0f
                alpha = 1f
            }
        }
    ) { content() }
}
