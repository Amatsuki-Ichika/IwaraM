package io.github.amatsukiichika.iwaram.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max

/**
 * 统一文字过渡（流焦 Flow）。
 * 顶栏标题「本地 / Iwara / 我的」、药丸标签 3 ↔ 4、排序 chip 文案共用同一套：
 * 旧字沿切换方向水平拖糊淡出（0–135ms），新字从反方向带糊落焦（40–240ms），
 * 外层宽度在旧 / 新文字测量宽度间插值（0–235ms）。
 *
 * 进度由 [Animatable] 驱动（0→1 线性时间轴），层状态再按毫秒节点与缓动函数换算：
 * 不能用 `updateTransition { if (state == targetState) 1f else 0f }` —— 该写法在静止态
 * 目标值已是 1，文案变化时新目标值仍是 1，动画不会启动。
 */

private val MotionEnterEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val MotionExitEase = CubicBezierEasing(0.55f, 0f, 0.9f, 0.55f)

/** 流焦时间轴（毫秒）。 */
internal const val FLOW_EXIT_MS = 135
internal const val FLOW_ENTER_START_MS = 40
internal const val FLOW_ENTER_MS = 200
internal const val FLOW_WIDTH_MS = 235
internal const val FLOW_TOTAL_MS = 240

/** 一次完整文字交换的总时长（含调用方延迟；纯函数，可单测）。 */
internal fun textMotionTotalMs(startDelayMillis: Int = 0): Int = FLOW_TOTAL_MS + startDelayMillis

/** 单层文字在过渡中的绘制状态；x 为像素，blurX / blurY 为 dp。 */
private data class LayerState(
    val alpha: Float,
    val x: Float = 0f,
    val scale: Float = 1f,
    val blurX: Float = 0f,
    val blurY: Float = 0f
)

/** 某一段在 [startMs] 开始、持续 [durMs] 的缓动进度（0..1）。 */
private fun phase(elapsedMs: Float, startMs: Float, durMs: Float, ease: Easing): Float =
    ease.transform(((elapsedMs - startMs) / durMs).coerceIn(0f, 1f))

/** 某段进度在 [elapsedMs] 处的瞬时速度（进度 / 秒），用于速度驱动的动态模糊。 */
private fun phaseVelocityPerSec(elapsedMs: Float, startMs: Float, durMs: Float, ease: Easing): Float {
    val h = 0.5f
    val a = phase(elapsedMs - h, startMs, durMs, ease)
    val b = phase(elapsedMs + h, startMs, durMs, ease)
    return (b - a) / (2f * h) * 1000f
}

/** 文字横向位移（dp）。 */
private const val FLOW_SHIFT_DP = 9f

/** 旧字 / 新字最大动态模糊半径（dp）。 */
private const val FLOW_OLD_MAX_BLUR_DP = 6f
private const val FLOW_NEW_MAX_BLUR_DP = 7f

/** 达到最大动态模糊的参考横向速度（dp/s）：慢速 / 静止不模糊。 */
private const val FLOW_FULL_SPEED_DP_PER_S = 200f

/**
 * 统一文字过渡原语（流焦）。
 *
 * @param text 目标文案；变化时从上一文案过渡到新文案（首次组合直接静止显示）
 * @param modifier 外层修饰（药丸槽传 fillMaxSize，标题 / 排序 chip 留空）
 * @param style 文字样式（同时用于测量宽度）
 * @param color 文字颜色
 * @param align 外层 Box 对齐（药丸用 Center，标题 / 排序 chip 用 CenterStart）
 * @param animateWidth true = 外层宽度在旧 / 新文字测量宽度间插值（标题、排序 chip）；
 *   false = 宽度由 modifier 决定（药丸槽固定一格宽）
 * @param clipSwapCapsule true = 过渡期间把标签区域按胶囊圆角裁切（排序 chip：
 *   旧字在箭头左侧柔和消失、新字从右侧进入，且模糊不被矩形层切边；静止时不裁）
 * @param direction +1 新字从右侧来、旧字向左退；-1 镜像
 * @param directionKey 非空时由它推导方向（如 tab.ordinal）：新 key ≥ 旧 key 为 +1，否则 -1；
 *   方向在文案变化那一帧固定，逐帧重组不会翻转
 * @param startDelayMillis 过渡整体延后（药丸行第 4 格错峰用）
 */
