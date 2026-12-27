package io.github.amatsukiichika.iwaram.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 顶栏药丸行 3 ↔ 4 变形的目标格几何：等宽分格、格间间距，以及停靠在第 4 格外的隐藏槽。
 */
class MainTopBarPillGeomTest {

    @Test
    fun `three slots split the row with even gaps`() {
        val spec = PillSpec(listOf("Videos", "Authors", "Tags"), selected = 0)
        val gap = 20f
        val width = 430f // 3 × 130 + 2 × 20
        for (i in 0..2) {
            val g = slotGeom(i, spec, width, gap)
            assertEquals("left $i", i * 150f, g.left, 0.001f)
            assertEquals("width $i", 130f, g.width, 0.001f)
            assertEquals(1f, g.alpha, 0f)
        }
    }

    @Test
    fun `four slots split the row evenly`() {
        val spec = PillSpec(listOf("Subscribed", "Videos", "Images", "Posts"), selected = 3)
        val gap = 10f
        val width = 420f // 4 × 97.5 + 3 × 10
        val g3 = slotGeom(3, spec, width, gap)
        assertEquals(3 * 107.5f, g3.left, 0.001f)
        assertEquals(97.5f, g3.width, 0.001f)
        assertEquals(1f, g3.alpha, 0f)
    }

    @Test
    fun `slot beyond the label count parks off the right edge invisible`() {
        val spec = PillSpec(listOf("Videos", "Authors", "Tags"), selected = 0)
        val gap = 8f
        val width = 300f
        val parked = slotGeom(3, spec, width, gap)
        assertEquals(width + gap, parked.left, 0.001f)
        assertEquals((width - gap * 3f) / 4f, parked.width, 0.001f)
        assertEquals(0f, parked.alpha, 0f)
    }

    @Test
    fun `zero or negative width yields an empty slot`() {
        val spec = PillSpec(listOf("Videos", "Authors", "Tags"), selected = 0)
        val g = slotGeom(0, spec, 0f, 8f)
        assertEquals(0f, g.left, 0f)
        assertEquals(0f, g.width, 0f)
        assertEquals(0f, g.alpha, 0f)
    }

    @Test
    fun `label that fits the slot keeps full size`() {
        // 3 格时 Videos / Authors / Tags 在格内有大量余量，不缩放。
        assertEquals(1f, pillLabelScale(widestPx = 150f, slotWidthPx = 220f, sidePaddingPx = 10f), 0f)
    }

    @Test
    fun `english label wider than its slot shrinks to fit the padded width`() {
        // 360dp 宽屏上四等分后 Subscribed 略宽于「格宽 − 两侧 4dp 留白」。
        val scale = pillLabelScale(widestPx = 192f, slotWidthPx = 199f, sidePaddingPx = 10f)
        assertEquals(179f / 192f, scale, 0.0001f)
    }

    @Test
    fun `scale never drops below the minimum`() {
        assertEquals(PILL_LABEL_MIN_SCALE, pillLabelScale(widestPx = 400f, slotWidthPx = 100f, sidePaddingPx = 10f), 0f)
        assertEquals(PILL_LABEL_MIN_SCALE, pillLabelScale(widestPx = 100f, slotWidthPx = 10f, sidePaddingPx = 10f), 0f)
    }

    @Test
    fun `missing measurement keeps full size`() {
        assertEquals(1f, pillLabelScale(widestPx = 0f, slotWidthPx = 100f, sidePaddingPx = 10f), 0f)
    }
}
