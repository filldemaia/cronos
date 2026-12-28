package com.filldemaia.cronos

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class QuarterProgressTest {
    @Test
    fun quartersFillFromRealLocalMinuteAndResetAtHour() {
        fun assertProgress(minute: Int, vararg expected: Float) {
            assertArrayEquals("minute $minute", expected, FloatArray(4) { quarterProgress(minute, it) }, 0.0001f)
        }
        assertProgress(0, 0f, 0f, 0f, 0f)
        assertProgress(14, 14f / 15f, 0f, 0f, 0f)
        assertProgress(15, 1f, 0f, 0f, 0f)
        assertProgress(19, 1f, 4f / 15f, 0f, 0f)
        assertProgress(30, 1f, 1f, 0f, 0f)
        assertProgress(45, 1f, 1f, 1f, 0f)
        assertProgress(54, 1f, 1f, 1f, 9f / 15f)
        assertProgress(59, 1f, 1f, 1f, 14f / 15f)
        assertProgress(0, 0f, 0f, 0f, 0f)
    }
}
