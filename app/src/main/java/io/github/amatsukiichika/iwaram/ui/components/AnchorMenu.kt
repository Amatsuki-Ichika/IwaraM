package io.github.amatsukiichika.iwaram.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import io.github.amatsukiichika.iwaram.i18n.tr
import kotlinx.coroutines.flow.first

private val MENU_SHAPE_RADIUS = 16.dp
private val MENU_MIN_WIDTH = 150.dp
// 300dp：放得下英文超分模型名（"Anime4K Restore S + Upscale S"）这种一行长选项；
// 实际宽度还会被 AnchorMenu 夹到「屏宽 − 两侧边距」，窄屏不会越界。
private val MENU_MAX_WIDTH = 300.dp
private val MENU_SHADOW_PAD = anchorMenuShadowPad
private const val MENU_PADDING_DP = 5

/** 弹出层内的锚点/菜单矩形，单位 dp；两者都以 Popup 内容左上角为原点。 */
private data class MenuLayout(
    /** 触发控件测量到的完整矩形（含触摸区），副本按它布局。 */
    val anchor: Rect,
    /** 触发控件可见外观的矩形（如 chip 去掉 48dp 触摸区多出来的部分），形变按它起落。 */
    val visualAnchor: Rect,
    val card: Rect
)

/** 弹层第一帧真正画出的信号：计时与真实按钮交接都等它，避免弹窗还没上屏就先动。 */
private class PopupDrawClock {
    var drawn by mutableStateOf(false)
}

/**
 * 落位完全交给 [AnchorMenuGeometry]：边距按当前 density 换成 px 后原样传进去。
 *
 * [onPositioned] 回报的值和调用方手里的 [IntRect] 同属锚点所在窗口的坐标系，是换算
 * "触发区在 Popup 内容里的位置"唯一可靠的原点（Popup 内容自己的坐标从 0 开始）。
 */
private class AnchorMenuPositionProvider(
    private val anchor: IntRect,
    private val margin: Int,
    private val shadowPad: Int,
    private val onPositioned: (IntOffset) -> Unit
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val placed = AnchorMenuGeometry.popupOffset(
            anchor,
            windowSize,
            popupContentSize,
            margin,
            shadowPad
        )
        onPositioned(placed)
        return placed
    }
}

/**
 * 全仓库唯一的小菜单弹出实现（替代 M3 DropdownMenu）。
 *
 * - 落位交给 [AnchorMenuGeometry]：菜单右上角/右下角与锚点重合，方向取放得下的一侧，
 *   贴边距、内部滚动，菜单整块永不越出窗口。
 * - 打开是一段弹簧形变（曲线见 [AnchorMenuMotion]）：菜单面从触发区矩形长成卡片，
 *   底色从透明淡入，圆角稍后才收到 16dp；菜单内容铺满卡片并随菜单面整体缩放，只对
 *   内容做模糊；触发区副本自带按钮本身的形状与底色，缩小淡出，被菜单面吸收；菜单面
 *   本身的动态模糊按弹簧进度速度换算，快速伸展时出现、慢下来清掉。不再有 3D 倾角。
 * - 收起按空间顺序倒放展开（[AnchorMenuMotion.closeFrame]），并把目标/源头的特效对调：
 *   菜单面作为源头收缩、淡出、快速收缩时带速度模糊退回触发区；按钮副本作为目标带着弹簧
 *   过冲回弹与速度模糊从吸入口弹回原位。时间曲线沿用展开的正向弹簧曲线（先快后慢），放慢到
 *   与展开等长。落点逐帧跟随触发按钮的实测矩形（流焦过渡里标签平滑变宽时，菜单与副本一起
 *   缩回到变宽后的新按钮），时长与曲线不随选项改变。
 * - 真实触发按钮的显隐由这里调度（[onTriggerVisibleChange]）：副本画出后按钮才让位，
 *   收起落定后同一帧停画副本、恢复真实按钮，弹窗窗口保持透明两帧再移除，避免两个
 *   半透明控件叠在一起变亮，也避开窗口移除与宿主绘制的帧级竞态。
 * - 菜单内容量一次真实尺寸：外层按最终卡片尺寸布局，形变只改缩放/裁剪，不改内容尺寸。
 * - 点外部/选中一项关闭（与 DropdownMenu 语义一致，含返回键收起）。
 *
 * [anchor] 是菜单右缘/顶底对齐的目标，也是形变的起点；还没量出（[IntRect.Zero]）时
 * 按"尺寸未知"取空间大的一侧，首帧不会闪错方向。
 */
