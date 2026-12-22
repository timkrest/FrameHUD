// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class AtMostEveryTest {

    private val metrics = MutableStateFlow(0)

    private val memory = MutableStateFlow(0)

    private val intervalMs = MutableStateFlow(INTERVAL_MS)

    private val shown = mutableListOf<Pair<Int, Int>>()

    @Test
    fun `readings that arrive one by one are shown together`() = runTest {
        showReadings()

        change(metrics, to = 1)
        change(memory, to = 1)
        change(metrics, to = 2)
        advanceTimeBy(INTERVAL_MS)
        assertEquals(listOf(0 to 0), shown)

        advanceTimeBy(INTERVAL_MS * 3)
        assertEquals(listOf(0 to 0, 2 to 1), shown)
    }

    @Test
    fun `a change after a quiet interval is shown at once`() = runTest {
        showReadings()
        advanceTimeBy(INTERVAL_MS * 2)

        change(memory, to = 1)

        assertEquals(listOf(0 to 0, 0 to 1), shown)
    }

    @Test
    fun `a shorter interval does not wait for the longer one to pass`() = runTest {
        intervalMs.value = INTERVAL_MS * 100
        showReadings()
        change(metrics, to = 1)

        intervalMs.value = INTERVAL_MS
        advanceTimeBy(INTERVAL_MS * 2)

        assertEquals(listOf(0 to 0, 1 to 0), shown)
    }

    private fun TestScope.showReadings() {
        backgroundScope.launch {
            combine(metrics, memory, ::Pair).atMostEvery(intervalMs).collect { shown += it }
        }
        runCurrent()
    }

    private fun TestScope.change(reading: MutableStateFlow<Int>, to: Int) {
        reading.value = to
        runCurrent()
    }

    private companion object {
        const val INTERVAL_MS = 400L
    }
}
