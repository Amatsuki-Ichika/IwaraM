package io.github.amatsukiichika.iwaram.ui.components

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 播放页 chip 菜单落位几何（[AnchorMenuGeometry]）的回归护栏。
 *
 * 每个用例盯一条不变量或一次翻转（不变量本身只写在 [AnchorMenuGeometry] 的 KDoc 里）：
 * 底栏向上、常规下拉、放不下翻转、两侧都紧时贴边距、右缘越界收边、首帧尺寸未知、
 * 高度上限、零锚点，以及在窗口内穷举锚点。
 */
class AnchorMenuGeometryTest {

    /** 典型手机窗口（px，1080×2400 @3x）。 */
    private val window = IntSize(1080, 2400)

    /** 边距 8dp @3x。 */
    private val margin = 24

    /** 底栏清晰度 chip：贴屏幕右下角。 */
    private val bottomChip = IntRect(left = 860, top = 2260, right = 1060, bottom = 2296)

    /** 菜单实体尺寸：宽 260px、高 300px（≈ 5 行 32dp 加内外边距）。 */
    private val menu = IntSize(260, 300)

    private fun offsetOf(anchor: IntRect, popup: IntSize = menu) =
        AnchorMenuGeometry.offset(anchor, window, popup, margin)

    @Test
    fun `底栏 chip 的菜单以 chip 右下角为锚点向上展开并盖住 chip`() {
        assertTrue(
            "chip 贴屏底，上方空间远多于下方：应向上展开",
            AnchorMenuGeometry.opensUpward(bottomChip, window, menu.height, margin)
        )
        val offset = offsetOf(bottomChip)
        assertEquals(
            "菜单右缘对齐 chip 右缘；chip 贴右边距时以窗口边距为准",
            minOf(bottomChip.right, window.width - margin),
            offset.x + menu.width
        )
        assertEquals("菜单底边 = chip 底边，右上/右下角重合", bottomChip.bottom, offset.y + menu.height)
        assertTrue("菜单盖住 chip（本轮设计的代价）", offset.y + menu.height > bottomChip.top)
        assertTrue("菜单整块在窗口内", offset.y >= margin)
    }

    @Test
    fun `锚点在窗口中部时向下展开且顶边贴锚点顶边`() {
        val anchor = IntRect(left = 500, top = 1100, right = 700, bottom = 1136)
        assertFalse(
            "下方放得下，不该翻到上方",
            AnchorMenuGeometry.opensUpward(anchor, window, menu.height, margin)
        )
        val offset = offsetOf(anchor)
        assertEquals("菜单顶边 = 锚点顶边，右上角重合", anchor.top, offset.y)
        assertEquals("右缘对齐锚点右缘", anchor.right, offset.x + menu.width)
    }

    @Test
    fun `下方放不下时翻到上方并把底边贴到锚点底边`() {
        val anchor = IntRect(left = 860, top = 2000, right = 1060, bottom = 2036)
        val tallMenu = IntSize(260, 600)
        assertTrue(
            "下方只剩 376px，600px 的菜单放不下：应翻到上方",
            AnchorMenuGeometry.opensUpward(anchor, window, tallMenu.height, margin)
        )
        val offset = offsetOf(anchor, tallMenu)
        assertEquals("翻上去后菜单底边 = 锚点底边", anchor.bottom, offset.y + tallMenu.height)
        assertTrue("翻上去也不许出窗口", offset.y >= margin)
        assertTrue("翻上去也不许出窗口", offset.y + tallMenu.height <= window.height - margin)
    }

    @Test
    fun `两侧都放不下时贴边距并交给内部滚动`() {
        val shortWindow = IntSize(1080, 300)
        val anchor = IntRect(left = 860, top = 150, right = 1060, bottom = 186)
        val tallMenu = IntSize(260, 400)
        val offset = AnchorMenuGeometry.offset(anchor, shortWindow, tallMenu, margin)
        assertEquals("上方(162px)比下方(126px)宽裕，但都放不下 400px：贴住上边距", margin, offset.y)
        assertTrue("宁可压住锚点也不许出屏", offset.y >= margin)
    }

    @Test
    fun `右缘越界时收进屏幕边距`() {
        val leftSideChip = IntRect(left = 40, top = 2000, right = 240, bottom = 2036)
        assertEquals(
            "chip 靠左时菜单会被推到屏幕外：应收进左边距",
            margin,
            offsetOf(leftSideChip).x
        )

        val narrowWindow = IntSize(400, 2400)
        val wideMenu = IntSize(280, 300)
        val anchor = IntRect(left = 300, top = 2000, right = 380, bottom = 2036)
        val offset = AnchorMenuGeometry.offset(anchor, narrowWindow, wideMenu, margin)
        assertEquals(
            "菜单比剩余宽度还宽时收进右边距",
            narrowWindow.width - margin,
            offset.x + wideMenu.width
        )
    }

    @Test
    fun `首帧量不出尺寸时先按空间大小定方向、不闪到下方`() {
        val offset = offsetOf(bottomChip, IntSize.Zero)
        assertTrue(
            "首帧就按向上摆，量出尺寸后再收敛",
            AnchorMenuGeometry.opensUpward(bottomChip, window, 0, margin)
        )
        assertEquals("零尺寸起点在 chip 右下角", bottomChip.bottom, offset.y)
        assertTrue("首帧不许出现在 chip 下方", offset.y >= bottomChip.top)
    }

