package io.github.amatsukiichika.iwaram.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 单个分段：[key] 是唯一标识（Int 下标 / 枚举均可），[label] 仅作默认文本内容。 */
data class PillSegment<T>(val key: T, val label: String)

/** 分段在某帧的位置与尺寸（dp）——全仓库仅此一份。 */
private data class PillSegmentBounds(val x: Dp, val y: Dp, val w: Dp, val h: Dp)

private fun PillSegmentBounds.toPillBox(): PillBox =
    PillBox(x.value, y.value, w.value, h.value)

/**
 * 分段药丸滑块的**唯一**实现（固定式，非悬浮）：内部机制 = onGloballyPositioned 记录每段 bounds +
 * 共享模块 [PillIndicatorState]（浮掠 + 速度驱动动态模糊）；
 * 与主页底栏共用同一套拖选逻辑 [Modifier.pillDragSelect]：按住高亮框（或行内）拖动，
 * 高亮框跟着手指跨段移动（带 4dp 死区与跨段触觉），松手浮掠到目标段并提交选择。
 * 固定药丸条不带悬浮底栏那套整条拉伸形变。
 *
 * 各调用点的差异都由下面的参数表达，调用处须原样传各自现值，**不得**在本组件外再手写滑块：
 * - [cornerRadius]：50.dp（药丸形）或 16.dp（圆角矩形）；
 * - [evenWeight]：true = 各段 weight(1f) 均分撑满；false = 按 [rowArrangement] 排布、内容自适应宽；
 * - [rowModifier]/[rowArrangement]/[rowVerticalAlignment]：内层 Row（SpaceEvenly / spacedBy 等）；
 * - [segmentMinWidth]/[segmentPadding]：段的尺寸约束；
 * - [segmentContent]：段内容，默认 labelLarge 文本（选中 primary / 未选中 onSurfaceVariant，颜色 180ms 过渡）。
 */
