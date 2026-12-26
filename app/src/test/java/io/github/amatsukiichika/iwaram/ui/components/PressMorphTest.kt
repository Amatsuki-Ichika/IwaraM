package io.github.amatsukiichika.iwaram.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 全 app 按下空间形变（[pressMorphFrame]）的纯函数规则。 */
class PressMorphTest {

    @Test
    fun zeroPressIsIdentity() {
        val f = pressMorphFrame(0f, touchXNorm = 0.1f, touchYNorm = 0.9f, widthDp = 120f, heightDp = 48f)
        assertEquals(1f, f.scaleX, 0.0001f)
        assertEquals(1f, f.scaleY, 0.0001f)
        assertEquals(0f, f.rotationXDeg, 0.0001f)
        assertEquals(0f, f.rotationYDeg, 0.0001f)
    }

    @Test
    fun pressingShrinksIntoTheScreenWithoutMovingDown() {
        val f = pressMorphFrame(1f, 0.5f, 0.5f, 80f, 40f)
        assertTrue("shrinks when pressed", f.scaleX < 0.97f && f.scaleY < 0.97f)
        assertEquals(f.scaleX, f.scaleY, 0.0001f)
        // 按在正中心不倾斜。
        assertEquals(0f, f.rotationXDeg, 0.0001f)
        assertEquals(0f, f.rotationYDeg, 0.0001f)
    }

    @Test
    fun tiltSendsThePressedSideIntoTheScreen() {
        val topLeft = pressMorphFrame(1f, 0f, 0f, 100f, 48f)
        val bottomRight = pressMorphFrame(1f, 1f, 1f, 100f, 48f)
        // 按上半部：顶部向屏幕内退 → rotationX 为负；按左半部：左侧向屏幕内退 → rotationY 为正。
        assertTrue("top edge sinks in -> negative X tilt", topLeft.rotationXDeg < 0f)
        assertTrue("left edge sinks in -> positive Y tilt", topLeft.rotationYDeg > 0f)
        assertEquals(-topLeft.rotationXDeg, bottomRight.rotationXDeg, 0.0001f)
        assertEquals(-topLeft.rotationYDeg, bottomRight.rotationYDeg, 0.0001f)
        val topRight = pressMorphFrame(1f, 1f, 0f, 100f, 48f)
        assertTrue(topRight.rotationXDeg < 0f && topRight.rotationYDeg < 0f)
    }

    @Test
    fun tiltStaysSubtleAndGrowsWithPress() {
        val half = pressMorphFrame(0.5f, 0f, 0f, 100f, 48f)
        val full = pressMorphFrame(1f, 0f, 0f, 100f, 48f)
        assertTrue("tilt is subtle", kotlin.math.abs(full.rotationXDeg) in 1f..4f)
        assertTrue("tilt grows with press", full.rotationXDeg < half.rotationXDeg)
        assertTrue("small controls tilt more than large cards",
            pressMorphFrame(1f, 0f, 0f, 44f, 44f).rotationXDeg <
                pressMorphFrame(1f, 0f, 0f, 320f, 240f).rotationXDeg
        )
    }
}