    @Test
    fun `高度上限取两侧里更宽裕的那侧`() {
        assertEquals(
            "底栏 chip：上方 2272px 远多于下方 116px",
            2272,
            AnchorMenuGeometry.maxHeight(bottomChip, window, margin)
        )
        val middle = IntRect(left = 500, top = 1100, right = 700, bottom = 1136)
        assertEquals(
            "中部锚点：下方 1276px 多于上方 1112px",
            1276,
            AnchorMenuGeometry.maxHeight(middle, window, margin)
        )
    }

    @Test
    fun `锚点还没量出来时退化尺寸不崩`() {
        assertEquals(
            "零锚点零尺寸：退回边距，绝不返回负坐标",
            IntOffset(margin, margin),
            offsetOf(IntRect.Zero, IntSize.Zero)
        )
    }

    @Test
    fun `任何位置的 chip 菜单都整块留在窗口内`() {
        listOf(120, 300, 600, 900).forEach { height ->
            val popup = IntSize(260, height)
            (0..2280 step 120).forEach { top ->
                val anchor = IntRect(left = 860, top = top, right = 1060, bottom = top + 36)
                val offset = AnchorMenuGeometry.offset(anchor, window, popup, margin)
                val tag = "top=$top height=$height"
                assertTrue("$tag 越过上边距", offset.y >= margin)
                assertTrue("$tag 越过下边距", offset.y + popup.height <= window.height - margin)
                assertTrue("$tag 越过左边距", offset.x >= margin)
                assertTrue("$tag 越过右边距", offset.x + popup.width <= window.width - margin)
                val upward = AnchorMenuGeometry.opensUpward(anchor, window, popup.height, margin)
                if (upward) {
                    if (offset.y > margin) {
                        assertEquals("$tag 向上展开但底边没贴锚点", anchor.bottom, offset.y + popup.height)
                    }
                } else if (offset.y > margin) {
                    assertEquals("$tag 向下展开但顶边没贴锚点", anchor.top, offset.y)
                }
            }
        }
    }

    @Test
    fun `锚点换算到弹窗内容坐标`() {
        val rect = IntRect(left = 860, top = 2260, right = 1060, bottom = 2296)
        val local = AnchorMenuGeometry.localRect(rect, IntOffset(800, 2200), 3f)
        assertEquals(20f, local.left, 0.01f)
        assertEquals(20f, local.top, 0.01f)
        assertEquals(86.6667f, local.right, 0.01f)
        assertEquals(32f, local.bottom, 0.01f)
    }

    @Test
    fun `含阴影的弹窗整体留在窗口内`() {
        val shadowPad = 48
        val body = IntSize(450, 600)
        val popup = IntSize(body.width + shadowPad * 2, body.height + shadowPad * 2)
        val chip = IntRect(left = 900, top = 2000, right = 1044, bottom = 2096)
        val placed = AnchorMenuGeometry.popupOffset(chip, window, popup, margin, shadowPad)
        assertTrue("窗口左缘越过屏幕", placed.x >= 0)
        assertTrue("窗口右缘越过屏幕", placed.x + popup.width <= window.width)
        assertTrue("窗口顶边越过屏幕", placed.y >= 0)
        assertTrue("窗口底边越过屏幕", placed.y + popup.height <= window.height)
        assertEquals(
            "本体按 max(边距, 阴影) 收进",
            window.width - shadowPad,
            placed.x + shadowPad + body.width
        )
    }

    @Test
    fun `锚点贴顶时含阴影的窗口从 0 开始`() {
        val shadowPad = 48
        val body = IntSize(450, 600)
        val popup = IntSize(body.width + shadowPad * 2, body.height + shadowPad * 2)
        val chip = IntRect(left = 900, top = 10, right = 1044, bottom = 106)
        val placed = AnchorMenuGeometry.popupOffset(chip, window, popup, margin, shadowPad)
        assertEquals("阴影余量贴住窗口顶边", 0, placed.y)
        assertTrue(placed.y + popup.height <= window.height)
    }

    @Test
    fun `菜单最大宽度取上限且不超过屏宽减两侧占位`() {
        // 常规 411dp 屏：300dp 上限放得下。
        assertEquals(300.dp, AnchorMenuGeometry.menuMaxWidth(300.dp, 411.dp, 150.dp))
        // 320dp 窄屏：屏宽 − 2×16dp 阴影余量 = 288dp，卡片连同阴影都要留在窗口内。
        assertEquals(288.dp, AnchorMenuGeometry.menuMaxWidth(300.dp, 320.dp, 150.dp))
        // 300dp 窄屏。
        assertEquals(268.dp, AnchorMenuGeometry.menuMaxWidth(300.dp, 300.dp, 150.dp))
        // 调用方给的上限更小时优先用调用方上限。
        assertEquals(200.dp, AnchorMenuGeometry.menuMaxWidth(200.dp, 411.dp, 150.dp))
        // 极小屏宽也不会低于最小宽度。
        assertEquals(150.dp, AnchorMenuGeometry.menuMaxWidth(300.dp, 100.dp, 150.dp))
    }
}
