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
    fun `glyph box maps the drawn white pixels back to the mark box`() {
        // 像素外框取 350×226（与 Android 16 实测一致）：等比缩放、中心对齐。
        val rect = SplashTimeline.markRectForGlyphBox(left = 364f, top = 1086f, width = 350f, height = 226f)!!
        val scale = (350f / (SplashTimeline.GLYPH_MAX_X - SplashTimeline.GLYPH_MIN_X) +
            226f / (SplashTimeline.GLYPH_MAX_Y - SplashTimeline.GLYPH_MIN_Y)) / 2f
        assertEquals(350f / (SplashTimeline.GLYPH_MAX_X - SplashTimeline.GLYPH_MIN_X), scale, 0.002f)
        val glyphCenterX = 364f + 175f
        val glyphCenterY = 1086f + 113f
        val localCenterX = (SplashTimeline.GLYPH_MIN_X + SplashTimeline.GLYPH_MAX_X) / 2f
        val localCenterY = (SplashTimeline.GLYPH_MIN_Y + SplashTimeline.GLYPH_MAX_Y) / 2f
        assertEquals(glyphCenterX - localCenterX * scale, rect.left, 1e-3f)
        assertEquals(glyphCenterY - localCenterY * scale, rect.top, 1e-3f)
        assertEquals(SplashTimeline.MARK_VIEW_WIDTH * scale, rect.width, 1e-3f)
        assertEquals(SplashTimeline.MARK_VIEW_HEIGHT * scale, rect.height, 1e-3f)
        // 换算后标志的实际外框必须与量到的像素外框重合（所见即所得；平均缩放带来的误差 < 0.5px）。
        val glyphLeft = rect.left + SplashTimeline.GLYPH_MIN_X * scale
        val glyphTop = rect.top + SplashTimeline.GLYPH_MIN_Y * scale
        assertEquals(364f, glyphLeft, 0.5f)
        assertEquals(1086f, glyphTop, 0.5f)
        assertEquals(350f, (SplashTimeline.GLYPH_MAX_X - SplashTimeline.GLYPH_MIN_X) * scale, 0.5f)
        assertEquals(226f, (SplashTimeline.GLYPH_MAX_Y - SplashTimeline.GLYPH_MIN_Y) * scale, 0.5f)
    }

    @Test
    fun `glyph box rejects a square card or a stretched glyph`() {
        // OEM 白底板：整块方框都是亮像素 → 长宽比与标志不符，拒绝。
        assertEquals(null, SplashTimeline.markRectForGlyphBox(0f, 0f, 504f, 504f))
        // 非等比拉伸（宽高比偏差 > 6%）→ 拒绝。
        assertEquals(null, SplashTimeline.markRectForGlyphBox(0f, 0f, 350f, 300f))
        // 无效尺寸 → 拒绝。
        assertEquals(null, SplashTimeline.markRectForGlyphBox(0f, 0f, 0f, 226f))
        assertEquals(null, SplashTimeline.markRectForGlyphBox(0f, 0f, 350f, -1f))
    }

    @Test
    fun `adaptive layer model matches the Android 16 measurement`() {
        // AOSP Android 16（1080×2400，420dpi）：iconView 是 504×504px、位于 (288,948)。
        // 平台按 108dp 图层画 75.9×49.04dp 的 splash_mark 画布：标志实际宽约 350px，不是 504px。
        val rect = SplashTimeline.markRectForIconViewLayer(
            iconLeft = 288f, iconTop = 948f, iconWidth = 504f, iconHeight = 504f
        )!!
        val scale = (504f / SplashTimeline.SYSTEM_ICON_LAYER_DP) *
            (SplashTimeline.SYSTEM_DRAWABLE_WIDTH_DP / SplashTimeline.SYSTEM_VIEWPORT_WIDTH)
        assertEquals(645f * scale, rect.width, 0.1f)
        assertEquals(413f * scale, rect.height, 0.1f)
        // 标志盒子的宽约 351.5px —— 与实测外框 350px 相差不到 1%；旧模型（按图标视图 centerInside）
        // 算成 500px，正是「动画标志比系统图标大一圈」的根因。
        assertTrue(rect.width in 349f..353f)
        assertTrue(rect.width < 504f * 0.72f)
        val glyphLeft = rect.left + SplashTimeline.GLYPH_MIN_X * scale
        val glyphWidth = (SplashTimeline.GLYPH_MAX_X - SplashTimeline.GLYPH_MIN_X) * scale
        assertEquals(364f, glyphLeft, 1.5f)
        assertEquals(350f, glyphWidth, 1.5f)
        // 水平居中于图标视图：标志外框中心 = 图标视图中心。
        assertEquals(288f + 252f, glyphLeft + glyphWidth / 2f, 0.5f)
    }

    @Test
    fun `adaptive layer model agrees with the glyph box conversion`() {
        // 两种换算互逆：把模型算出的标志外框喂给像素换算，得到同一个标志盒子。
        val model = SplashTimeline.markRectForIconViewLayer(0f, 0f, 600f, 600f)!!
        val scale = model.width / SplashTimeline.MARK_VIEW_WIDTH
        val glyphWidth = (SplashTimeline.GLYPH_MAX_X - SplashTimeline.GLYPH_MIN_X) * scale
        val glyphHeight = (SplashTimeline.GLYPH_MAX_Y - SplashTimeline.GLYPH_MIN_Y) * scale
        val glyphLeft = model.left + SplashTimeline.GLYPH_MIN_X * scale
        val glyphTop = model.top + SplashTimeline.GLYPH_MIN_Y * scale
        val fromGlyph = SplashTimeline.markRectForGlyphBox(glyphLeft, glyphTop, glyphWidth, glyphHeight)!!
        assertEquals(model.left, fromGlyph.left, 1e-2f)
        assertEquals(model.top, fromGlyph.top, 1e-2f)
        assertEquals(model.width, fromGlyph.width, 1e-2f)
        assertEquals(model.height, fromGlyph.height, 1e-2f)
    }

    @Test
    fun `adaptive layer model scales with the icon area and rejects unmeasured views`() {
        val phone = SplashTimeline.markRectForIconViewLayer(0f, 0f, 504f, 504f)!!
        val tablet = SplashTimeline.markRectForIconViewLayer(0f, 0f, 756f, 756f)!!
        assertEquals(1.5f, tablet.width / phone.width, 1e-3f)
        assertEquals(1.5f, tablet.height / phone.height, 1e-3f)
        // 宽扁视图按短边（500）缩放，不会溢出图标视图。
        val wide = SplashTimeline.markRectForIconViewLayer(0f, 0f, 900f, 500f)!!
        val short = SplashTimeline.markRectForIconViewLayer(0f, 0f, 500f, 500f)!!
        assertEquals(short.width, wide.width, 1e-3f)
        assertEquals(null, SplashTimeline.markRectForIconViewLayer(0f, 0f, 0f, 100f))
        assertEquals(null, SplashTimeline.markRectForIconViewLayer(0f, 0f, 100f, 0f))
        assertEquals(null, SplashTimeline.markRectForIconViewLayer(0f, 0f, -1f, -1f))
    }
}
