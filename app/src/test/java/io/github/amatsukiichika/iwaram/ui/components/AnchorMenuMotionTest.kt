package io.github.amatsukiichika.iwaram.ui.components

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * 小菜单弹簧形变（[AnchorMenuMotion]）的回归护栏。
 *
 * 每个用例盯一帧的硬约束：起手胶囊、落位卡片、延迟收角、两条模糊的时间窗、
 * 触发副本的缩小淡出；收起按展开空间阶段倒放、时间沿用展开正向弹簧并铺满全长，
 * 特效按目标/源头对调，且曲线节奏不随触发区宽度/选项改变。
 */
class AnchorMenuMotionTest {

    /** 触发区：80×36dp。 */
    private val anchor = Rect(left = 100f, top = 40f, right = 180f, bottom = 76f)

    /** 菜单卡：200×300dp。 */
    private val card = Rect(left = 0f, top = 0f, right = 200f, bottom = 300f)

    private val dp = 0.01f
    private val unit = 0.001f

    @Test
    fun `打开首帧就是触发区本身`() {
        val frame = AnchorMenuMotion.openFrame(0f, anchor, card)
        assertRect(frame.panel, anchor)
        assertEquals(frame.panel.height / 2f, frame.cornerRadius, dp)
        assertEquals(0f, frame.contentAlpha, unit)
        assertEquals(1f, frame.copyAlpha, unit)
        assertEquals(1f, frame.copyScale, unit)
        assertEquals(anchor.center, frame.copyCenter)
        assertEquals(0f, frame.surfaceBlur, unit)
    }

    @Test
    fun `打开结束落在菜单卡上并清掉模糊`() {
        val frame = AnchorMenuMotion.openFrame(AnchorMenuMotion.OPEN_SECONDS, anchor, card)
        assertRect(frame.panel, card)
        assertEquals(16f, frame.cornerRadius, dp)
        assertEquals(1f, frame.contentScale, unit)
        assertEquals(1f, frame.contentAlpha, unit)
        assertEquals(0f, frame.contentBlur, dp)
        assertEquals(0f, frame.surfaceBlur, dp)
        assertEquals(0f, frame.copyAlpha, unit)
        assertEquals(1f, frame.fillProgress, unit)
    }

    @Test
    fun `整面动态模糊在 60ms 达峰并在 190ms 清掉`() {
        assertEquals(7f, AnchorMenuMotion.openFrame(0.06f, anchor, card).surfaceBlur, unit)
        val rising = AnchorMenuMotion.openFrame(0.03f, anchor, card).surfaceBlur
        val falling = AnchorMenuMotion.openFrame(0.12f, anchor, card).surfaceBlur
        assertTrue("上升段应在 0..7 之间", rising > 0f && rising < 7f)
        assertTrue("下降段应在 0..7 之间", falling > 0f && falling < 7f)
        assertEquals(0f, AnchorMenuMotion.openFrame(0.19f, anchor, card).surfaceBlur, unit)
    }

    @Test
    fun `内容模糊跟着弹簧走并在结束时归零`() {
        assertTrue(AnchorMenuMotion.openFrame(0.06f, anchor, card).contentBlur > 0f)
        assertEquals(
            0f,
            AnchorMenuMotion.openFrame(AnchorMenuMotion.OPEN_SECONDS, anchor, card).contentBlur,
            dp
        )
    }

    @Test
    fun `圆角从触发区胶囊收拢到 16dp`() {
        val early = AnchorMenuMotion.openFrame(0.03f, anchor, card)
        val mid = AnchorMenuMotion.openFrame(0.2f, anchor, card)
        val end = AnchorMenuMotion.openFrame(AnchorMenuMotion.OPEN_SECONDS, anchor, card)
        assertEquals(18f, early.cornerRadius, dp)
        assertTrue("中段仍应圆于最终形态", mid.cornerRadius > 16f)
        assertEquals(16f, end.cornerRadius, dp)
    }

