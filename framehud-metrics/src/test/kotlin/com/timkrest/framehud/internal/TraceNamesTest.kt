// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TraceNamesTest {

    @Test
    fun `a trace name has a prefix for its kind`() {
        assertEquals("framehud:screen:cart", screenSectionName("cart"))
        assertEquals("framehud:mark:cart", markSectionName("cart"))
        assertEquals("framehud:counter:cart", counterTrackName("cart"))
    }

    @Test
    fun `the longest name fits the trace`() {
        assertEquals(110, MAX_TRACE_NAME_LENGTH, "the length FrameHud documents to callers moved")
        assertEquals(127, counterTrackName("q".repeat(MAX_TRACE_NAME_LENGTH)).length)
    }

    @Test
    fun `a name that is too long is rejected`() {
        requireNameStandsApart(WHAT, "q".repeat(MAX_TRACE_NAME_LENGTH))

        assertFailsWith<IllegalArgumentException> {
            requireNameStandsApart(WHAT, "q".repeat(MAX_TRACE_NAME_LENGTH + 1))
        }
    }

    @Test
    fun `a name with a control character or a pipe is rejected`() {
        listOf("decode|queue", "decode\nqueue", "decode\u0000queue", "decode\tqueue").forEach { name ->
            assertFailsWith<IllegalArgumentException>("accepted $name") { requireNameStandsApart(WHAT, name) }
        }
    }

    @Test
    fun `a blank name is rejected`() {
        assertFailsWith<IllegalArgumentException> { requireNameStandsApart(WHAT, " ") }
    }

    @Test
    fun `an invalid automatic name is skipped`() {
        assertTrue(nameStandsApart("CartFragment"))
        listOf("", " ", "decode|queue", "q".repeat(MAX_TRACE_NAME_LENGTH + 1)).forEach { name ->
            assertFalse(nameStandsApart(name), "took \"$name\"")
        }
    }

    private companion object {
        const val WHAT = "A screen name"
    }
}
