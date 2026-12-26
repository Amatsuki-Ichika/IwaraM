package io.github.amatsukiichika.iwaram.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 药丸选择共享模块（固定药丸选择条 [PillSelector]、顶栏药丸行与主页悬浮底栏共用）：
 * - [PillIndicatorState]：持有指示器动画（旧框 → 新框按 [pillIndicatorFrame] 的浮掠逐帧换算、
 *   拖动中直接跟随手指框、松手后从手指位置滑回目标）；
 * - [PillIndicatorBox]：把当前帧画成高亮框（只在自身重组，不带动父组件）；
 * - [Modifier.pillDragSelect]：拖动选中（按住整条拖动 → 跨段悬停带死区与触觉 → 松手提交），
 *   固定药丸条、顶栏药丸行与悬浮底栏共用同一套命中 / 死区 / 触觉逻辑
 *   （悬浮底栏额外的整条形变仍归底栏自己）。
 */

/** 某一帧指示器所在框（dp，相对药丸容器左上角）。 */
@Stable
internal class PillIndicatorState {

    private val progress = Animatable(1f)
    private var from by mutableStateOf<PillBox?>(null)
    private var to by mutableStateOf<PillBox?>(null)
    private var dragFrame by mutableStateOf<PillBox?>(null)
    private val totalMs = pillMotionTotalMs()

    /** 当前是否在拖动跟手（拖动中不跑切换动效）。 */
    val dragging: Boolean get() = dragFrame != null

    /** 选中段变化时调用（Compose 的 LaunchedEffect 里）：从当前帧位置浮掠过渡到 [target]。 */
    suspend fun animateTo(target: PillBox) {
        val end = to
        if (end == null) {
            // 首次落位不动画（bounds 布局之后才有，否则会从 0 放大出来）。
            from = target
            to = target
            progress.snapTo(1f)
            return
        }
        if (end == target) return
        // 上一轮没播完就改选：从当前帧的框接着走，避免跳回旧目标。
        val start = currentFrameBox() ?: end
        from = start
        to = target
        progress.snapTo(0f)
        progress.animateTo(1f, tween(totalMs, easing = LinearEasing))
        from = target
    }

    /** 开始拖动：指示器由 [frame] 直接跟随手指（不补间）。 */
    fun beginDrag(frame: PillBox) {
        dragFrame = frame
    }

    /** 拖动中更新手指位置对应的框。 */
    fun updateDrag(frame: PillBox) {
        if (dragFrame != null) dragFrame = frame
    }

    /**
     * 松手 / 取消：从拖动最后一帧 [start] 浮掠到 [target]（通常为目标段位）。
     * 动画在 [scope] 里跑，不阻塞手势回调。
     */
    fun endDrag(start: PillBox, target: PillBox, scope: CoroutineScope) {
        dragFrame = null
        from = start
        to = target
        scope.launch {
            if (start == target) {
                progress.snapTo(1f)
                return@launch
            }
            progress.snapTo(0f)
            progress.animateTo(1f, tween(totalMs, easing = LinearEasing))
            from = target
        }
    }

    /** 当前拖动框（没有拖动时为 null）。 */
    fun dragBox(): PillBox? = dragFrame

    /** 当前要画的帧（在子 composable 里读，每帧只重组高亮框本身）。 */
    internal fun frame(): PillFrame {
        dragFrame?.let { return PillFrame(it.x, it.y, it.w, it.h) }
        val f = from
        val t = to
        if (f == null || t == null) return PillFrame(0f, 0f, 0f, 0f, alpha = 0f)
        return pillIndicatorFrame(f, t, progress.value)
    }

    private fun currentFrameBox(): PillBox? {
        val f = from ?: return null
        val t = to ?: return null
        val fr = pillIndicatorFrame(f, t, progress.value)
        return PillBox(fr.x, fr.y, fr.w, fr.h)
    }
}