    @Test
    fun `触发副本在打开早期缩小淡出`() {
        val early = AnchorMenuMotion.openFrame(0.02f, anchor, card)
        val end = AnchorMenuMotion.openFrame(AnchorMenuMotion.OPEN_SECONDS, anchor, card)
        assertTrue(early.copyScale < 1f)
        assertTrue(early.copyAlpha < 1f)
        assertEquals(0f, end.copyAlpha, unit)
    }

    @Test
    fun `收起首帧就是落定的菜单卡`() {
        val frame = AnchorMenuMotion.closeFrame(0f, AnchorMenuMotion.OPEN_SECONDS, anchor, card)
        assertSameFrame("首帧", frame, AnchorMenuMotion.settledFrame(card))
        assertRect(frame.panel, card)
        assertEquals(1f, frame.contentAlpha, unit)
        assertEquals(0f, frame.copyAlpha, unit)
        assertEquals(1f, frame.fillProgress, unit)
    }

    @Test
    fun `收起与展开等长并沿用正向弹簧先快后慢带一次过冲`() {
        val open = AnchorMenuMotion.OPEN_SECONDS
        assertEquals(0f, AnchorMenuMotion.closeProgress(0f), unit)
        assertEquals(1f, AnchorMenuMotion.closeProgress(open), unit)

        var peak = 0f
        var peakTime = 0f
        val steps = 4500
        for (i in 0..steps) {
            val t = open * i / steps
            val p = AnchorMenuMotion.closeProgress(t)
            if (p > peak) {
                peak = p
                peakTime = t
            }
        }
        assertTrue("只应有一次小幅过冲", peak > 1.015f && peak < 1.05f)
        assertTrue("过冲应在末段落定前完成", peakTime > 0.24f && peakTime < 0.34f)
        assertTrue("进度在末尾前已到达 1 以上", AnchorMenuMotion.closeProgress(open * 0.75f) > 1f)

        val first100ms = AnchorMenuMotion.closeProgress(0.1f)
        val next100ms = AnchorMenuMotion.closeProgress(0.2f) - AnchorMenuMotion.closeProgress(0.1f)
        assertTrue("前段变化应明显快于后段", first100ms > next100ms * 1.3f)
        assertTrue("前 100ms 应已走掉大半", first100ms > 0.5f)
        assertTrue(
            "最后 150ms 只在过冲落定",
            abs(AnchorMenuMotion.closeProgress(open) - AnchorMenuMotion.closeProgress(0.3f)) < 0.03f
        )
    }

    @Test
    fun `收起落定尾巴不会被截断在进度到达 1 时`() {
        val open = AnchorMenuMotion.OPEN_SECONDS
        val late = AnchorMenuMotion.closeFrame(open * 0.65f, open, anchor, card)
        assertTrue("按钮副本仍在过冲中", late.copyScale > 1.01f)
        assertEquals("菜单面此时已淡出", 0f, late.contentAlpha, unit)
        val end = AnchorMenuMotion.closeFrame(open, open, anchor, card)
        assertEquals("落定后副本精确回到 1", 1f, end.copyScale, unit)
    }

