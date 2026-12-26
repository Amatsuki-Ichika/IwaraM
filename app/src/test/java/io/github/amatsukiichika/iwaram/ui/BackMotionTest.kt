package io.github.amatsukiichika.iwaram.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 预测返回动效规格（纯逻辑）：
 * - 三组存储值映射与回退默认；
 * - 四种设计的页面变换（现状滑出 / 轻抬 / 分移 / 卷帘）在两端与中段的性质；
 * - 底层让位位移与压暗强度；
 * - 退场时长采用所选上限。
 */
class BackMotionTest {

    @Test
    fun `stored values map with defaults and fall back on unknown values`() {
        assertEquals(BackMotionStyle.SLIDE, BackMotionStyle.DEFAULT)
        assertEquals(BackMotionStyle.SLIDE, BackMotionStyle.fromStored(0))
        assertEquals(BackMotionStyle.LIFT, BackMotionStyle.fromStored(1))
        assertEquals(BackMotionStyle.SPLIT, BackMotionStyle.fromStored(2))
        assertEquals(BackMotionStyle.CURTAIN, BackMotionStyle.fromStored(3))
        assertEquals(BackMotionStyle.SLIDE, BackMotionStyle.fromStored(9))
        // 旧版本残留 / 越界值不应崩，都回退默认
        assertEquals(BackMotionStyle.SLIDE, BackMotionStyle.fromStored(-1))

        assertEquals(BackMotionCurve.DECEL, BackMotionCurve.fromStored(0))
        assertEquals(BackMotionCurve.STANDARD, BackMotionCurve.fromStored(1))
        assertEquals(BackMotionCurve.GENTLE, BackMotionCurve.fromStored(2))
        assertEquals(BackMotionCurve.DECEL, BackMotionCurve.fromStored(5))

        assertEquals(220, BackMotionDuration.fromStored(0).ms)
        assertEquals(320, BackMotionDuration.fromStored(1).ms)
        assertEquals(420, BackMotionDuration.fromStored(2).ms)
        assertEquals(BackMotionDuration.STANDARD, BackMotionDuration.fromStored(5))
    }

    @Test
    fun `slide keeps the existing full-width translation with no scale or clip`() {
        val start = backPageState(BackMotionStyle.SLIDE, 0f)
        assertEquals(0f, start.translationFraction)
        assertEquals(1f, start.scale)
        assertEquals(0f, start.cornerRadiusDp)
        assertEquals(0f, start.clipLeftFraction)
        val mid = backPageState(BackMotionStyle.SLIDE, 0.4f)
        assertEquals(0.4f, mid.translationFraction)
        assertEquals(1f, mid.scale)
        val end = backPageState(BackMotionStyle.SLIDE, 1f)
        assertEquals(1f, end.translationFraction)
    }

    @Test
    fun `lift slides out while shrinking and rounding the page`() {
        val start = backPageState(BackMotionStyle.LIFT, 0f)
        assertEquals(1f, start.scale)
        assertEquals(0f, start.cornerRadiusDp)
        val mid = backPageState(BackMotionStyle.LIFT, 0.5f)
        assertEquals(0.5f, mid.translationFraction)
        assertEquals(0.97f, mid.scale, 0.0001f)
        assertEquals(14f, mid.cornerRadiusDp, 0.0001f)
        val end = backPageState(BackMotionStyle.LIFT, 1f)
        assertEquals(1f, end.translationFraction)
        assertEquals(0.94f, end.scale, 0.0001f)
        assertEquals(28f, end.cornerRadiusDp, 0.0001f)
    }

    @Test
    fun `split slides full width with a 20dp corner while moving`() {
        val start = backPageState(BackMotionStyle.SPLIT, 0f)
        assertEquals(0f, start.cornerRadiusDp)
        val mid = backPageState(BackMotionStyle.SPLIT, 0.5f)
        assertEquals(0.5f, mid.translationFraction)
        assertEquals(1f, mid.scale)
        assertEquals(20f, mid.cornerRadiusDp)
        assertEquals(1f, backPageState(BackMotionStyle.SPLIT, 1f).translationFraction)
    }

