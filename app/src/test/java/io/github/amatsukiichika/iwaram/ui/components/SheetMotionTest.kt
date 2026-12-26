package io.github.amatsukiichika.iwaram.ui.components

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 抽屉小倾角模糊淡入 + 居中弹窗上浮的纯函数规则：
 * 起止态、轻倾角与模糊峰值、翻正晚于位置、遮罩合成、弹窗轻移淡入。
 */
class SheetMotionTest {

    @Test
    fun sheetStartsAtLowAngleSharpAndFadesIn() {
        val start = sheetMotionFrame(0f)
        assertEquals("starts transparent", 0f, start.alpha, 0.0001f)
        // 和屏幕平面的小倾角：20°~30°，顶部向后（向屏幕内）仰，很轻、几乎看不出旋转。
        assertTrue("starts at a subtle back tilt (got ${start.rotationXDeg})", start.rotationXDeg in -30f..-20f)
        // 静止起点没有动态模糊：模糊由移动速度决定，不是固定起手模糊。
        assertEquals("resting start is sharp", 0f, start.blurDp, 0.0001f)
        assertTrue("starts below", start.translationYDp > 0f)
        assertEquals("pivots at the bottom edge", 1f, start.pivotY, 0.0001f)
        assertEquals("only tilts around X", 0f, start.rotationYDeg, 0.0001f)
        assertEquals(0f, start.rotationZDeg, 0.0001f)
    }

    @Test
    fun sheetSettlesUprightSharpAndOpaque() {
        val end = sheetMotionFrame(1f)
        assertEquals(0f, end.translationXDp, 0.0001f)
        assertEquals(0f, end.translationYDp, 0.0001f)
        assertEquals(1f, end.scaleX, 0.0001f)
        assertEquals(1f, end.scaleY, 0.0001f)
        assertEquals(0f, end.rotationXDeg, 0.0001f)
        assertEquals(0f, end.rotationYDeg, 0.0001f)
        assertEquals(0f, end.rotationZDeg, 0.0001f)
        assertEquals(28f, end.cornerRadiusDp, 0.0001f)
        assertEquals(1f, end.alpha, 0.0001f)
        assertEquals(0f, end.blurDp, 0.0001f)
        assertEquals(1f, end.contentAlpha, 0.0001f)
    }

    @Test
    fun rotationStraightensLaterThanTheSlideSoTheLowAngleIsVisible() {
        // t = 0.35：位置已走掉不少，角度仍保留相当一部分 → 先看见小角度，再经过它翻正。
        val start = sheetMotionFrame(0f)
        val early = sheetMotionFrame(0.35f)
        val rotLeftFraction = abs(early.rotationXDeg) / abs(start.rotationXDeg)
        val shiftLeftFraction = early.translationYDp / start.translationYDp
        assertTrue(
            "rotation should lag behind movement: rotLeft=$rotLeftFraction shiftLeft=$shiftLeftFraction",
            rotLeftFraction > shiftLeftFraction + 0.1f
        )
    }

    @Test
    fun blurAppearsOnlyWhileTheSheetMovesFastAndClearsWhenItStops() {
        val start = sheetMotionFrame(0f)
        val early = sheetMotionFrame(0.1f)
        val mid = sheetMotionFrame(0.5f)
        val late = sheetMotionFrame(0.9f)
        val end = sheetMotionFrame(1f)
        assertEquals("still at start: no blur", 0f, start.blurDp, 0.0001f)
        assertTrue("fast early slide is blurred (${early.blurDp})", early.blurDp > 1f)
        assertTrue("mid-flight is blurred (${mid.blurDp})", mid.blurDp > 1f)
        assertTrue("blur fades as the sheet slows", late.blurDp < mid.blurDp)
        assertEquals("settled: no blur", 0f, end.blurDp, 0.0001f)
        assertEquals("nearly stopped is already sharp", 0f, sheetMotionFrame(0.99f).blurDp, 0.0001f)
        assertTrue("shadow deepens", end.shadowElevationDp > start.shadowElevationDp)
    }

