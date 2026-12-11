// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.Baseline
import com.timkrest.framehud.IntervalId
import org.junit.Test
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class SavedBaselineTest {

    private var stored: Stored<Baseline?> = Stored.Read(null)

    private var writesFail = false

    private val baseline = SavedBaseline(
        read = { stored },
        write = { _, written ->
            if (writesFail) throw IOException("no room on the device")
            stored = Stored.Read(written)
        },
    )

    @Test
    fun `an unreadable baseline is not overwritten`() {
        val unreadable: Stored<Baseline?> = Stored.Unreadable("it holds a schema this build does not read")
        stored = unreadable

        assertFailsWith<IOException> { baseline.updated(FILE, statsOf(runNumber = 1)) }

        assertSame(unreadable, stored)
    }

    @Test
    fun `a run can be saved again after a failed write`() {
        baseline.updated(FILE, statsOf(runNumber = 1))
        writesFail = true
        assertFailsWith<IOException> { baseline.updated(FILE, statsOf(runNumber = 2)) }
        writesFail = false

        val saved = baseline.updated(FILE, statsOf(runNumber = 2))

        assertEquals(2, saved.entries.getValue(IntervalId.Session).runs)
    }

    private fun statsOf(runNumber: Int) = RunStats(
        runNumber = runNumber,
        runId = "0a1b2c3d:$runNumber",
        session = recordedStats(),
        environment = RECORDED_ENVIRONMENT,
        intervals = listOf(recordedInterval(IntervalId.Session)),
    )

    private companion object {
        val FILE = File("baseline.json")
    }
}
