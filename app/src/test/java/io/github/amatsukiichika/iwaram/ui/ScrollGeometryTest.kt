package io.github.amatsukiichika.iwaram.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 滚动条几何（无极显示 + 真实格子映射）的回归用例。
 *
 * 口径（与 Compose Lazy 布局对照过）：内容坐标不含 beforeContentPadding，首项静止 offset=0；
 * 视觉 y = before + 内容坐标 − 已滚出像素；`scrollToItem(index, offset)` 的落点像素
 * = 内容坐标(index) + offset。滚动条进度 = 已滚出像素 / (内容总高 − 视口高)，
 * 因此顶部恰为 0、底部恰为 1、行内平滑，且点按 / 拖动映射与进度严格互逆、落在真实格子上。
 */
class ScrollGeometryTest {

    /** 2 列、30 项 = 15 行；行高 200、行距 20、上下 padding 50 / 30、视口 1920。 */
    private fun grid(
        firstRow: Int = 0,
        firstRowTop: Int = 0,
        headerVisible: Boolean = false,
        headerTop: Int = 0
    ) = gridScrollGeometry(
        totalItems = 30,
        columns = 2,
        headerItemCount = 0,
        headerHeightPx = 0,
        headerVisible = headerVisible,
        headerTopOffsetPx = headerTop,
        firstContentRow = firstRow,
        firstContentRowTopOffsetPx = firstRowTop,
        rowHeightPx = 200,
        spacingPx = 20,
        beforePaddingPx = 50,
        afterPaddingPx = 30,
        viewportPx = 1920
    )!!

    /** 通栏头 400、内容 20 项（10 行）、列 2、行高 200、行距 20、无 padding、视口 1920。 */
    private fun headerGrid(
        headerVisible: Boolean = false,
        headerTop: Int = 0,
        firstRow: Int = 0,
        firstRowTop: Int = 0
    ) = gridScrollGeometry(
        totalItems = 21,
        columns = 2,
        headerItemCount = 1,
        headerHeightPx = 400,
        headerVisible = headerVisible,
        headerTopOffsetPx = headerTop,
        firstContentRow = firstRow,
        firstContentRowTopOffsetPx = firstRowTop,
        rowHeightPx = 200,
        spacingPx = 20,
        beforePaddingPx = 0,
        afterPaddingPx = 0,
        viewportPx = 1920
    )!!

    /** 列表：30 项、条目高 200、条距 20、上下 padding 50 / 30、视口 1920。 */
    private fun list(index: Int = 0, top: Int = 0) = listScrollGeometry(
        totalItems = 30,
        headerItemCount = 0,
        headerHeightPx = 0,
        headerVisible = false,
        headerTopOffsetPx = 0,
        firstContentIndex = index,
        firstContentTopOffsetPx = top,
        itemHeightPx = 200,
        spacingPx = 20,
        beforePaddingPx = 50,
        afterPaddingPx = 30,
        viewportPx = 1920
    )!!

    /** 内容坐标：首格 0，格子步进 pitch；通栏头后的内容从 headerH + spacing 起。 */
    private fun contentPos(g: ScrollGeometry, itemIndex: Int): Float {
        if (itemIndex == 0 && g.headerItemCount > 0 && g.headerHeightPx > 0f) return 0f
        val unit = (itemIndex - g.headerItemCount) / g.itemsPerUnit
        return g.contentStartPx + unit * g.pitchPx
    }

    @Test
    fun `grid fraction runs from zero to one over exact content pixels`() {
        // 内容总高 = 50 + 15×200 + 14×20 + 30 = 3360；可滚 = 3360 − 1920 = 1440。
        val top = grid(firstRow = 0, firstRowTop = 0)
        assertEquals(3360f, top.contentPx, 1e-4f)
        assertEquals(1440f, top.maxScrollPx, 1e-4f)
        assertEquals(0f, top.scrollFraction(), 1e-6f)
        // 底部：首可见行第 6 行（内容坐标 1320）被滚出 120px → 已滚 1440 = 可滚上限。
        val bottom = grid(firstRow = 6, firstRowTop = -120)
        assertEquals(1440f, bottom.scrollPx, 1e-4f)
        assertEquals(1f, bottom.scrollFraction(), 1e-6f)
        // 拇指长度 = 视口 / 内容总高。
        assertEquals(1920f / 3360f, top.thumbSpanFraction(), 1e-5f)
    }