/** 指示器高亮框：读 [PillIndicatorState.frame]（只在本组件内读 → 动画期间只重组这个小盒）。 */
@Composable
internal fun PillIndicatorBox(
    state: PillIndicatorState,
    cornerRadius: Dp,
    color: Color,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val frame = state.frame()
    val blurX = frame.blurX.dp
    val blurY = frame.blurY.dp
    val xPx = with(density) { frame.x.dp.roundToPx() }
    val yPx = with(density) { frame.y.dp.roundToPx() }
    Box(
        modifier = modifier
            .offset { IntOffset(xPx, yPx) }
            .width(with(density) { frame.w.coerceAtLeast(0.1f).dp })
            .height(with(density) { frame.h.coerceAtLeast(0.1f).dp })
            .graphicsLayer {
                alpha = frame.alpha
                scaleX = frame.scaleX
                scaleY = frame.scaleY
            }
            .then(
                if (blurX > 0.02.dp || blurY > 0.02.dp) {
                    // 方向性动态模糊：横向滑动只拖糊 X，静止 / 慢速时两者都是 0。
                    Modifier.blur(blurX, blurY, BlurredEdgeTreatment.Unbounded)
                } else {
                    Modifier
                }
            )
            .clip(RoundedCornerShape(cornerRadius))
            .background(color)
    )
}

/* ---------- 拖动命中（纯函数，单测见 PillSelectorMotionTest） ---------- */

/**
 * 指示器中心 [centerX]（dp）落在哪个分段；跨段边界不足 [deadZoneDp] 时不切段（保持 [current]）。
 * 越界时夹到首 / 末段；空列表返回 -1。
 */
internal fun pillHitIndex(
    centerX: Float,
    boxes: List<PillBox>,
    deadZoneDp: Float,
    current: Int
): Int {
    if (boxes.isEmpty()) return -1
    var idx = boxes.indexOfFirst { centerX >= it.x && centerX <= it.x + it.w }
    if (idx < 0) idx = if (centerX < boxes.first().x) 0 else boxes.lastIndex
    if (idx == current) return current
    if (current in boxes.indices && abs(idx - current) == 1) {
        val box = boxes[idx]
        // 跨段死区以真正跨过的那条边界为基准：向右跨 = 目标段左缘，向左跨 = 目标段右缘。
        val boundary = if (idx > current) box.x else box.x + box.w
        if (abs(centerX - boundary) < deadZoneDp) return current
    }
    return idx
}

/** 把指示器中心夹在首段左缘与末段右缘之间（保证整宽留在分段范围内）。 */
internal fun clampPillCenter(centerX: Float, boxes: List<PillBox>, width: Float): Float {
    if (boxes.isEmpty()) return centerX
    val minC = boxes.first().x + width / 2f
    val maxC = boxes.last().x + boxes.last().w - width / 2f
    return if (minC <= maxC) centerX.coerceIn(minC, maxC) else (minC + maxC) / 2f
}

/**
 * 共享拖选手势：
 * - [boxes] 各段框（px，相对手势节点左上角）；
 * - [currentIndex] 当前选中段（相对拖动模式下的起点）；
 * - [direct] true = 指示器中心直接跟手指（悬浮底栏）；false = 以选中段中心为基准、按手指位移平移（固定药丸条拖动）；
 * - [deadZoneDp] 跨段死区；
 * - 跨段时发一次 TextHandleMove 触觉。
 * 回调里的 centerX 是 px（调用方按 density 自己换算成 dp / 段框）。
 *
 * 手势在 **Initial 阶段** 观察：子项本身的 clickable / selectable 会在 Main 阶段吃掉按下 / 拖动，
 * 挂在父层 Main 阶段的 detector 抢不到；这里按下时不消费（点按仍交给子项），
 * 手指横向越过触摸阈值后才消费并开始拖动 —— 同时阻止子项误触发点击、也不抢纵向列表滚动。
 */