    @Test
    fun `收起面板整面模糊由移动速度驱动并随减速清掉`() {
        val start = AnchorMenuMotion.closeFrame(0f, AnchorMenuMotion.OPEN_SECONDS, anchor, card)
        assertEquals("静止起手不模糊", 0f, start.surfaceBlur, unit)

        val early = AnchorMenuMotion.closeFrame(0.0167f, AnchorMenuMotion.OPEN_SECONDS, anchor, card)
        assertTrue("起手圆角接近卡片 16dp", early.cornerRadius < 17f)
        val mid = AnchorMenuMotion.closeFrame(0.1f, AnchorMenuMotion.OPEN_SECONDS, anchor, card)
        assertTrue("快速收缩中段整面明显模糊", mid.surfaceBlur > 1.5f)
        assertTrue("起手加速阶段比峰速中段模糊轻", early.surfaceBlur < mid.surfaceBlur)
        assertTrue("中段圆角朝触发胶囊放开", mid.cornerRadius > 17.3f)
        assertEquals("内容模糊合并进整面吸收模糊", 0f, mid.contentBlur, unit)

        val late = AnchorMenuMotion.closeFrame(0.18f, AnchorMenuMotion.OPEN_SECONDS, anchor, card)
        assertTrue("减速后整面模糊回落", late.surfaceBlur < mid.surfaceBlur)
        assertTrue("末段内容淡出", late.contentAlpha < 0.2f)
        assertTrue("末段底色淡出", late.fillProgress < 0.3f)

        val slowing = AnchorMenuMotion.closeFrame(0.28f, AnchorMenuMotion.OPEN_SECONDS, anchor, card)
        assertEquals("慢下来后动态模糊清到 0", 0f, slowing.surfaceBlur, unit)
        val end = AnchorMenuMotion.closeFrame(
            AnchorMenuMotion.OPEN_SECONDS,
            AnchorMenuMotion.OPEN_SECONDS,
            anchor,
            card
        )
        assertEquals(0f, end.surfaceBlur, unit)
        assertEquals(end.panel.height / 2f, end.cornerRadius, 0.1f)
    }

    @Test
    fun `收起时按钮副本作为目标弹一下并带动态模糊`() {
        val steps = 4500
        val last = (AnchorMenuMotion.OPEN_SECONDS * steps).toInt()
        var firstVisibleTime = -1f
        var firstVisibleCenterY = 0f
        var peakScale = 0f
        var peakScaleTime = 0f
        var peakScaleAlpha = 0f
        var peakScaleBlur = 0f
        var peakScaleCenterY = 0f
        var peakBlur = 0f
        var peakBlurTime = 0f
        for (i in 0..last) {
            val t = i / steps.toFloat()
            val frame = AnchorMenuMotion.closeFrame(t, AnchorMenuMotion.OPEN_SECONDS, anchor, card)
            if (frame.copyAlpha > 0.05f && firstVisibleTime < 0f) {
                firstVisibleTime = t
                firstVisibleCenterY = frame.copyCenter.y
            }
            if (frame.copyScale > peakScale) {
                peakScale = frame.copyScale
                peakScaleTime = t
                peakScaleAlpha = frame.copyAlpha
                peakScaleBlur = frame.copyBlur
                peakScaleCenterY = frame.copyCenter.y
            }
            if (frame.copyBlur > peakBlur) {
                peakBlur = frame.copyBlur
                peakBlurTime = t
            }
        }
        val start = AnchorMenuMotion.closeFrame(0f, AnchorMenuMotion.OPEN_SECONDS, anchor, card)
        assertEquals("收起起手副本隐藏", 0f, start.copyAlpha, unit)
        assertEquals("副本从最小尺寸出发", 0.25f, start.copyScale, unit)
        assertTrue("副本弹过满尺寸再落回", peakScale > 1.01f)
        assertEquals("过冲时副本已完全显形", 1f, peakScaleAlpha, unit)
        assertEquals("过冲时已收掉模糊，清晰弹一下", 0f, peakScaleBlur, 0.2f)
        assertTrue("动态模糊脉冲够明显", peakBlur > 6.5f)
        assertTrue("先模糊显形、再清晰过冲", peakBlurTime < peakScaleTime)
        assertTrue("副本从吸入口弹回", firstVisibleCenterY > anchor.center.y + 1f)
        assertTrue("过冲时副本略微越过触发区中心", peakScaleCenterY < anchor.center.y)

        val end = AnchorMenuMotion.closeFrame(
            AnchorMenuMotion.OPEN_SECONDS,
            AnchorMenuMotion.OPEN_SECONDS,
            anchor,
            card
        )
        assertEquals("末帧缩放精确回到 1", 1f, end.copyScale, unit)
        assertEquals("末帧不透明", 1f, end.copyAlpha, unit)
        assertEquals("末帧回到触发区中心", anchor.center, end.copyCenter)
    }

