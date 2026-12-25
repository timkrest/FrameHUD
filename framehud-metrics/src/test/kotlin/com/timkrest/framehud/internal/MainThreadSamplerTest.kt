// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.MainThreadBlock
import org.junit.Test
import kotlin.test.assertEquals

class MainThreadSamplerTest {

    private val sampler = MainThreadSampler()

    @Test
    fun `the most sampled calls come first`() {
        sampler.beginBlock(sinceMs = 0)
        sampler.sample(stackOf("query", "load", "render"))
        sampler.sample(stackOf("await", "load", "render"))

        val calls = sampler.blockAt(nowMs = 0).calls

        assertEquals(labelsOf("load", "render", "query", "await"), calls.map { it.name })
        assertEquals(listOf(2, 2, 1, 1), calls.map { it.samples })
    }

    @Test
    fun `a recursive call counts once per stack`() {
        sampler.beginBlock(sinceMs = 0)
        sampler.sample(stackOf("measure", "measure", "measure", "draw"))
        sampler.sample(stackOf("draw"))

        val calls = sampler.blockAt(nowMs = 0).calls

        assertEquals(labelsOf("draw", "measure"), calls.map { it.name })
        assertEquals(listOf(2, 1), calls.map { it.samples })
    }

    @Test
    fun `a block lasts since the last frame`() {
        sampler.beginBlock(sinceMs = 1_000)
        sampler.sample(stackOf("query"))

        val block = sampler.blockAt(nowMs = 1_850)

        assertEquals(850, block.durationMs)
        assertEquals(1, block.stacksTaken)
    }

    @Test
    fun `a deep stack keeps its top calls`() {
        sampler.beginBlock(sinceMs = 0)
        sampler.sample(stackOf(*Array(40) { "call$it" }))

        val calls = sampler.blockAt(nowMs = 0).calls

        assertEquals(
            labelsOf("call0", "call1", "call2", "call3", "call4", "call5", "call6", "call7"),
            calls.map { it.name },
        )
    }

    @Test
    fun `without samples there is no block`() {
        sampler.beginBlock(sinceMs = 0)

        assertEquals(MainThreadBlock.NONE, sampler.blockAt(nowMs = 900))
    }

    private fun stackOf(vararg calls: String): Array<StackTraceElement> = Array(calls.size) { element(calls[it]) }

    private fun labelsOf(vararg calls: String): List<String> = calls.map { element(it).toString() }

    private fun element(call: String): StackTraceElement = StackTraceElement("Screen", call, null, -1)
}
