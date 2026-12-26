package io.github.amatsukiichika.iwaram.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 速度驱动动态模糊的纯函数规则：静止 / 慢速为 0，随速度增大，到满速封顶。 */
class MotionBlurTest {

    @Test
    fun `stillness and slow movement produce no blur`() {
        assertEquals(0f, motionBlurDp(0f, maxBlurDp = 7f, fullSpeedDpPerSec = 100f), 0f)
        assertEquals(0f, motionBlurDp(10f, maxBlurDp = 7f, fullSpeedDpPerSec = 100f), 0f)
        // 死区 = 满速 × 15%：恰好等于死区也不糊。
        assertEquals(0f, motionBlurDp(15f, maxBlurDp = 7f, fullSpeedDpPerSec = 100f), 0f)
        assertEquals(0f, motionBlurDp(-10f, maxBlurDp = 7f, fullSpeedDpPerSec = 100f), 0f)
    }

    @Test
    fun `blur grows with speed and caps at the maximum`() {
        val slow = motionBlurDp(30f, maxBlurDp = 7f, fullSpeedDpPerSec = 100f)
        val fast = motionBlurDp(70f, maxBlurDp = 7f, fullSpeedDpPerSec = 100f)
        assertTrue("slow is positive but small ($slow)", slow > 0f && slow < 2f)
        assertTrue("faster is blurrier ($fast)", fast > slow)
        assertEquals(7f, motionBlurDp(100f, maxBlurDp = 7f, fullSpeedDpPerSec = 100f), 0.0001f)
        assertEquals(7f, motionBlurDp(500f, maxBlurDp = 7f, fullSpeedDpPerSec = 100f), 0.0001f)
        // 方向不影响强度。
        assertEquals(fast, motionBlurDp(-70f, maxBlurDp = 7f, fullSpeedDpPerSec = 100f), 0.0001f)
    }

    @Test
    fun `eased progress velocity is zero at both still ends and positive mid-flight`() {
        assertEquals(0f, easingVelocityAtProgress(SheetEase, 0f), 0.01f)
        assertEquals(0f, easingVelocityAtProgress(SheetEase, 1f), 0.01f)
        assertTrue(easingVelocityAtProgress(SheetEase, 0.25f) > 2f)
        assertTrue(easingVelocityAtProgress(SheetEase, 0.5f) > 1f)
        // 越接近停稳速度越低。
        assertTrue(
            easingVelocityAtProgress(SheetEase, 0.9f) < easingVelocityAtProgress(SheetEase, 0.5f)
        )
    }
}
