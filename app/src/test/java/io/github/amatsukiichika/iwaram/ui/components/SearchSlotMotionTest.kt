package io.github.amatsukiichika.iwaram.ui.components

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 搜索槽展开 / 收起曲线的回归护栏：必须与按钮菜单（[AnchorMenuMotion]）是同一套弹簧与特效，
 * 端点精确，过冲只有一次且幅度很小（不来回抖）。
 */
class SearchSlotMotionTest {

    private val anchor = Rect(0f, 0f, 44f, 44f)
    private val card = Rect(0f, 0f, 300f, 44f)

    @Test
    fun `open frame starts collapsed and ends settled`() {
        val start = SearchSlotMotion.openFrame(0f)
        assertEquals(0f, start.progress, 0f)
        assertEquals(0f, start.settled, 0f)
        assertEquals(0f, start.contentAlpha, 0f)
        assertEquals(0f, start.surfaceBlur, 0f)

        val end = SearchSlotMotion.openFrame(SearchSlotMotion.OPEN_SECONDS)
        assertEquals(SearchSlotMotion.settledFrame(), end)
        assertEquals(1f, end.progress, 0f)
        assertEquals(1f, end.contentAlpha, 0f)
        assertEquals(0f, end.contentBlur, 0f)
    }

    @Test
    fun `open curve and effects match the anchor menu expansion`() {
        for (i in 0..45) {
            val seconds = i / 100f
            val menu = AnchorMenuMotion.openFrame(seconds, anchor, card)
            val slot = SearchSlotMotion.openFrame(seconds)
            // 与菜单展开同一根弹簧、同一条整面模糊脉冲、同一条内容模糊曲线。
            // 进度取菜单面板宽度在 触发区→卡片 之间的归一化位置（与菜单实际形变逐帧一致）。
            val menuProgress = (menu.panel.width - anchor.width) / (card.width - anchor.width)
            assertEquals(menuProgress, slot.progress, 1e-4f)
            assertEquals(menu.surfaceBlur, slot.surfaceBlur, 1e-5f)
            assertEquals(menu.contentBlur, slot.contentBlur, 1e-5f)
            assertEquals(menu.contentAlpha, slot.contentAlpha, 1e-5f)
        }
    }

    @Test
    fun `open has one small overshoot and settles without wobble`() {
        var maxProgress = 0f
        var maxAt = 0f
        var seconds = 0f
        while (seconds <= SearchSlotMotion.OPEN_SECONDS) {
            val p = SearchSlotMotion.openFrame(seconds).progress
            if (p > maxProgress) {
                maxProgress = p
                maxAt = seconds
            }
            assertTrue("progress must never dip below zero", p >= 0f)
            seconds += 0.002f
        }
        assertTrue("expected a small overshoot, got $maxProgress", maxProgress > 1f)
        assertTrue("overshoot too large: $maxProgress", maxProgress < 1.03f)
        assertTrue("overshoot should land in the middle of the timeline, at $maxAt", maxAt in 0.15f..0.35f)
        // 落定后精确回到 1，不残留振荡。
        assertEquals(1f, SearchSlotMotion.openFrame(SearchSlotMotion.OPEN_SECONDS).progress, 0f)
        assertEquals(1f, SearchSlotMotion.openFrame(SearchSlotMotion.OPEN_SECONDS + 0.1f).progress, 0f)
    }

    @Test
    fun `surface blur peaks near seven dp and clears before the open finishes`() {
        var peak = 0f
        for (i in 0..20) {
            peak = maxOf(peak, SearchSlotMotion.openFrame(i / 100f).surfaceBlur)
        }
        assertTrue("surface blur peak expected near 7dp, got $peak", peak in 6.5f..7f)
        assertEquals(0f, SearchSlotMotion.openFrame(0.19f).surfaceBlur, 0f)
        assertEquals(0f, SearchSlotMotion.openFrame(SearchSlotMotion.OPEN_SECONDS).surfaceBlur, 0f)
    }

    @Test
    fun `close starts settled and ends exactly collapsed`() {
        val start = SearchSlotMotion.closeFrame(0f, SearchSlotMotion.OPEN_SECONDS)
        assertEquals(SearchSlotMotion.settledFrame(), start)

        val end = SearchSlotMotion.closeFrame(SearchSlotMotion.OPEN_SECONDS, SearchSlotMotion.OPEN_SECONDS)
        assertEquals(0f, end.progress, 0f)
        assertEquals(0f, end.settled, 0f)
        assertEquals(0f, end.contentAlpha, 0f)
    }

    @Test
    fun `close never shrinks below the collapsed circle`() {
        var seconds = 0f
        while (seconds <= SearchSlotMotion.OPEN_SECONDS + 0.05f) {
            val frame = SearchSlotMotion.closeFrame(seconds, SearchSlotMotion.OPEN_SECONDS)
            assertTrue("progress should stay >= 0 during close, got ${frame.progress} at $seconds", frame.progress >= 0f)
            assertTrue(frame.progress <= 1f + 1e-5f)
            assertTrue(frame.contentAlpha in 0f..1f)
            seconds += 0.002f
        }
    }

    @Test
    fun `interrupted open closes continuously from its current progress`() {
        val interrupt = 0.1f
        val duringOpen = SearchSlotMotion.openFrame(interrupt)
        val firstClose = SearchSlotMotion.closeFrame(0f, interrupt)
        assertEquals(duringOpen.progress, firstClose.progress, 1e-5f)
        assertEquals(duringOpen.contentAlpha, firstClose.contentAlpha, 1e-5f)
        // 打断后 450ms 同样精确收回圆球。
        assertEquals(0f, SearchSlotMotion.closeFrame(SearchSlotMotion.OPEN_SECONDS, interrupt).progress, 0f)
    }

    @Test
    fun `collapsed chips stay visible even when they are wider than the slot`() {
        // 静止收起态：窄屏 / 大字号下 chip 甚至比整条槽还宽，也不能被几何淡出隐藏。
        assertEquals(
            1f,
            searchSlotChipAlpha(collapsedAtRest = true, fullWidthDp = 276f, trailingWidthDp = 250f, pillWidthDp = 44f),
            0f
        )
        assertEquals(
            1f,
            searchSlotChipAlpha(collapsedAtRest = true, fullWidthDp = 336f, trailingWidthDp = 200f, pillWidthDp = 44f),
            0f
        )
    }

    @Test
    fun `chips fade only while the sliding pill reaches them`() {
        // 展开动画：胶囊盖过 chip 左边 → 0；还有一段距离 → 1；过渡带内按距离线性淡出。
        assertEquals(
            0f,
            searchSlotChipAlpha(collapsedAtRest = false, fullWidthDp = 336f, trailingWidthDp = 200f, pillWidthDp = 300f),
            0f
        )
        assertEquals(
            1f,
            searchSlotChipAlpha(collapsedAtRest = false, fullWidthDp = 336f, trailingWidthDp = 200f, pillWidthDp = 44f),
            0f
        )
        assertEquals(
            0.5f,
            searchSlotChipAlpha(collapsedAtRest = false, fullWidthDp = 336f, trailingWidthDp = 200f, pillWidthDp = 123f),
            1e-4f
        )
    }
}
