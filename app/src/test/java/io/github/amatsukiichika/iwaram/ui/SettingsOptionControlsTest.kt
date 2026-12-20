package io.github.amatsukiichika.iwaram.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 设置页选项控件阈值（[useSegmentedOptions]）的回归护栏。 */
class SettingsOptionControlsTest {

    @Test
    fun `two to four options use equally spaced buttons`() {
        assertTrue(useSegmentedOptions(2))
        assertTrue(useSegmentedOptions(3))
        assertTrue(useSegmentedOptions(4))
    }

    @Test
    fun `five or more options use the dropdown`() {
        assertFalse(useSegmentedOptions(5))
        assertFalse(useSegmentedOptions(6))
        assertFalse(useSegmentedOptions(10))
    }

    @Test
    fun `zero or one option is not a segmented selector`() {
        assertFalse(useSegmentedOptions(0))
        assertFalse(useSegmentedOptions(1))
    }
}
