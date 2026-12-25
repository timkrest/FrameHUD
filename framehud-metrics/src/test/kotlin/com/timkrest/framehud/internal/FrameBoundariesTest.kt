// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import kotlin.test.Test
import kotlin.test.assertEquals

class FrameBoundariesTest {

    private val ran = mutableListOf<String>()

    private val graceEnds = ArrayDeque<() -> Unit>()

    private var reportsMayCome = true

    private val clock = TestMetricsClock()

    private val boundaries = FrameBoundaries(
        clock = clock,
        reportsMayCome = { reportsMayCome },
        runAfterGrace = graceEnds::addLast,
    )

    @Test
    fun `a boundary waits for a frame that began to draw at or after it`() {
        addBoundary("rename", atNs = 100)

        boundaries.beforeFrame(drawStartNs = 99)
        assertEquals(emptyList(), ran)

        boundaries.beforeFrame(drawStartNs = 100)
        assertEquals(listOf("rename at 100"), ran)
    }

    @Test
    fun `a frame passes only the boundaries before it`() {
        addBoundary("first", atNs = 100)
        addBoundary("second", atNs = 200)
        addBoundary("third", atNs = 300)

        boundaries.beforeFrame(drawStartNs = 250)

        assertEquals(listOf("first at 100", "second at 200"), ran)
    }

    @Test
    fun `a boundary no frame passes runs once its grace ends`() {
        addBoundary("read", atNs = 100)
        addBoundary("reset", atNs = 200)

        graceEnds.removeFirst()()

        assertEquals(listOf("read at 100"), ran)
    }

    @Test
    fun `a grace that ends after its boundary ran changes nothing`() {
        addBoundary("first", atNs = 100)
        boundaries.beforeFrame(drawStartNs = 150)
        addBoundary("second", atNs = 200)

        graceEnds.removeFirst()()

        assertEquals(listOf("first at 100"), ran)
    }

    @Test
    fun `without a window to report everything pending runs at once in order`() {
        addBoundary("unbind", atNs = 100)
        reportsMayCome = false

        addBoundary("read", atNs = 200)

        assertEquals(listOf("unbind at 100", "read at 200"), ran)
    }

    @Test
    fun `boundaries keep the order they came in when their times do not`() {
        addBoundary("later", atNs = 200)
        addBoundary("earlier", atNs = 100)

        boundaries.beforeFrame(drawStartNs = 150)
        assertEquals(emptyList(), ran)

        boundaries.beforeFrame(drawStartNs = 200)
        assertEquals(listOf("later at 200", "earlier at 100"), ran)
    }

    @Test
    fun `a boundary that fails does not hold the next one`() {
        boundaries.settle(added(atNs = 100) { error("broken") })
        addBoundary("next", atNs = 200)

        boundaries.beforeFrame(drawStartNs = 300)

        assertEquals(listOf("next at 200"), ran)
    }

    @Test
    fun `a frame runs the boundary before it even while its message is on the way`() {
        val reset = added(atNs = 100) { ran += "reset" }

        boundaries.beforeFrame(drawStartNs = 110)
        assertEquals(listOf("reset"), ran)

        boundaries.settle(reset)
        graceEnds.removeFirst()()
        assertEquals(listOf("reset"), ran)
    }

    private fun addBoundary(name: String, atNs: Long) = boundaries.settle(added(atNs) { ran += "$name at $it" })

    private fun added(atNs: Long, action: (Long) -> Unit): FrameBoundaries.Boundary {
        clock.nanos = atNs
        return boundaries.add(action)
    }
}
