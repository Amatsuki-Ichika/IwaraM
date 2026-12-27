package io.github.amatsukiichika.iwaram.ui.components

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.max

/** 菜单离窗口边缘的最小距离。 */
internal val anchorMenuMargin = 8.dp

/** 菜单卡片四周的阴影余量：Popup 的实际占位比卡片每侧多这么多，宽度/落位都要算进去。 */
internal val anchorMenuShadowPad = 16.dp

/** 菜单高度下限：锚点在首帧布局之前还没量出位置，先给一个能看的兜底。 */
internal val anchorMenuMinHeight = 96.dp

/**
 * [AnchorMenu] 的落位几何（纯函数，回归护栏见 `AnchorMenuGeometryTest`）。
 *
 * 菜单的右上角/右下角与锚点右上角/右下角重合：向下展开时菜单顶边 = 锚点顶边，向上展开时
 * 菜单底边 = 锚点底边，右缘对齐锚点右缘。菜单因此会盖住触发它的 chip/按钮，这是为了让
 * "按钮长成菜单"的形变动画有固定锚点而接受的代价。
 *
 * 方向不写死：先看锚点**下方**放不放得下整块菜单（常规下拉），放不下再翻到**上方**——
 * 底栏 chip 贴着屏幕底边，所以实际总是向上展开；两侧都放不下时选空间大的一侧，
 * 并把菜单整块压回窗口内（超高由菜单内部滚动消化）。
 *
 * 三条不变量（改 [AnchorMenu] 时不许破）：
 * ① 菜单整块留在窗口内：四条边都与窗口边缘至少隔 [anchorMenuMargin]；
 * ② 菜单锚定在锚点的右上/右下角：向下顶边 = 锚点顶边，向上底边 = 锚点底边；
 * ③ 右缘尽量对齐锚点右缘；对齐后会顶到窗口右边距时收进边距。
 */
internal object AnchorMenuGeometry {

    /**
     * 菜单本体的最大宽度（dp）：取调用方上限与「屏宽 − 两侧实际占位」的较小值，且不低于 [minWidth]。
     * 两侧实际占位取边距与阴影余量的较大者，保证卡片连同阴影都留在窗口内。
     */
    fun menuMaxWidth(maxWidth: Dp, screenWidth: Dp, minWidth: Dp): Dp =
        maxOf(minWidth, minOf(maxWidth, screenWidth - maxOf(anchorMenuMargin, anchorMenuShadowPad) * 2))

    /** 锚点上方可用高度：锚点底边到窗口顶边，减掉边距。 */
    fun spaceAbove(anchor: IntRect, margin: Int): Int =
        (anchor.bottom - margin).coerceAtLeast(0)

    /** 锚点下方可用高度：锚点顶边到窗口底边，减掉边距（菜单顶边与锚点顶边重合）。 */
    fun spaceBelow(anchor: IntRect, window: IntSize, margin: Int): Int =
        (window.height - anchor.top - margin).coerceAtLeast(0)

    /**
     * 是否向上展开。[popupHeight] 传 0 表示"内容还没量出尺寸"（Popup 首帧），
     * 此时按两侧空间大小取边：底栏 chip 上方永远比下方宽裕，首帧就不会先闪一下下方。
     */
    fun opensUpward(anchor: IntRect, window: IntSize, popupHeight: Int, margin: Int): Boolean {
        val above = spaceAbove(anchor, margin)
        val below = spaceBelow(anchor, window, margin)
        // 常规下拉：下方放得下就向下；放不下（或尺寸未知）就挑空间大的一侧，平局仍向下。
        if (popupHeight > 0 && popupHeight <= below) return false
        return above > below
    }

    /** 菜单高度上限：两侧里更宽裕的那侧可用高度（菜单最终落哪侧都不会被 heightIn 截短）。 */
    fun maxHeight(anchor: IntRect, window: IntSize, margin: Int): Int =
        max(spaceAbove(anchor, margin), spaceBelow(anchor, window, margin))

    /**
     * 菜单左上角的窗口坐标（px）。[popup] 为 [IntSize.Zero] 时只做方向判断（Popup 首帧），
     * 量出内容尺寸后 Popup 会带着真实尺寸再回调一次，位置随之收敛。
     */
    fun offset(anchor: IntRect, window: IntSize, popup: IntSize, margin: Int): IntOffset {
        val upward = opensUpward(anchor, window, popup.height, margin)
        val y = if (upward) anchor.bottom - popup.height else anchor.top
        // 内容比可用空间还高时贴边距：多出的部分交给菜单内部滚动，宁可压住锚点也不许出屏。
        val x = (anchor.right - popup.width)
            .coerceIn(margin, max(margin, window.width - margin - popup.width))
        return IntOffset(x, y.coerceIn(margin, max(margin, window.height - margin - popup.height)))
    }

    /**
     * Popup 窗口的最终落位（px）：菜单本体连同四周的阴影余量都要留在窗口内。
     * 平台会夹紧超出屏幕的子窗口，夹紧后的实际原点与请求原点不同；先按
     * `max(margin, shadowPad)` 夹紧本体再减去阴影，回报的原点才与真实落位一致。
     */
    fun popupOffset(
        anchor: IntRect,
        window: IntSize,
        popup: IntSize,
        margin: Int,
        shadowPad: Int
    ): IntOffset {
        val menu = IntSize(
            (popup.width - shadowPad * 2).coerceAtLeast(0),
            (popup.height - shadowPad * 2).coerceAtLeast(0)
        )
        val body = offset(anchor, window, menu, max(margin, shadowPad))
        return IntOffset(body.x - shadowPad, body.y - shadowPad)
    }

    /** 把锚点所在窗口的矩形换算到 Popup 内容坐标（dp）：减去弹窗原点再除以 density。 */
    fun localRect(rect: IntRect, origin: IntOffset, density: Float): Rect = Rect(
        left = (rect.left - origin.x) / density,
        top = (rect.top - origin.y) / density,
        right = (rect.right - origin.x) / density,
        bottom = (rect.bottom - origin.y) / density
    )
}