    @Test
    fun `收起落点与展开首帧逐项重合`() {
        val end = AnchorMenuMotion.closeFrame(
            AnchorMenuMotion.OPEN_SECONDS,
            AnchorMenuMotion.OPEN_SECONDS,
            anchor,
            card
        )
        val open = AnchorMenuMotion.openFrame(0f, anchor, card)
        assertSameFrame("末帧", end, open)
        assertRect(end.panel, anchor)
        assertEquals(end.panel.height / 2f, end.cornerRadius, 0.1f)
        assertTrue("内容应已淡出", end.contentAlpha < 0.01f)
        assertTrue("副本应已回到满不透明", end.copyAlpha > 0.99f)
        assertEquals("副本不应再位移", anchor.center, end.copyCenter)
        assertEquals("副本不应再缩放", 1f, end.copyScale, unit)
        assertTrue("面板底色应已淡出", end.fillProgress < 0.01f)
        assertEquals(0f, end.surfaceBlur, unit)
    }

    @Test
    fun `收起末帧前平滑贴近落点`() {
        val before = AnchorMenuMotion.closeFrame(
            AnchorMenuMotion.OPEN_SECONDS * 0.96f,
            AnchorMenuMotion.OPEN_SECONDS,
            anchor,
            card
        )
        assertTrue("副本接近满不透明", before.copyAlpha > 0.9f)
        assertTrue("面板宽度接近触发区", before.panel.width - anchor.width < 2f)
        assertTrue("内容接近淡出", before.contentAlpha < 0.05f)
        assertTrue("副本缩放接近 1", abs(before.copyScale - 1f) < 0.01f)
    }

    @Test
    fun `不同宽度的触发区共用同一收起时间曲线`() {
        val narrow = Rect(left = 130f, top = 40f, right = 180f, bottom = 76f)
        val wide = Rect(left = 60f, top = 40f, right = 180f, bottom = 76f)
        listOf(0.0167f, 0.05f, 0.1f, 0.18f, 0.281f, 0.35f).forEach { t ->
            val a = AnchorMenuMotion.closeFrame(t, AnchorMenuMotion.OPEN_SECONDS, narrow, card)
            val b = AnchorMenuMotion.closeFrame(t, AnchorMenuMotion.OPEN_SECONDS, wide, card)
            assertEquals("t=$t 内容淡出进度相同", a.contentAlpha, b.contentAlpha, unit)
            assertEquals("t=$t 副本弹入进度相同", a.copyScale, b.copyScale, unit)
            assertEquals("t=$t 副本不透明度相同", a.copyAlpha, b.copyAlpha, unit)
            assertEquals("t=$t 副本模糊相同", a.copyBlur, b.copyBlur, unit)
            assertEquals("t=$t 底色淡出相同", a.fillProgress, b.fillProgress, unit)
            assertEquals("t=$t 高度收缩相同", a.panel.height, b.panel.height, dp)
        }
    }

    @Test
    fun `打开中途收起从打断的那一帧原路退回`() {
        val from = 0.09f
        val begin = AnchorMenuMotion.closeFrame(0f, from, anchor, card)
        assertSameFrame("起手", begin, AnchorMenuMotion.openFrame(from, anchor, card))
        assertTrue("应从当前尺寸继续，而不是跳回整卡", begin.panel.width < card.width)
        val mid = AnchorMenuMotion.closeFrame(
            AnchorMenuMotion.OPEN_SECONDS * 0.3f,
            from,
            anchor,
            card
        )
        assertTrue(
            "中途收起进度一路下降",
            mid.contentAlpha > 0f && mid.contentAlpha < begin.contentAlpha
        )
        assertTrue("中途面板持续缩小", mid.panel.width < begin.panel.width)
        val end = AnchorMenuMotion.closeFrame(
            AnchorMenuMotion.OPEN_SECONDS,
            from,
            anchor,
            card
        )
        assertSameFrame("中途收起的终点", end, AnchorMenuMotion.openFrame(0f, anchor, card))
        assertRect(end.panel, anchor)
        assertEquals(1f, end.copyAlpha, unit)
    }