@Composable
internal fun Modifier.pillDragSelect(
    boxes: () -> List<PillBox>,
    currentIndex: () -> Int,
    enabled: Boolean = true,
    direct: Boolean = false,
    deadZoneDp: Float = 4f,
    haptic: HapticFeedback? = null,
    onDragStart: (centerX: Float, hoverIndex: Int) -> Unit,
    onDragMove: (centerX: Float, hoverIndex: Int, dxPx: Float, dyPx: Float) -> Unit,
    onDragEnd: (hoverIndex: Int) -> Unit,
    onDragCancel: () -> Unit
): Modifier {
    val boxesNow by rememberUpdatedState(boxes)
    val currentNow by rememberUpdatedState(currentIndex)
    val onStartNow by rememberUpdatedState(onDragStart)
    val onMoveNow by rememberUpdatedState(onDragMove)
    val onEndNow by rememberUpdatedState(onDragEnd)
    val onCancelNow by rememberUpdatedState(onDragCancel)
    return pointerInput(enabled, direct, deadZoneDp) {
        if (!enabled) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val pointerId = down.id
            val startX = down.position.x
            var active = false
            var abandoned = false
            var finished = false
            var hover = -1
            var startCenter = 0f
            var lastX = down.position.x
            var lastY = down.position.y
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                    if (!change.pressed) {
                        if (active) {
                            change.consume()
                            active = false
                            finished = true
                            onEndNow(hover)
                        }
                        break
                    }
                    val dxFromDown = change.position.x - startX
                    val dyFromDown = change.position.y - down.position.y
                    if (!active) {
                        if (abandoned) continue
                        // 纵向为主的滑动让给列表滚动，不抢手势。
                        if (abs(dyFromDown) > viewConfiguration.touchSlop &&
                            abs(dyFromDown) > abs(dxFromDown)
                        ) {
                            abandoned = true
                            continue
                        }
                        if (abs(dxFromDown) <= viewConfiguration.touchSlop) continue
                        val list = boxesNow()
                        if (list.isEmpty()) {
                            abandoned = true
                            continue
                        }
                        val idx = currentNow().coerceIn(0, list.lastIndex)
                        hover = if (direct) {
                            val hit = pillHitIndex(down.position.x, list, 0f, -1)
                            if (hit >= 0) hit else idx
                        } else {
                            idx
                        }
                        val width = list.getOrNull(hover)?.w ?: list[idx].w
                        val rawCenter = if (direct) down.position.x else list[idx].x + list[idx].w / 2f
                        startCenter = clampPillCenter(rawCenter, list, width)
                        active = true
                        change.consume()
                        onStartNow(startCenter, hover)
                        // 越过阈值的第一帧也立刻上报位移，跟手不丢一段。
                        val rawNow = if (direct) change.position.x else startCenter + dxFromDown
                        val candidate = pillHitIndex(rawNow, list, deadZoneDp * density, hover)
                        if (candidate != hover) {
                            hover = candidate
                            haptic?.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        val wNow = list.getOrNull(hover)?.w ?: width
                        onMoveNow(
                            clampPillCenter(rawNow, list, wNow),
                            hover,
                            change.position.x - lastX,
                            change.position.y - lastY
                        )
                        lastX = change.position.x
                        lastY = change.position.y
                        continue
                    }
                    change.consume()
                    val list = boxesNow()
                    if (list.isEmpty()) {
                        active = false
                        finished = true
                        onCancelNow()
                        break
                    }
                    val rawCenter = if (direct) change.position.x else startCenter + dxFromDown
                    val candidate = pillHitIndex(rawCenter, list, deadZoneDp * density, hover)
                    if (candidate != hover) {
                        hover = candidate
                        haptic?.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    val width = list.getOrNull(hover)?.w ?: 0f
                    onMoveNow(
                        clampPillCenter(rawCenter, list, width),
                        hover,
                        change.position.x - lastX,
                        change.position.y - lastY
                    )
                    lastX = change.position.x
                    lastY = change.position.y
                }
            } finally {
                if (active && !finished) onCancelNow()
            }
        }
    }
}