@Composable
fun AnchorMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    anchor: IntRect,
    modifier: Modifier = Modifier,
    minWidth: Dp = MENU_MIN_WIDTH,
    maxWidth: Dp = MENU_MAX_WIDTH,
    /**
     * 触发控件可见外观比测量矩形小时，纵向向内收这么多再当作形变的起落矩形。
     * Material chip 的最小触摸区是 48dp、可见胶囊 32dp，上下各多 8dp；不传则整块都是触发器。
     */
    visualInsetY: Dp = 0.dp,
    /** 同上，横向内收；图标按钮这类可见图形比触摸区窄的触发器用。 */
    visualInsetX: Dp = 0.dp,
    /**
     * 触发按钮的静态副本：菜单从它长出来，原按钮由调用方在展开时隐藏。
     * 副本要自带按钮的完整外观（容器底色、徽标等），端点处它就是真实按钮。
     */
    triggerContent: (@Composable () -> Unit)? = null,
    /**
     * 触发按钮与弹层副本的交接信号：副本开始显示时回调 false，收起倒放结束、
     * Popup 移除前回调 true。调用方据此隐藏/恢复真实按钮，避免按钮先消失或提前闪回。
     */
    onTriggerVisibleChange: ((Boolean) -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val marginPx = with(density) { anchorMenuMargin.roundToPx() }
    val shadowPadPx = with(density) { MENU_SHADOW_PAD.roundToPx() }
    // 整个弹窗（本体 + 四周阴影）都要留在窗口内：平台夹紧子窗口后实际原点会变，副本就对不上。
    val windowMarginPx = maxOf(marginPx, shadowPadPx)
    // 窗口尺寸取 Configuration（活动窗口的可用区域）；Popup 布局阶段还会拿到真实窗口尺寸再夹一次。
    val windowSize = with(density) {
        IntSize(config.screenWidthDp.dp.roundToPx(), config.screenHeightDp.dp.roundToPx())
    }
    val insetYPx = with(density) { visualInsetY.roundToPx() }
    val insetXPx = with(density) { visualInsetX.roundToPx() }
    // 菜单本体最宽 = min(调用方上限, 屏宽 − 两侧实际占位)，长英文选项不会宽过屏幕（含阴影）。
    val effectiveMaxWidth = AnchorMenuGeometry.menuMaxWidth(maxWidth, config.screenWidthDp.dp, minWidth)
    // 触摸区比可见外观大时，菜单和形变都以可见外观为准：卡片边缘贴着图标/chip 的可见边，
    // 收起也不会缩进触摸区那一圈看不见的余量。
    val visualAnchor = if (anchor.width > insetXPx * 2 && anchor.height > insetYPx * 2) {
        IntRect(
            anchor.left + insetXPx,
            anchor.top + insetYPx,
            anchor.right - insetXPx,
            anchor.bottom - insetYPx
        )
    } else {
        anchor
    }
    val maxHeight = with(density) {
        AnchorMenuGeometry.maxHeight(visualAnchor, windowSize, windowMarginPx).toDp()
    }.coerceAtLeast(anchorMenuMinHeight)

    var contentSize by remember { mutableStateOf(IntSize.Zero) }
    // Popup 窗口的落位（锚点窗口坐标 px），由 position provider 在实际布局时回报。
    // 不能用 onGloballyPositioned + positionInWindow()：Popup 内容处在自己的窗口里，
    // 那个坐标从 0 开始，直接拿去减锚点会把形变起点推到屏幕右外侧。
    var popupOrigin by remember { mutableStateOf<IntOffset?>(null) }
    var frame by remember { mutableStateOf<AnchorMenuFrame?>(null) }
    // 副本此刻是否由弹窗负责画。真实按钮与副本在同一位置同时出现会把半透明容器叠亮，
    // 交接必须落在同一帧：一边停画、另一边开画。
    var copyShown by remember { mutableStateOf(false) }
    // 打开动画已经播到的秒数：收起从这一刻沿时间轴倒放回触发区。
    var openElapsed by remember { mutableStateOf(0f) }
    // 每次展开换一只时钟：动画和按钮交接都要等弹层第一帧真正画出来。
    val drawClock = remember(expanded) { PopupDrawClock() }
    val menuColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val currentOnTriggerVisibleChange by rememberUpdatedState(onTriggerVisibleChange)
    val positionProvider = remember(visualAnchor, marginPx, shadowPadPx) {
        AnchorMenuPositionProvider(visualAnchor, marginPx, shadowPadPx) { popupOrigin = it }
    }

    // 锚点减去 Popup 落位就是触发区在弹出层里的位置；卡片矩形从阴影内边距开始。
    val layout = remember(anchor, visualAnchor, contentSize, popupOrigin, density, shadowPadPx) {
        val origin = popupOrigin
        if (origin == null || contentSize == IntSize.Zero) {
            null
        } else {
            val scale = density.density
            val pad = shadowPadPx / scale
            MenuLayout(
                anchor = AnchorMenuGeometry.localRect(anchor, origin, scale),
                visualAnchor = AnchorMenuGeometry.localRect(visualAnchor, origin, scale),
                card = Rect(
                    left = pad,
                    top = pad,
                    right = pad + contentSize.width / scale,
                    bottom = pad + contentSize.height / scale
                )
            )
        }
    }
    val upward = AnchorMenuGeometry.opensUpward(
        visualAnchor,
        windowSize,
        contentSize.height,
        windowMarginPx
    )

    // 组件先离场时把真实按钮交还，避免调用方的隐藏状态悬空。
    DisposableEffect(Unit) {
        onDispose {
            if (triggerContent != null) currentOnTriggerVisibleChange?.invoke(true)
        }
    }

    // 布局是动画的输入之一：用最新的 layout 每帧重算，而不是把它当 key——触发区宽度
    // 变化（选中不同标签、旋转、字体缩放）时重启动画会让收起跳回整卡、展开从头重播。
    val latestLayout by rememberUpdatedState(layout)

    LaunchedEffect(expanded) {
        if (expanded) {
            openElapsed = 0f
            // 收起中途再次打开时副本已经在画，继续由弹窗负责；全新打开时它本来就是 false。
            // 等弹出层量出布局再起帧；这一等不占动画时钟。
            var target: MenuLayout? = latestLayout
            while (target == null) {
                withFrameNanos { }
                target = latestLayout
            }
            val initial = target
            frame = AnchorMenuMotion.openFrame(0f, initial.visualAnchor, initial.card)
            // 等弹出层真正画出第一帧再启动计时与按钮交接：这一帧只有真实按钮，副本
            // 从下一帧起接替，两个半透明控件不会在同一帧叠在一起。
            snapshotFlow { drawClock.drawn }.first { it }
            copyShown = true
            if (triggerContent != null) currentOnTriggerVisibleChange?.invoke(false)
            val startNanos = withFrameNanos { it }
            var seconds = 0f
            while (seconds < AnchorMenuMotion.OPEN_SECONDS) {
                seconds = (withFrameNanos { it } - startNanos).toFloat() / 1_000_000_000f
                val current = latestLayout ?: initial
                openElapsed = seconds.coerceAtMost(AnchorMenuMotion.OPEN_SECONDS)
                frame = AnchorMenuMotion.openFrame(seconds, current.visualAnchor, current.card)
            }
            val settled = latestLayout ?: initial
            openElapsed = AnchorMenuMotion.OPEN_SECONDS
            frame = AnchorMenuMotion.settledFrame(settled.card)
        } else {
            val fromElapsed = openElapsed
            // 收起只认这份快照；清零后下次展开不会带着上一轮的落定时刻闪出整卡。
            openElapsed = 0f
            if (fromElapsed <= 0f) {
                copyShown = false
                if (triggerContent != null) currentOnTriggerVisibleChange?.invoke(true)
                frame = null
                contentSize = IntSize.Zero
                return@LaunchedEffect
            }
            val initial = latestLayout
            if (initial == null) {
                // 理论上弹层画过就一定有布局；兜底别让弹窗卡在半路。
                copyShown = false
                if (triggerContent != null) currentOnTriggerVisibleChange?.invoke(true)
                frame = null
                contentSize = IntSize.Zero
                return@LaunchedEffect
            }
            // 选中选项后触发按钮的标签 / 宽度要等下一次布局才写回 host 锚点，等一帧再起收起。
            withFrameNanos { }
            val startNanos = withFrameNanos { it }
            var seconds = 0f
            // 落点逐帧取触发按钮的最新实测矩形：排序 chip 的标签宽度由流焦过渡在 235ms 内
            // 平滑变宽，只锁第一帧会锁在旧宽度上（新文案被旧宽度裁掉、交接时才突然变宽）；
            // 跟随实时矩形后菜单与副本一路缩回到变宽后的新按钮，曲线与总时长不变。
            val fallback: MenuLayout = initial
            var liveLayout: MenuLayout = fallback
            while (seconds < AnchorMenuMotion.OPEN_SECONDS) {
                seconds = (withFrameNanos { it } - startNanos).toFloat() / 1_000_000_000f
                liveLayout = latestLayout ?: fallback
                frame = AnchorMenuMotion.closeFrame(
                    seconds,
                    fromElapsed,
                    liveLayout.visualAnchor,
                    liveLayout.card
                )
            }
            // 精确回到打开首帧的胶囊形态：副本与真实按钮完全重合后再交还。
            val endLayout = latestLayout ?: liveLayout
            frame = AnchorMenuMotion.openFrame(0f, endLayout.visualAnchor, endLayout.card)
            withFrameNanos { }
            // 同一帧里换人：弹窗停画副本、宿主开始画真实按钮。两者的容器都是 16% 主色，
            // 同时出现在同一位置会叠亮一截，末尾闪一下；单帧交接两边不会同时出现。
            copyShown = false
            if (triggerContent != null) currentOnTriggerVisibleChange?.invoke(true)
            // 弹窗窗口再多活两帧（此时已全透明）再拆，避开子窗口移除与宿主绘制的帧级竞态。
            withFrameNanos { }
            withFrameNanos { }
            frame = null
            // 收起后清掉测量结果，下一次打开重新量。
            contentSize = IntSize.Zero
        }
    }

    if (!expanded && frame == null) return

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = {
            // 第一帧画出之前，打开菜单的那次抬手可能被弹窗当成"点外部"；画出后
            // 返回键与点外部都立即生效，不再用一个时间窗把所有 dismiss 一起吞掉。
            if (drawClock.drawn) onDismissRequest()
        },
        // 收回阶段不再可聚焦：收起动画期间点击别处/返回不再被这个即将消失的弹窗吞掉，
        // 而是交回宿主界面（焦点窗口只在真正展开时需要）。
        properties = PopupProperties(focusable = expanded)
    ) {
        if (contentSize == IntSize.Zero) {
            // 透明测量帧：Popup 以完整尺寸（含一圈阴影余量）落位，下一帧换成可动画的形变层。
            Box(
                Modifier
                    .alpha(0f)
                    .padding(MENU_SHADOW_PAD)
            ) {
                Box(Modifier.onSizeChanged { contentSize = it }.swallowPointerInput()) {
                    MenuSurface(
                        modifier = Modifier
                            .widthIn(min = minWidth, max = effectiveMaxWidth)
                            .heightIn(max = maxHeight)
                            .then(modifier),
                        content = content
                    )
                }
            }
        } else {
            val currentLayout = layout
            val currentFrame = when {
                expanded && openElapsed >= AnchorMenuMotion.OPEN_SECONDS && currentLayout != null ->
                    // 展开落定后布局若变化（旋转、字体缩放），卡片跟着最新布局走，收起也从新卡倒放。
                    AnchorMenuMotion.settledFrame(currentLayout.card)
                else -> frame ?: if (expanded && currentLayout != null) {
                    AnchorMenuMotion.openFrame(0f, currentLayout.visualAnchor, currentLayout.card)
                } else {
                    null
                }
            }
            if (currentLayout != null && currentFrame != null) {
                Box(
                    Modifier
                        .size(
                            width = with(density) {
                                (contentSize.width + shadowPadPx * 2).toDp()
                            },
                            height = with(density) {
                                (contentSize.height + shadowPadPx * 2).toDp()
                            }
                        )
                        .drawWithContent {
                            drawContent()
                            if (!drawClock.drawn) drawClock.drawn = true
                        }
                ) {
                    MenuPanel(
                        frame = currentFrame,
                        menuColor = menuColor,
                        contentSize = contentSize,
                        contentModifier = modifier,
                        // 形变过程中内容被缩放/裁切，不该接到点击；落定后才允许操作。
                        interactive = expanded && currentFrame.contentScale >= 0.99f,
                        content = content
                    )
                    // 副本常驻组合（透明阶段也保留）：触发按钮换文案时副本里的流焦过渡与真实按钮
                    // 同帧起跑，收起动画一路量到的新宽度才和真实按钮一致；alpha = 0 时不可见。
                    if (triggerContent != null && copyShown) {
                        TriggerCopy(
                            frame = currentFrame,
                            anchor = currentLayout.anchor,
                            upward = upward,
                            content = triggerContent
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = modifier,
        color = Color.Transparent,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        shape = RoundedCornerShape(MENU_SHAPE_RADIUS)
    ) {
        MenuColumn(content = content)
    }
}

/** 正在形变/裁切的菜单内容不该接收点击：在 Initial 阶段吞掉指针事件，子项的可点击不会触发。 */
private fun Modifier.swallowPointerInput(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
}

/** 正在变形的菜单面：尺寸/位置/圆角/底色/模糊都按 [frame] 直接画。 */
@Composable
private fun MenuPanel(
    frame: AnchorMenuFrame,
    menuColor: Color,
    contentSize: IntSize,
    contentModifier: Modifier,
    interactive: Boolean,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val shape = RoundedCornerShape(frame.cornerRadius.dp)
    val fill = menuColor.copy(alpha = frame.fillProgress)
    val cardWidth = with(density) { contentSize.width.toDp() }
    val cardHeight = with(density) { contentSize.height.toDp() }
    Box(
        Modifier
            .offset(x = frame.panel.left.dp, y = frame.panel.top.dp)
            .size(frame.panel.width.dp, frame.panel.height.dp)
            .shadow(
                elevation = 4.dp,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.10f * frame.fillProgress),
                spotColor = Color.Black.copy(alpha = 0.16f * frame.fillProgress)
            )
            .then(
                if (frame.surfaceBlur > 0f) Modifier.blur(frame.surfaceBlur.dp) else Modifier
            )
            .clip(shape)
            .background(fill)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .then(if (!interactive) Modifier.swallowPointerInput() else Modifier)
                .then(
                    if (frame.contentBlur > 0f) Modifier.blur(frame.contentBlur.dp) else Modifier
                )
                .alpha(frame.contentAlpha)
        ) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .requiredSize(cardWidth, cardHeight)
                    .graphicsLayer {
                        scaleX = frame.contentScale
                        scaleY = frame.contentScale
                        transformOrigin = TransformOrigin.Center
                    }
            ) {
                MenuSurface(
                    modifier = Modifier.fillMaxSize().then(contentModifier),
                    content = content
                )
            }
        }
    }
}

