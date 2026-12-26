package io.github.amatsukiichika.iwaram.ui.browse

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 骨架屏配色必须跟随明暗主题：
 * 浅色下不能再用深色的 #252932（真机浅色模式里骨架仍是黑块）；深色保持原配色不回归。
 */
class SkeletonPaletteTest {

    private val lightCard = Color(0xFFF1F4FC)
    private val lightOnSurface = Color(0xFF191C20)
    private val darkCard = Color(0xFF232832)
    private val darkOnSurface = Color(0xFFE3E3E8)

    @Test
    fun `dark palette keeps the original deep base and subtle shimmer`() {
        val p = skeletonPalette(dark = true, cardColor = darkCard, onSurface = darkOnSurface)
        assertEquals(Color(0xFF252932), p.base)
        assertEquals(0.10f, p.shine.alpha, 0.002f)
    }

    @Test
    fun `light palette is a light gray derived from the card, not the dark base`() {
        val p = skeletonPalette(dark = false, cardColor = lightCard, onSurface = lightOnSurface)
        assertTrue("浅色骨架底块亮度应远高于深色底：${p.base.luminance()}", p.base.luminance() > 0.6f)
        assertTrue("浅色骨架底块应比卡片底色略深：card=${lightCard.luminance()} base=${p.base.luminance()}",
            p.base.luminance() < lightCard.luminance())
        assertTrue("浅色微光应明显亮于深色档：${p.shine.alpha}", p.shine.alpha > 0.3f)
    }
}
