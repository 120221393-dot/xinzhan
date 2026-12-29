package com.jm.sillydroid.feature.settings.ui.extensions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionProgressControllerTest {

    @Test
    fun `scaleProgress returns null when loaded missing`() {
        assertNull(scaleProgress(null, 100, 0, 100))
    }

    @Test
    fun `scaleProgress returns null when total missing`() {
        assertNull(scaleProgress(50, null, 0, 100))
    }

    @Test
    fun `scaleProgress returns null when total zero or negative`() {
        assertNull(scaleProgress(50, 0, 0, 100))
        assertNull(scaleProgress(50, -5, 0, 100))
    }

    @Test
    fun `scaleProgress maps zero loaded to min`() {
        assertEquals(6, scaleProgress(0, 100, 6, 82))
    }

    @Test
    fun `scaleProgress maps full loaded to max`() {
        assertEquals(82, scaleProgress(100, 100, 6, 82))
    }

    @Test
    fun `scaleProgress maps half loaded to midpoint`() {
        // midpoint between 6 and 82 = 6 + 76*0.5 = 44
        assertEquals(44, scaleProgress(50, 100, 6, 82))
    }

    @Test
    fun `scaleProgress clamps loaded above total`() {
        assertEquals(82, scaleProgress(150, 100, 6, 82))
    }

    @Test
    fun `scaleProgress clamps loaded below zero`() {
        assertEquals(6, scaleProgress(-10, 100, 6, 82))
    }

    @Test
    fun `scaleProgress receiving objects band`() {
        assertEquals(82, scaleProgress(100, 100, 6, 82))
    }

    @Test
    fun `scaleProgress resolving deltas band stays inside 82-94`() {
        val mid = scaleProgress(50, 100, 82, 94)
        assertEquals(88, mid)
    }

    @Test
    fun `generation gate drops queued publish after clear`() {
        // 复现卡死时序：IO 线程投递进度 -> 主线程 clear 关进度窗并弹结果 -> 排队的投递才执行。
        val gate = ExtensionProgressGenerationGate()
        gate.begin()
        val queuedGeneration = gate.capture()
        gate.end()

        assertTrue(queuedGeneration != null)
        assertFalse(gate.isCurrent(queuedGeneration!!))
    }

    @Test
    fun `generation gate capture returns null without active session`() {
        val gate = ExtensionProgressGenerationGate()

        assertNull(gate.capture())

        gate.begin()
        gate.end()
        assertNull(gate.capture())
    }

    @Test
    fun `generation gate keeps token within same session`() {
        val gate = ExtensionProgressGenerationGate()

        val first = gate.begin()
        val second = gate.begin()

        assertEquals(first, second)
        assertEquals(first, gate.capture())
        assertTrue(gate.isCurrent(first))
    }

    @Test
    fun `generation gate new session invalidates previous token`() {
        val gate = ExtensionProgressGenerationGate()
        val previous = gate.begin()
        gate.end()
        val current = gate.begin()

        assertNotEquals(previous, current)
        assertFalse(gate.isCurrent(previous))
        assertTrue(gate.isCurrent(current))
    }
}