    @Test
    fun `curtain does not translate the page and clips from the left edge`() {
        val start = backPageState(BackMotionStyle.CURTAIN, 0f)
        assertEquals(0f, start.translationFraction)
        assertEquals(0f, start.clipLeftFraction)
        val mid = backPageState(BackMotionStyle.CURTAIN, 0.35f)
        assertEquals(0f, mid.translationFraction)
        assertEquals(0.35f, mid.clipLeftFraction)
        assertEquals(1f, mid.scale)
        val end = backPageState(BackMotionStyle.CURTAIN, 1f)
        assertEquals(1f, end.clipLeftFraction)
    }

    @Test
    fun `cover shift and dim follow the chosen design`() {
        val width = 1000f
        val defaultShift = 200f
        assertEquals(200f, backCoverShiftPx(BackMotionStyle.SLIDE, width, defaultShift), 0.001f)
        assertEquals(0f, backCoverShiftPx(BackMotionStyle.LIFT, width, defaultShift), 0.001f)
        assertEquals(180f, backCoverShiftPx(BackMotionStyle.SPLIT, width, defaultShift), 0.001f)
        assertEquals(0f, backCoverShiftPx(BackMotionStyle.CURTAIN, width, defaultShift), 0.001f)

        assertEquals(0.40f, backCoverDimAlpha(BackMotionStyle.SLIDE), 0.0001f)
        assertEquals(0.38f, backCoverDimAlpha(BackMotionStyle.LIFT), 0.0001f)
        assertEquals(0.22f, backCoverDimAlpha(BackMotionStyle.SPLIT), 0.0001f)
        assertEquals(0.40f, backCoverDimAlpha(BackMotionStyle.CURTAIN), 0.0001f)
    }

    @Test
    fun `exit duration uses the chosen cap and respects velocity`() {
        assertEquals(320, backExitDurationMs(1000f, 0f, BackMotionDuration.STANDARD))
        assertEquals(220, backExitDurationMs(1000f, 0f, BackMotionDuration.QUICK))
        assertEquals(420, backExitDurationMs(1000f, 0f, BackMotionDuration.RELAXED))
        // 快速甩出：按剩余距离 / 速度缩短，但不超过所选上限
        assertEquals(180, backExitDurationMs(900f, 5000f, BackMotionDuration.STANDARD))
        assertEquals(150, backExitDurationMs(900f, 500000f, BackMotionDuration.STANDARD))
        assertEquals(420, backExitDurationMs(1000f, 500f, BackMotionDuration.RELAXED))
        TaskCheck()
    }

    @Test
    fun `combined progress continues from the frozen gesture position`() {
        // 手势冻结在 0.4：滑出比例从 0 走到 1 时总进度应线性走到 1，而不是 0.4 + 1 提前饱和。
        assertEquals(0.4f, combinedBackProgress(0.4f, 0f), 0.0001f)
        assertEquals(0.7f, combinedBackProgress(0.4f, 0.5f), 0.0001f)
        assertEquals(1f, combinedBackProgress(0.4f, 1f), 0.0001f)
        assertEquals(0.5f, combinedBackProgress(0f, 0.5f), 0.0001f)
        assertEquals(1f, combinedBackProgress(1f, 0.5f), 0.0001f)
        // 越界输入夹在 0..1。
        assertEquals(0f, combinedBackProgress(-0.5f, -1f), 0.0001f)
        assertEquals(1f, combinedBackProgress(2f, 2f), 0.0001f)
    }

    private fun TaskCheck() {
        // 曲线端点必须落在 0 / 1（缓动不改变起止位置）
        BackMotionCurve.entries.forEach { curve ->
            val e = curve.easing()
            assertEquals(0f, e.transform(0f), 0.0001f)
            assertEquals(1f, e.transform(1f), 0.0001f)
            assertTrue(e.transform(0.5f) in 0f..1f)
        }
    }
}
