// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import org.junit.After
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GuardTest {

    private val reported = mutableListOf<Pair<String, Throwable>>()

    @After
    fun forgetTheListener() {
        GuardedFailures.reportTo(null)
    }

    @Test
    fun `a linkage error is caught`() {
        GuardedFailures.reportTo { what, error -> reported += what to error }
        val missing: Throwable = NoSuchMethodError("androidx.compose.runtime.SnapshotKt.current")

        assertFalse(guarded("reading frame metrics") { throw missing })

        assertEquals(listOf("reading frame metrics" to missing), reported)
    }

    @Test
    fun `a fatal error is not caught`() {
        GuardedFailures.reportTo { what, error -> reported += what to error }

        assertFailsWith<OutOfMemoryError> { guarded("reading frame metrics") { throw OutOfMemoryError() } }

        assertTrue(reported.isEmpty(), reported.toString())
    }
}