@Composable
internal fun MotionText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = LocalContentColor.current,
    align: Alignment = Alignment.Center,
    animateWidth: Boolean = false,
    clipSwapCapsule: Boolean = false,
    direction: Int = 1,
    directionKey: Int? = null,
    startDelayMillis: Int = 0
) {
    // 当前画面上的「旧文案 → 新文案」与线性时间轴进度（1 = 静止）。
    var oldText by remember { mutableStateOf(text) }
    var newText by remember { mutableStateOf(text) }
    val progress = remember { Animatable(1f) }
    var totalMs by remember { mutableIntStateOf(0) }
    var dir by remember { mutableIntStateOf(direction) }
    val prevKey = remember { intArrayOf(directionKey ?: 0) }
    val changed = oldText != newText

    LaunchedEffect(text) {
        if (text == newText) return@LaunchedEffect
        val from = newText
        val nextDir = if (directionKey == null) {
            direction
        } else {
            val d = if (directionKey >= prevKey[0]) 1 else -1
            prevKey[0] = directionKey
            d
        }
        // 先归零再换文案：避免先以旧进度（1）闪一帧新文案。
        progress.snapTo(0f)
        dir = nextDir
        oldText = from
        newText = text
        totalMs = textMotionTotalMs(startDelayMillis)
        progress.animateTo(1f, tween(totalMs, easing = LinearEasing))
        // 落定：折叠回单个静态 Text。
        oldText = text
    }

    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val oldLayout = remember(oldText, style, density) {
        measurer.measure(AnnotatedString(oldText), style = style, maxLines = 1, softWrap = false)
    }
    val newLayout = remember(newText, style, density) {
        measurer.measure(AnnotatedString(newText), style = style, maxLines = 1, softWrap = false)
    }
    val oldWidthPx = oldLayout.size.width.toFloat()
    val newWidthPx = newLayout.size.width.toFloat()

    // 当前帧的时间位置（毫秒，已扣掉调用方延迟）；静止时取总值即可。
    val elapsedMs = if (changed) progress.value * totalMs - startDelayMillis else totalMs.toFloat()
    val widthProgress = phase(elapsedMs, 0f, FLOW_WIDTH_MS.toFloat(), MotionEnterEase)
    val oldProgress = phase(elapsedMs, 0f, FLOW_EXIT_MS.toFloat(), MotionExitEase)
    val newProgress = phase(
        elapsedMs,
        FLOW_ENTER_START_MS.toFloat(),
        FLOW_ENTER_MS.toFloat(),
        MotionEnterEase
    )

    val widthPx = oldWidthPx + (newWidthPx - oldWidthPx) * widthProgress
    val widthDp = with(density) { widthPx.coerceAtLeast(1f).toDp() }
    val textHeightDp = with(density) { max(oldLayout.size.height, newLayout.size.height).toDp() }
    // 排序 chip：裁切盒至少撑到胶囊整高（32dp），给模糊光晕留出上下余量；
    // 只按文字行高裁会把光晕上下各切一条直线。
    val heightDp = if (clipSwapCapsule) maxOf(textHeightDp, 32.dp) else textHeightDp
    val sizeModifier = if (animateWidth) Modifier.width(widthDp).height(heightDp) else Modifier
    val clipModifier = if (clipSwapCapsule) {
        Modifier.graphicsLayer {
            shape = RoundedCornerShape(50)
            clip = changed
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier.then(sizeModifier).then(clipModifier),
        contentAlignment = align
    ) {
        if (!changed) {
            Text(
                text = newText,
                style = style,
                color = color,
                maxLines = 1,
                softWrap = false
            )
        } else {
            val shift9 = with(density) { 9.dp.toPx() }
            // 速度驱动动态模糊：按当前横向位移的瞬时速度换算，慢速 / 静止时模糊为 0。
            val oldSpeed = abs(
                FLOW_SHIFT_DP * phaseVelocityPerSec(elapsedMs, 0f, FLOW_EXIT_MS.toFloat(), MotionExitEase)
            )
            val newSpeed = abs(
                FLOW_SHIFT_DP * phaseVelocityPerSec(
                    elapsedMs,
                    FLOW_ENTER_START_MS.toFloat(),
                    FLOW_ENTER_MS.toFloat(),
                    MotionEnterEase
                )
            )
            val oldBlurX = motionBlurDp(oldSpeed, FLOW_OLD_MAX_BLUR_DP, FLOW_FULL_SPEED_DP_PER_S)
            val newBlurX = motionBlurDp(newSpeed, FLOW_NEW_MAX_BLUR_DP, FLOW_FULL_SPEED_DP_PER_S)
            val oldState = LayerState(
                alpha = 1f - oldProgress,
                x = -dir * shift9 * oldProgress,
                scale = 1f - 0.015f * oldProgress,
                blurX = oldBlurX,
                blurY = oldBlurX / FLOW_OLD_MAX_BLUR_DP
            )
            val newState = LayerState(
                alpha = newProgress,
                x = dir * shift9 * (1f - newProgress),
                scale = 0.985f + 0.015f * newProgress,
                blurX = newBlurX,
                blurY = newBlurX / FLOW_NEW_MAX_BLUR_DP * 1.2f
            )
            val horizontalAlign = horizontalAlignFor(align)
            MotionLayer(oldText, style, color, oldState, horizontalAlign, unboundedWidth = animateWidth)
            MotionLayer(newText, style, color, newState, horizontalAlign, unboundedWidth = animateWidth)
        }
    }
}

private fun horizontalAlignFor(align: Alignment): Alignment.Horizontal = when (align) {
    Alignment.Center -> Alignment.CenterHorizontally
    Alignment.CenterEnd, Alignment.TopEnd, Alignment.BottomEnd -> Alignment.End
    else -> Alignment.Start
}

@Composable
private fun MotionLayer(
    text: String,
    style: TextStyle,
    color: Color,
    state: LayerState,
    horizontalAlign: Alignment.Horizontal,
    unboundedWidth: Boolean
) {
    val blurX = state.blurX.dp
    val blurY = state.blurY.dp
    val blurModifier = if (blurX > 0.02.dp || blurY > 0.02.dp) {
        Modifier.blur(blurX, blurY, BlurredEdgeTreatment.Unbounded)
    } else {
        Modifier
    }
    Text(
        text = text,
        style = style,
        color = color,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .then(
                if (unboundedWidth) {
                    Modifier.wrapContentWidth(horizontalAlign, unbounded = true)
                } else {
                    Modifier
                }
            )
            .graphicsLayer {
                alpha = state.alpha
                translationX = state.x
                scaleX = state.scale
                scaleY = state.scale
            }
            .then(blurModifier)
    )
}