/**
 * 触发区副本：缩小并淡出、被菜单面吸收；收起作为目标时反方向弹回触发区，
 * 带弹簧过冲与动态模糊。模糊放在变换层内并留出光晕余量，位移/缩放不会把
 * 正在模糊的副本裁出图层。
 */
@Composable
private fun TriggerCopy(
    frame: AnchorMenuFrame,
    anchor: Rect,
    upward: Boolean,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val dx = with(density) { (frame.copyCenter.x - anchor.center.x).dp.toPx() }
    val dy = with(density) { (frame.copyCenter.y - anchor.center.y).dp.toPx() }
    val blurPx = with(density) { frame.copyBlur.dp.toPx() }
    val blurPad = 16.dp
    Box(
        Modifier
            // 静止展开时副本透明（copyAlpha = 0）但仍在组合里（保留流焦文字状态，收起时与真实按钮同步变宽）；
            //   Compose 命中测试不看 alpha，透明副本里仍可点的 chip 会拦住菜单项点击，所以不可见时压到菜单面
            //   之下、出现后再回到最上层。
            .zIndex(if (frame.copyAlpha > 0.01f) 1f else -1f)
            .offset(x = anchor.left.dp - blurPad, y = anchor.top.dp - blurPad)
            .size(anchor.width.dp + blurPad * 2, anchor.height.dp + blurPad * 2)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = dx
                    translationY = dy
                    scaleX = frame.copyScale
                    scaleY = frame.copyScale
                    alpha = frame.copyAlpha
                    transformOrigin = TransformOrigin.Center
                    if (blurPx > 0f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        renderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier.size(anchor.width.dp, anchor.height.dp),
                contentAlignment = if (upward) Alignment.BottomEnd else Alignment.TopEnd
            ) {
                content()
            }
        }
    }
}