    @Test
    fun scrimProgressCombinesOpenAndDrag() {
        assertEquals(0f, sheetScrimProgress(0f, 0f), 0.0001f)
        assertEquals(1f, sheetScrimProgress(1f, 0f), 0.0001f)
        assertEquals(0.5f, sheetScrimProgress(1f, 0.5f), 0.0001f)
        assertEquals(0.5f, sheetScrimProgress(0.5f, 0f), 0.0001f)
        assertEquals(0f, sheetScrimProgress(1f, 1f), 0.0001f)
        assertEquals(0f, sheetScrimProgress(0f, 1f), 0.0001f)
    }

    @Test
    fun dialogRiseStartsSmallAndLowThenSettles() {
        val start = dialogMotionFrame(0f)
        assertEquals(0f, start.alpha, 0.0001f)
        assertEquals(28f, start.translationYDp, 0.0001f)
        assertEquals(0.98f, start.scaleX, 0.0001f)
        assertEquals(start.scaleX, start.scaleY, 0.0001f)

        val mid = dialogMotionFrame(0.5f)
        assertTrue(mid.alpha in 0.4f..0.6f)
        assertTrue(mid.translationYDp < 28f && mid.translationYDp > 0f)
        assertTrue(mid.scaleX > 0.98f && mid.scaleX < 1f)

        val end = dialogMotionFrame(1f)
        assertEquals(1f, end.alpha, 0.0001f)
        assertEquals(0f, end.translationYDp, 0.0001f)
        assertEquals(1f, end.scaleX, 0.0001f)
        assertEquals(1f, end.scaleY, 0.0001f)
    }

    @Test
    fun overlappingDialogsKeepTheScrimAtTheHighestProgress() {
        // 没有弹窗 = 全亮。
        assertEquals(0f, dialogScrimAlpha(emptyList()), 0.0001f)
        // 单个弹窗的遮罩随进度走（入场 0→1、退场 1→0 都经过中间值）。
        assertEquals(0f, dialogScrimAlpha(listOf(0f)), 0.0001f)
        assertEquals(0.6f, dialogScrimAlpha(listOf(0.6f)), 0.0001f)
        // 状态切换：旧弹窗退场 0.4、新弹窗入场 0.6 重叠时取最大值，不闪回亮也不叠加。
        assertEquals(0.6f, dialogScrimAlpha(listOf(0.4f, 0.6f)), 0.0001f)
        assertEquals(0.4f, dialogScrimAlpha(listOf(0.4f, 0.1f)), 0.0001f)
        // 越界值夹到 0..1。
        assertEquals(1f, dialogScrimAlpha(listOf(1.4f)), 0.0001f)
        assertEquals(0f, dialogScrimAlpha(listOf(-0.3f)), 0.0001f)
    }

    @Test
    fun backdropRecedesAndRestores() {
        val closed = sheetBackdropFrame(0f)
        assertEquals(1f, closed.scale, 0.0001f)
        assertEquals(0f, closed.translationYDp, 0.0001f)
        assertEquals(0f, closed.cornerRadiusDp, 0.0001f)
        assertEquals(0f, closed.scrimAlpha, 0.0001f)

        val open = sheetBackdropFrame(1f)
        assertEquals(0.94f, open.scale, 0.0001f)
        assertEquals(-4f, open.translationYDp, 0.0001f)
        assertEquals(22f, open.cornerRadiusDp, 0.0001f)
        assertEquals(SHEET_SCRIM_ALPHA, open.scrimAlpha, 0.0001f)

        val half = sheetBackdropFrame(0.5f)
        assertEquals(0.97f, half.scale, 0.0001f)
        assertTrue(half.cornerRadiusDp in 0f..22f)
        assertEquals(SHEET_SCRIM_ALPHA * 0.5f, half.scrimAlpha, 0.0001f)
    }

}
