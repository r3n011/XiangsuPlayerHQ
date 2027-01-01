package com.theveloper.pixelplay.utils

import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StartupGateTest {

    @Test
    fun `callbacks registered before opening run once when the gate opens`() {
        val gate = StartupGate()
        val ran = mutableListOf<String>()

        gate.whenOpen { ran += "a" }
        gate.whenOpen { ran += "b" }
        assertTrue(ran.isEmpty())
        assertFalse(gate.isOpen.value)

        gate.open()

        assertEquals(listOf("a", "b"), ran)
        assertTrue(gate.isOpen.value)
    }

    @Test
    fun `callbacks registered after opening run immediately`() {
        val gate = StartupGate()
        gate.open()
        val ran = mutableListOf<String>()

        gate.whenOpen { ran += "late" }

        assertEquals(listOf("late"), ran)
    }

    @Test
    fun `opening twice does not replay callbacks`() {
        val gate = StartupGate()
        var count = 0
        gate.whenOpen { count++ }

        gate.open()
        gate.open()

        assertEquals(1, count)
    }

    @Test
    fun `a failing callback does not block the ones behind it`() {
        val gate = StartupGate()
        val ran = mutableListOf<String>()

        gate.whenOpen { error("boom") }
        gate.whenOpen { ran += "after" }
        gate.open()

        assertEquals(listOf("after"), ran)
        assertTrue(gate.isOpen.value)
    }

    @Test
    fun `await suspends until the gate opens`() = runTest {
        val gate = StartupGate()
        val awaiter = async { gate.await(); "released" }

        gate.open()

        assertEquals("released", awaiter.await())
    }
}