    @Test
    fun `过冲落定段被打断的收起也从打断帧平滑退回`() {
        val from = 0.22f
        val begin = AnchorMenuMotion.closeFrame(0f, from, anchor, card)
        assertSameFrame("起手", begin, AnchorMenuMotion.openFrame(from, anchor, card))
        val end = AnchorMenuMotion.closeFrame(
            AnchorMenuMotion.OPEN_SECONDS,
            from,
            anchor,
            card
        )
        assertSameFrame("终点", end, AnchorMenuMotion.openFrame(0f, anchor, card))
        val early = AnchorMenuMotion.closeFrame(0.0167f, from, anchor, card)
        assertTrue(
            "起手第一帧只应小幅前进",
            abs(early.contentAlpha - begin.contentAlpha) < 0.2f
        )
        assertTrue(
            "面板顶边平滑收拢，不跳回整卡",
            abs(early.panel.top - begin.panel.top) < 12f
        )
    }

    @Test
    fun `打断收起不改变收起基线的进度节奏`() {
        val from = OPEN_ELAPSED_OVERSHOOT
        listOf(0.0667f, 0.1f, 0.1833f, 0.281f).forEach { t ->
            val interrupted = AnchorMenuMotion.closeFrame(t, from, anchor, card)
            val full = AnchorMenuMotion.closeFrame(t, AnchorMenuMotion.OPEN_SECONDS, anchor, card)
            assertEquals("t=$t 内容淡出节奏一致", full.contentAlpha, interrupted.contentAlpha, unit)
            assertEquals("t=$t 副本弹入节奏一致", full.copyScale, interrupted.copyScale, unit)
            assertEquals("t=$t 副本透明度一致", full.copyAlpha, interrupted.copyAlpha, unit)
        }
    }

    private fun assertSameFrame(tag: String, actual: AnchorMenuFrame, expected: AnchorMenuFrame) {
        assertRect("$tag 面板", actual.panel, expected.panel)
        assertEquals("$tag 圆角", expected.cornerRadius, actual.cornerRadius, dp)
        assertEquals("$tag 内容缩放", expected.contentScale, actual.contentScale, unit)
        assertEquals("$tag 内容透明度", expected.contentAlpha, actual.contentAlpha, unit)
        assertEquals("$tag 内容模糊", expected.contentBlur, actual.contentBlur, dp)
        assertEquals("$tag 整面模糊", expected.surfaceBlur, actual.surfaceBlur, dp)
        assertEquals("$tag 副本中心 x", expected.copyCenter.x, actual.copyCenter.x, dp)
        assertEquals("$tag 副本中心 y", expected.copyCenter.y, actual.copyCenter.y, dp)
        assertEquals("$tag 副本缩放", expected.copyScale, actual.copyScale, unit)
        assertEquals("$tag 副本透明度", expected.copyAlpha, actual.copyAlpha, unit)
        assertEquals("$tag 副本模糊", expected.copyBlur, actual.copyBlur, dp)
        assertEquals("$tag 底色", expected.fillProgress, actual.fillProgress, unit)
    }

    private fun assertRect(actual: Rect, expected: Rect) = assertRect("", actual, expected)

    private fun assertRect(tag: String, actual: Rect, expected: Rect) {
        assertEquals("$tag left", expected.left, actual.left, dp)
        assertEquals("$tag top", expected.top, actual.top, dp)
        assertEquals("$tag right", expected.right, actual.right, dp)
        assertEquals("$tag bottom", expected.bottom, actual.bottom, dp)
    }

    private companion object {
        /** 展开处于过冲落定段（>185ms、<450ms）的打断时刻。 */
        const val OPEN_ELAPSED_OVERSHOOT = 0.22f
    }
}