    @Test
    fun `grid progress is continuous across row seams and gaps`() {
        // 行 3 行内：offset 0 → -100 → -199 → 行 4（offset -220 时已滚出 220）。
        val a = grid(firstRow = 3, firstRowTop = 0).scrollFraction()
        val b = grid(firstRow = 3, firstRowTop = -100).scrollFraction()
        val c = grid(firstRow = 3, firstRowTop = -199).scrollFraction()
        val d = grid(firstRow = 4, firstRowTop = 0).scrollFraction()
        assertTrue("行内应单调递增：$a $b $c", a < b && b < c && c <= d)
        // 跨行 / 跨间距必须是同一像素口径：第 3 行滚出 200（行高）+ 20（间距）= 第 4 行对齐。
        assertEquals(
            grid(firstRow = 4, firstRowTop = 0).scrollFraction(),
            grid(firstRow = 3, firstRowTop = -220).scrollFraction(),
            1e-6f
        )
    }

    @Test
    fun `seek target matches the real cell and pixel offset`() {
        val g = grid()
        // 第 3 行对齐：目标 660px → 条目 6（第 3 行第 0 列）、偏移 0。
        val aligned = g.seekTarget(660f / 1440f)
        assertEquals(6, aligned.first)
        assertEquals(0, aligned.second)
        // 第 3 行内 15px → 条目 6、偏移 15。
        val inside = g.seekTarget(675f / 1440f)
        assertEquals(6, inside.first)
        assertEquals(15, inside.second)
        // 行距里（第 3 行底之后 10px）→ 落到同一像素（偏移 210 = 行高 200 + 10）。
        val gap = g.seekTarget(870f / 1440f)
        assertEquals(6, gap.first)
        assertEquals(210, gap.second)
        // 超过一整步（250px）：等价于下一行 30px。
        val next = g.seekTarget(250f / 1440f)
        assertEquals(2, next.first)
        assertEquals(30, next.second)
        // 顶部 padding 内 25px：首格偏移 25，仍是 0 到 1 的真实像素。
        val pad = g.seekTarget(25f / 1440f)
        assertEquals(0, pad.first)
        assertEquals(25, pad.second)
        // 底部 1440px → 条目 12、偏移 120（首可见行第 6 行被滚出 120）。
        val bottom = g.seekTarget(1f)
        assertEquals(12, bottom.first)
        assertEquals(120, bottom.second)
    }

    @Test
    fun `seek and fraction are exact inverses in pixel space`() {
        for (g in listOf(grid(), headerGrid(headerVisible = false, firstRow = 2, firstRowTop = -30), list())) {
            for (step in 0..100) {
                val fraction = step / 100f
                val target = fraction * g.maxScrollPx
                val (index, offset) = g.seekTarget(fraction)
                val landed = contentPos(g, index) + offset
                assertEquals("fraction=$fraction 落点像素", target.toDouble(), landed.toDouble(), 1.01)
            }
        }
    }

    @Test
    fun `header grid content starts after header plus spacing`() {
        // 内容总高 = 400（头）+ 10×220（行）= 2600；可滚 = 680。
        val g = headerGrid()
        assertEquals(2600f, g.contentPx, 1e-4f)
        assertEquals(680f, g.maxScrollPx, 1e-4f)
        assertEquals(420f, g.contentStartPx, 1e-4f)
        assertEquals(1920f / 2600f, g.thumbSpanFraction(), 1e-5f)
        // 头内滚 250px：头 offset = -250 → 已滚 250；映射回头项偏移 250。
        val headerScroll = headerGrid(headerVisible = true, headerTop = -250)
        assertEquals(250f, headerScroll.scrollPx, 1e-4f)
        assertEquals(0 to 250, headerScroll.seekTarget(250f / 680f))
        // 头刚滚完、落在头与首行之间的间距里（已滚 410）：挂到首行负偏移 -10。
        val gapFrame = headerGrid(headerVisible = false, firstRow = 0, firstRowTop = 10)
        assertEquals(410f, gapFrame.scrollPx, 1e-4f)
        assertEquals(1 to -10, gapFrame.seekTarget(410f / 680f))
        // 内容第 1 行对齐：已滚 = 420 + 220 = 640 → 条目下标 = 1（头）+ 1 行 × 2 列。
        val row1 = headerGrid(headerVisible = false, firstRow = 1, firstRowTop = 0)
        assertEquals(640f, row1.scrollPx, 1e-4f)
        assertEquals(3 to 0, row1.seekTarget(640f / 680f))
        // 底部：首可见行第 1 行 offset -40 → 已滚 680；映射 3 号条目偏移 40。
        val bottom = headerGrid(headerVisible = false, firstRow = 1, firstRowTop = -40)
        assertEquals(680f, bottom.scrollPx, 1e-4f)
        assertEquals(1f, bottom.scrollFraction(), 1e-6f)
        assertEquals(3 to 40, bottom.seekTarget(1f))
    }

    @Test
    fun `header leaving the viewport keeps progress continuous`() {
        // 头还可见时已滚 390（头 offset -390）；下一帧头不可见，首行 offset = 420 − 390 = 30。
        val withHeader = headerGrid(headerVisible = true, headerTop = -390)
        val withoutHeader = headerGrid(headerVisible = false, firstRow = 0, firstRowTop = 30)
        assertEquals(withHeader.scrollPx, withoutHeader.scrollPx, 0.01f)
        assertEquals(withHeader.scrollFraction(), withoutHeader.scrollFraction(), 1e-5f)
    }

