package io.github.amatsukiichika.iwaram.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 药丸选择条浮掠动效（[pillIndicatorFrame]）与共享拖选命中：
 * - 唯一样式、不淡出；位移快出慢停；
 * - 模糊是速度驱动的方向性动态模糊：静止 / 慢速为 0，快速移动才拖糊，落定清晰；
 * - 跨段死区与夹取正确。
 */
class PillSelectorMotionTest {

    private val from = PillBox(x = 0f, y = 4f, w = 72f, h = 36f)
    private val to = PillBox(x = 120f, y = 4f, w = 96f, h = 36f)

    @Test
    fun `glide duration is the single fixed pill motion length`() {
        assertEquals(260, PILL_GLIDE_MS)
        assertEquals(260, pillMotionTotalMs())
    }

    @Test
    fun `glide starts and lands on exact boxes without fading or scaling mid-flight`() {
        val start = pillIndicatorFrame(from, to, 0f)
        assertEquals(from.x, start.x, 0.001f)
        assertEquals(from.y, start.y, 0.001f)
        assertEquals(from.w, start.w, 0.001f)
        assertEquals(from.h, start.h, 0.001f)
        assertEquals("resting start is sharp", 0f, start.blurX, 0.001f)
        assertEquals(0f, start.blurY, 0.001f)
        assertEquals(1f, start.alpha, 0.001f)

        val end = pillIndicatorFrame(from, to, 1f)
        assertEquals(to.x, end.x, 0.001f)
        assertEquals(to.y, end.y, 0.001f)
        assertEquals(to.w, end.w, 0.001f)
        assertEquals(to.h, end.h, 0.001f)
        assertEquals(0f, end.blurX, 0.001f)
        assertEquals(0f, end.blurY, 0.001f)
        assertEquals(1f, end.alpha, 0.001f)

        for (i in 0..100) {
            val f = pillIndicatorFrame(from, to, i / 100f)
            assertEquals("never disappears mid-flight", 1f, f.alpha, 0.0001f)
            assertEquals(1f, f.scaleX, 0.0001f)
            assertEquals(1f, f.scaleY, 0.0001f)
        }
    }

    @Test
    fun `glide travels fast out and settles on the target`() {
        val quarter = pillIndicatorFrame(from, to, 0.25f)
        val startCx = from.x + from.w / 2f
        val endCx = to.x + to.w / 2f
        val midCx = quarter.x + quarter.w / 2f
        val progress = (midCx - startCx) / (endCx - startCx)
        assertTrue("fast-out: over half the travel in the first quarter ($progress)", progress > 0.5f)

        var prevCx = startCx
        for (i in 1..100) {
            val f = pillIndicatorFrame(from, to, i / 100f)
            val cx = f.x + f.w / 2f
            assertTrue("monotonic travel", cx >= prevCx - 0.01f)
            prevCx = cx
        }
    }

    @Test
    fun `blur only appears while the pill moves fast and is horizontal for horizontal travel`() {
        val early = pillIndicatorFrame(from, to, 0.1f)
        val mid = pillIndicatorFrame(from, to, 0.5f)
        val late = pillIndicatorFrame(from, to, 0.72f)
        val stopped = pillIndicatorFrame(from, to, 0.85f)
        val end = pillIndicatorFrame(from, to, 1f)

        assertTrue("fast early flight is strongly blurred (${early.blurX})", early.blurX > 5f)
        assertTrue("blur fades as the pill slows", mid.blurX < early.blurX && mid.blurX > 0f)
        assertTrue("slow tail is nearly sharp", late.blurX < mid.blurX)
        assertEquals("once slow enough blur reaches zero", 0f, stopped.blurX, 0.001f)
        assertEquals(0f, end.blurX, 0.001f)
        assertEquals("horizontal travel produces no vertical blur", 0f, mid.blurY, 0.001f)
        assertTrue("blur never exceeds its cap", early.blurX <= PILL_GLIDE_MAX_BLUR_DP + 0.001f)
    }

    @Test
    fun `vertical travel produces vertical blur only`() {
        val above = from.copy(y = 200f)
        val mid = pillIndicatorFrame(from, above, 0.1f)
        assertTrue("downward travel blurs Y (${mid.blurY})", mid.blurY > 1f)
        assertEquals("no horizontal movement means no X blur", 0f, mid.blurX, 0.001f)
    }

    @Test
    fun `stationary or tiny movement stays sharp`() {
        val still = pillIndicatorFrame(from, from, 0.5f)
        assertEquals(0f, still.blurX, 0.001f)
        assertEquals(0f, still.blurY, 0.001f)

        // 位移极小：速度始终低于模糊死区，全程不糊。
        val almost = from.copy(x = from.x + 1f)
        for (i in 0..100) {
            val f = pillIndicatorFrame(from, almost, i / 100f)
            assertEquals("tiny move stays sharp", 0f, f.blurX, 0.001f)
        }
    }

    /* ---------- 共享拖选命中 / 夹取 ---------- */

    private val row = listOf(
        PillBox(0f, 0f, 100f, 36f),
        PillBox(100f, 0f, 100f, 36f),
        PillBox(200f, 0f, 100f, 36f)
    )

    @Test
    fun `hit index follows the segment under the center and clamps outside`() {
        assertEquals(0, pillHitIndex(40f, row, 0f, -1))
        assertEquals(1, pillHitIndex(150f, row, 0f, -1))
        assertEquals(2, pillHitIndex(280f, row, 0f, -1))
        assertEquals(0, pillHitIndex(-30f, row, 0f, -1))
        assertEquals(2, pillHitIndex(400f, row, 0f, -1))
        assertEquals(-1, pillHitIndex(50f, emptyList(), 0f, -1))
    }

    @Test
    fun `dead zone keeps the current segment near the boundary`() {
        // 105 距边界 100 只有 5：死区 8 时保持原段 0；离远一点才切到 1。
        assertEquals(0, pillHitIndex(105f, row, 8f, 0))
        assertEquals(1, pillHitIndex(115f, row, 8f, 0))
        assertEquals(1, pillHitIndex(105f, row, 8f, 1))
        assertEquals(0, pillHitIndex(40f, row, 8f, 0))
    }

    @Test
    fun `dead zone measures from the boundary that was crossed rather than the far edge`() {
        // 195 落在第 1 段里、离目标段右缘 200 只有 5：真正跨过的边界是 100，应切到第 1 段。
        assertEquals(1, pillHitIndex(195f, row, 8f, 0))
        // 同一位置从第 2 段往回拖到第 1 段：边界是第 1 段右缘 200，差 5 < 8，保持第 2 段。
        assertEquals(2, pillHitIndex(195f, row, 8f, 2))
    }

    @Test
    fun `a jump across several segments commits the segment under the center`() {
        // 快速拖动一帧跳过中间的段：不因相邻段死区被拉回原段。
        assertEquals(2, pillHitIndex(205f, row, 8f, 0))
    }

    @Test
    fun `clamp keeps the pill inside the first and last segment`() {
        assertEquals(50f, clampPillCenter(-40f, row, 100f), 0.001f)
        assertEquals(250f, clampPillCenter(999f, row, 100f), 0.001f)
        assertEquals(150f, clampPillCenter(150f, row, 100f), 0.001f)
        // 宽指示器夹在边界内仍保留合法范围：中心 ∈ [40, 260]。
        assertEquals(40f, clampPillCenter(10f, row, 80f), 0.001f)
        assertEquals(260f, clampPillCenter(400f, row, 80f), 0.001f)
    }
}
