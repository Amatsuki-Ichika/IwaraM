package io.github.amatsukiichika.iwaram.ui.splash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SplashTimelineTest {

    @Test
    fun `phases switch at the merge, beat and zoom boundaries`() {
        assertEquals(SplashTimeline.Phase.MERGE, SplashTimeline.phaseAt(0f))
        assertEquals(SplashTimeline.Phase.MERGE, SplashTimeline.phaseAt(SplashTimeline.MERGE_START_MS.toFloat()))
        assertEquals(SplashTimeline.Phase.MERGE, SplashTimeline.phaseAt(SplashTimeline.MERGE_END_MS - 1f))
        assertEquals(SplashTimeline.Phase.BEAT, SplashTimeline.phaseAt(SplashTimeline.MERGE_END_MS.toFloat()))
        assertEquals(SplashTimeline.Phase.ZOOM, SplashTimeline.phaseAt(SplashTimeline.ZOOM_START_MS.toFloat()))
        assertEquals(SplashTimeline.Phase.DONE, SplashTimeline.phaseAt(SplashTimeline.TOTAL_MS.toFloat()))
    }

    @Test
    fun `merge progress starts at zero and ends at one`() {
        assertEquals(0f, SplashTimeline.mergeProgress(0f), 0f)
        assertEquals(0f, SplashTimeline.mergeProgress(SplashTimeline.MERGE_START_MS.toFloat()), 0f)
        assertEquals(1f, SplashTimeline.mergeProgress(SplashTimeline.MERGE_END_MS.toFloat()), 0f)
        assertEquals(1f, SplashTimeline.mergeProgress(SplashTimeline.TOTAL_MS.toFloat()), 0f)
    }

    @Test
    fun `merge bezier is monotonic between its endpoints`() {
        assertEquals(0f, SplashTimeline.cubicBezier(0.7f, 0f, 0.2f, 1f, 0f), 1e-4f)
        assertEquals(1f, SplashTimeline.cubicBezier(0.7f, 0f, 0.2f, 1f, 1f), 1e-4f)
        var previous = 0f
        for (step in 0..100) {
            val value = SplashTimeline.cubicBezier(0.7f, 0f, 0.2f, 1f, step / 100f)
            assertTrue(value >= previous - 1e-4f)
            previous = value
        }
    }

    @Test
    fun `motion blur samples are clamped before the merge starts`() {
        for (index in 0 until SplashTimeline.GHOST_COUNT) {
            assertEquals(0f, SplashTimeline.ghostMergeProgress(index, SplashTimeline.MERGE_START_MS.toFloat()), 0f)
        }
        assertTrue(SplashTimeline.ghostMergeProgress(0, SplashTimeline.MERGE_END_MS.toFloat()) < 1f)
    }

    @Test
    fun `home veil holds until the hole opens, then fades linearly before the zoom ends`() {
        val zoomStart = SplashTimeline.ZOOM_START_MS.toFloat()
        assertEquals(1f, SplashTimeline.veilAlpha(zoomStart), 0f)
        assertEquals(1f, SplashTimeline.veilAlpha(zoomStart + SplashTimeline.VEIL_DELAY_MS), 0f)
        val middle = zoomStart + SplashTimeline.VEIL_DELAY_MS + SplashTimeline.VEIL_MS / 2f
        assertEquals(0.5f, SplashTimeline.veilAlpha(middle), 0.01f)
        val gone = zoomStart + SplashTimeline.VEIL_DELAY_MS + SplashTimeline.VEIL_MS
        assertEquals(0f, SplashTimeline.veilAlpha(gone), 0f)
        assertEquals(0f, SplashTimeline.veilAlpha(SplashTimeline.TOTAL_MS.toFloat()), 0f)
        assertTrue(gone < SplashTimeline.TOTAL_MS)
    }

    @Test
    fun `bar keeps its icon size until landing, then tucks its ends inside the triangle`() {
        assertEquals(1f, SplashTimeline.barScaleY(0f), 0f)
        assertEquals(1f - SplashTimeline.BAR_SQUEEZE, SplashTimeline.barScaleY(1f), 1e-6f)
        assertTrue(SplashTimeline.barScaleY(0.5f) < 1f)
    }

    @Test
    fun `bar lands centered on the triangle's left rim instead of overshooting into the hole`() {
        // 645×413 画布：三角左边竖条中心 x≈393（竖条左缘 378.5、播放孔左缘 407.5），竖条宽 31。
        val barCenter = SplashTimeline.BAR_TRAVEL * 645f + 15.5f
        assertTrue(barCenter in 391.5f..394.5f)
    }

    @Test
    fun `zoom scale starts at one and reaches sixty`() {
        assertEquals(1f, SplashTimeline.zoomScale(SplashTimeline.ZOOM_START_MS.toFloat()), 0f)
        assertEquals(SplashTimeline.ZOOM_SCALE_END, SplashTimeline.zoomScale(SplashTimeline.TOTAL_MS.toFloat()), 1e-3f)
        var previous = 0f
        for (ms in SplashTimeline.ZOOM_START_MS..SplashTimeline.TOTAL_MS) {
            val value = SplashTimeline.zoomScale(ms.toFloat())
            assertTrue(value >= previous)
            previous = value
        }
    }

    @Test
    fun `triangle hole opens in the first seventy milliseconds of the zoom`() {
        assertEquals(0f, SplashTimeline.holeOpen(SplashTimeline.ZOOM_START_MS.toFloat()), 0f)
        assertEquals(1f, SplashTimeline.holeOpen((SplashTimeline.ZOOM_START_MS + SplashTimeline.HOLE_OPEN_MS).toFloat()), 0f)
        assertEquals(1f, SplashTimeline.holeOpen(SplashTimeline.TOTAL_MS.toFloat()), 0f)
    }
}