/** 菜单正文（按最终卡片尺寸布局，外层负责缩放与裁剪）；滚动与 5dp 内边距只在这里出现。 */
@Composable
private fun MenuColumn(
    content: @Composable () -> Unit
) {
    Column(
        Modifier
            .width(IntrinsicSize.Max)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = MENU_PADDING_DP.dp, vertical = MENU_PADDING_DP.dp)
    ) {
        content()
    }
}

/**
 * 菜单条目（紧凑 32dp 行）：[selected] 显示主色 + 右侧图标（默认 ✓；排序菜单传方向箭头）；
 * [enabled]=false 时整行置灰不可点；[textColor] 覆盖文字色（信息行灰字用）。
 * 字号沿用 M3 bodyLarge，只压空白。
 */
@Composable
fun AnchorMenuItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    textColor: Color = Color.Unspecified,
    maxLines: Int = 1,
    /** [selected] 时右侧显示的图标；默认是对勾。 */
    selectedIcon: ImageVector = Icons.Filled.Check,
    /** [selectedIcon] 的无障碍描述；null = 默认「已选中」。 */
    selectedIconDescription: String? = null
) {
    val cs = MaterialTheme.colorScheme
    val fg = when {
        textColor != Color.Unspecified -> textColor
        !enabled -> cs.onSurfaceVariant.copy(alpha = 0.6f)
        selected -> cs.primary
        else -> cs.onSurface
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 32.dp)
            .clip(RoundedCornerShape(8.dp))
            .pressClickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 11.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                color = fg,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (selected) {
                Spacer(Modifier.size(6.dp))
                Icon(
                    selectedIcon,
                    contentDescription = selectedIconDescription ?: tr("已选中", "Selected"),
                    tint = cs.primary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

/**
 * 菜单里的信息行（源/输出分辨率、SR 失败原因）：不可点、灰字、同 32dp 行高
 * （[maxLines] = 2 给原因长文），只读展示。
 */
@Composable
fun AnchorMenuInfo(
    text: String,
    modifier: Modifier = Modifier,
    maxLines: Int = 1
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = if (maxLines > 1) 26.dp else 32.dp)
            .padding(horizontal = 11.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis
        )
    }
}
