package io.github.amatsukiichika.iwaram.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 排序切换逐卡上翻的本轮进度规则：只有本轮已起跑的 token 才读动画值；
 * 上一轮停在 1（已淡出）的旧值在点击第一帧按 0 算，不会先闪一帧空白。
 */
class SortFlipTest {

    @Test
    fun staleProgressFromPreviousRoundIsTreatedAsZeroUntilThisRoundStarts() {
        // 上一轮退场把 out 停在 1；下一轮点击的第一帧 token 还没对齐，必须按 0 画（卡片可见、不倾斜）。
        assertEquals(0f, sortFlipProgress(startedToken = 1, token = 2, value = 1f), 0.0001f)
        // 全新卡片（效果尚未跑过）同样按 0 画。
        assertEquals(0f, sortFlipProgress(startedToken = -1, token = 1, value = 1f), 0.0001f)
    }

    @Test
    fun progressIsReadOnceTheRoundHasStarted() {
        assertEquals(0f, sortFlipProgress(startedToken = 2, token = 2, value = 0f), 0.0001f)
        assertEquals(0.4f, sortFlipProgress(startedToken = 2, token = 2, value = 0.4f), 0.0001f)
        assertEquals(1f, sortFlipProgress(startedToken = 2, token = 2, value = 1f), 0.0001f)
        // 越界值夹到 0..1。
        assertEquals(1f, sortFlipProgress(startedToken = 2, token = 2, value = 1.3f), 0.0001f)
        assertEquals(0f, sortFlipProgress(startedToken = 2, token = 2, value = -0.2f), 0.0001f)
    }
}