@Composable
fun <T> PillSelector(
    segments: List<PillSegment<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    rowModifier: Modifier = Modifier.fillMaxWidth(),
    rowArrangement: Arrangement.Horizontal = Arrangement.Start,
    rowVerticalAlignment: Alignment.Vertical = Alignment.Top,
    cornerRadius: Dp = 50.dp,
    evenWeight: Boolean = false,
    segmentMinWidth: Dp? = null,
    segmentPadding: PaddingValues = PaddingValues(vertical = 8.dp),
    segmentContent: @Composable (PillSegment<T>, Boolean) -> Unit = { seg, isSelected ->
        val color by animateColorAsState(
            targetValue = if (isSelected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            animationSpec = tween(180),
            label = "pillSegmentColor"
        )
        val style = MaterialTheme.typography.labelLarge
        // 英文标签更长（如 Landscape / Subscribed）：放不下时逐级缩小字号而不是截成省略号。
        // style 不含颜色（颜色走 ColorProducer），选中色淡入不会触发 autoSize 重新量字。
        BasicText(
            text = seg.label,
            style = style,
            color = { color },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(
                minFontSize = 10.sp,
                maxFontSize = style.fontSize,
                stepSize = 0.5.sp
            )
        )
    }
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val bounds = remember { mutableStateMapOf<T, PillSegmentBounds>() }
    val indicator = remember { PillIndicatorState() }
    val selectedIndex = segments.indexOfFirst { it.key == selected }
    val target = bounds[selected]?.toPillBox()

    // 选中段变化：让共享指示器从当前帧位置浮掠到新目标。
    LaunchedEffect(target) {
        target?.let { indicator.animateTo(it) }
    }

    // 拖动状态：拖动中高亮跟手指（hoverIndex），松手提交选中段。
    var dragging by remember { mutableStateOf(false) }
    var hoverIndex by remember { mutableIntStateOf(-1) }
    val activeIndex = if (dragging && hoverIndex in segments.indices) hoverIndex else selectedIndex

    fun dragBoxesPx(): List<PillBox> {
        val d = density.density
        return segments.mapNotNull { seg ->
            bounds[seg.key]?.let { b ->
                PillBox(b.x.value * d, b.y.value * d, b.w.value * d, b.h.value * d)
            }
        }
    }

    fun dragBoxFor(centerDp: Float, index: Int): PillBox? {
        val seg = segments.getOrNull(index) ?: return null
        val b = bounds[seg.key] ?: return null
        return PillBox(centerDp - b.w.value / 2f, b.y.value, b.w.value, b.h.value)
    }

    Box(modifier = modifier) {
        // 内层 Box 与 Row 原点一致（外层 modifier 的 padding 不进入手感坐标）。
        Box(
            Modifier.pillDragSelect(
                boxes = { dragBoxesPx() },
                currentIndex = { selectedIndex },
                enabled = segments.size > 1,
                direct = false,
                deadZoneDp = 4f,
                haptic = haptic,
                onDragStart = { centerPx, hover ->
                    val box = dragBoxFor(centerPx / density.density, hover)
                    if (box != null) {
                        dragging = true
                        hoverIndex = hover
                        indicator.beginDrag(box)
                    }
                },
                onDragMove = { centerPx, hover, _, _ ->
                    if (dragging) {
                        hoverIndex = hover
                        dragBoxFor(centerPx / density.density, hover)?.let { indicator.updateDrag(it) }
                    }
                },
                onDragEnd = { hit ->
                    if (dragging) {
                        dragging = false
                        hoverIndex = -1
                        val start = indicator.dragBox()
                        val hitSeg = segments.getOrNull(hit)
                        val hitBox = hitSeg?.let { bounds[it.key]?.toPillBox() }
                        if (start != null && hitBox != null) {
                            indicator.endDrag(start, hitBox, scope)
                        }
                        if (hitSeg != null && hit != selectedIndex) onSelect(hitSeg.key)
                    }
                },
                onDragCancel = {
                    if (dragging) {
                        dragging = false
                        hoverIndex = -1
                        val start = indicator.dragBox()
                        if (start != null && target != null) {
                            indicator.endDrag(start, target, scope)
                        }
                    }
                }
            )
        ) {
            PillIndicatorBox(
                state = indicator,
                cornerRadius = cornerRadius,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
            )
            Row(
                modifier = rowModifier.selectableGroup(),
                horizontalArrangement = rowArrangement,
                verticalAlignment = rowVerticalAlignment
            ) {
                segments.forEachIndexed { index, seg ->
                    val isSelected = seg.key == selected
                    val isActive = index == activeIndex
                    // 修饰符链序：weight（可选）→ minWidth（可选）→ 测量 → clip → selectable → padding。
                    var segModifier: Modifier = if (evenWeight) Modifier.weight(1f) else Modifier
                    if (segmentMinWidth != null) {
                        segModifier = segModifier.defaultMinSize(minWidth = segmentMinWidth)
                    }
                    segModifier = segModifier
                        .onGloballyPositioned { coords ->
                            val pos = coords.positionInParent()
                            bounds[seg.key] = PillSegmentBounds(
                                (pos.x / density.density).dp,
                                (pos.y / density.density).dp,
                                (coords.size.width / density.density).dp,
                                (coords.size.height / density.density).dp
                            )
                        }
                        .clip(RoundedCornerShape(cornerRadius))
                        // 单选：选中态下发给无障碍服务（Role.RadioButton）；按下反馈由高亮框的指示器动效承担，
                        // 段本身不再做按压形变（那会让药丸选择看起来是另一种动效）。
                        .selectable(
                            selected = isSelected,
                            role = Role.RadioButton,
                            onClick = { onSelect(seg.key) }
                        )
                        .padding(segmentPadding)
                    Box(segModifier, contentAlignment = Alignment.Center) {
                        segmentContent(seg, isActive)
                    }
                }
            }
        }
    }
}