    @Test
    fun `list geometry matches padded rows and exact cells`() {
        // 内容总高 = 50 + 30×200 + 29×20 + 30 = 6660；可滚 = 4740。
        val rest = list(index = 0, top = 0)
        assertEquals(6660f, rest.contentPx, 1e-4f)
        assertEquals(4740f, rest.maxScrollPx, 1e-4f)
        assertEquals(0f, rest.scrollFraction(), 1e-6f)
        assertEquals(1920f / 6660f, rest.thumbSpanFraction(), 1e-5f)
        // 滚过首项 + padding 后，顶部可见项会包含上一屏尾部的条目（offset 可负）。
        val item3 = list(index = 2, top = -220)
        assertEquals(660f, item3.scrollPx, 1e-4f)
        assertEquals(3 to 0, item3.seekTarget(660f / 4740f))
        // 负偏移映射：条目 3 的 -10 = 已滚 650；Lazy 会归一化到条目 2 偏移 210。
        val neg = item3.seekTarget(650f / 4740f)
        assertEquals(2, neg.first)
        assertEquals(210, neg.second)
        assertEquals(650f, contentPos(item3, neg.first) + neg.second, 0.01f)
        // 底部：首可见条目 21 offset -120 → 已滚 4740。
        val bottom = list(index = 21, top = -120)
        assertEquals(4740f, bottom.scrollPx, 1e-4f)
        assertEquals(1f, bottom.scrollFraction(), 1e-6f)
        assertEquals(21 to 120, bottom.seekTarget(1f))
    }

    @Test
    fun `fraction is continuous pixel by pixel inside a row`() {
        var previous = -1f
        for (px in 0..199) {
            val fraction = grid(firstRow = 1, firstRowTop = -px).scrollFraction()
            assertTrue("px=$px 应单调递增", fraction > previous)
            previous = fraction
        }
    }

    @Test
    fun `content that fits the viewport has no scroll range`() {
        val short = gridScrollGeometry(
            totalItems = 2,
            columns = 2,
            headerItemCount = 0,
            headerHeightPx = 0,
            headerVisible = false,
            headerTopOffsetPx = 0,
            firstContentRow = 0,
            firstContentRowTopOffsetPx = 0,
            rowHeightPx = 200,
            spacingPx = 20,
            beforePaddingPx = 50,
            afterPaddingPx = 30,
            viewportPx = 1920
        )!!
        assertEquals(0f, short.maxScrollPx, 1e-6f)
        assertEquals(0f, short.scrollFraction(), 1e-6f)
        assertEquals(0 to 0, short.seekTarget(0.5f))
        assertEquals(1f, short.thumbSpanFraction(), 1e-6f)
    }

    @Test
    fun `thumb span keeps a minimum grab size for very long content`() {
        val huge = listScrollGeometry(
            totalItems = 1000,
            headerItemCount = 0,
            headerHeightPx = 0,
            headerVisible = false,
            headerTopOffsetPx = 0,
            firstContentIndex = 0,
            firstContentTopOffsetPx = 0,
            itemHeightPx = 200,
            spacingPx = 20,
            beforePaddingPx = 0,
            afterPaddingPx = 0,
            viewportPx = 1920
        )!!
        assertEquals(0.05f, huge.thumbSpanFraction(), 1e-6f)
    }

    @Test
    fun `invalid inputs return null instead of dividing by zero`() {
        assertNull(
            gridScrollGeometry(
                totalItems = 0, columns = 2, headerItemCount = 0, headerHeightPx = 0,
                headerVisible = false, headerTopOffsetPx = 0, firstContentRow = 0,
                firstContentRowTopOffsetPx = 0, rowHeightPx = 200, spacingPx = 20,
                beforePaddingPx = 0, afterPaddingPx = 0, viewportPx = 1920
            )
        )
        assertNull(
            gridScrollGeometry(
                totalItems = 10, columns = 2, headerItemCount = 0, headerHeightPx = 0,
                headerVisible = false, headerTopOffsetPx = 0, firstContentRow = 0,
                firstContentRowTopOffsetPx = 0, rowHeightPx = 0, spacingPx = 20,
                beforePaddingPx = 0, afterPaddingPx = 0, viewportPx = 1920
            )
        )
        assertNull(
            listScrollGeometry(
                totalItems = 0, headerItemCount = 0, headerHeightPx = 0,
                headerVisible = false, headerTopOffsetPx = 0, firstContentIndex = 0,
                firstContentTopOffsetPx = 0, itemHeightPx = 200, spacingPx = 20,
                beforePaddingPx = 0, afterPaddingPx = 0, viewportPx = 1920
            )
        )
    }
}
