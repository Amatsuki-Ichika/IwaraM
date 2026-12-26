package io.github.amatsukiichika.iwaram.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 统一文字过渡（流焦）的纯逻辑：
 * - 主体时长 240ms（旧字 0–135、新字 40–240、宽度 0–235）；
 * - 调用方延迟（药丸行错峰）整体叠加在总时长上。
 */
class MotionTextTest {

    @Test
    fun `flow total duration stays at 240ms and adds caller delay`() {
        assertEquals(240, FLOW_TOTAL_MS)
        assertEquals(240, textMotionTotalMs())
        assertEquals(300, textMotionTotalMs(startDelayMillis = 60))
        assertEquals(240 + 8 * 3, textMotionTotalMs(startDelayMillis = 24))
    }

    @Test
    fun `flow phases finish inside the total duration`() {
        assertEquals(true, FLOW_EXIT_MS <= FLOW_TOTAL_MS)
        assertEquals(true, FLOW_ENTER_START_MS + FLOW_ENTER_MS <= FLOW_TOTAL_MS)
        assertEquals(true, FLOW_WIDTH_MS <= FLOW_TOTAL_MS)
    }
}
