// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import org.junit.Test
import java.io.File
import java.io.IOException
import kotlin.io.path.createTempDirectory
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class AtomicWriteTest {

    private val directory = createTempDirectory().toFile()

    @Test
    fun `a write creates missing directories`() {
        val file = File(directory, "framehud/history.json")

        writeAtomically(file, "written".encodeToByteArray())

        assertEquals("written", file.readText())
    }

    @Test
    fun `a failed write keeps the old file`() {
        val file = File(directory, "baseline.json").apply { writeText("kept") }
        File("${file.path}.writing").apply {
            mkdirs()
            File(this, "held").writeText("what stops the write")
        }

        assertFailsWith<IOException> { writeAtomically(file, "next".encodeToByteArray()) }

        assertEquals("kept", file.readText())
    }

    @Test
    fun `a backup from an older version is restored`() {
        val file = File(directory, "baseline.json").apply { writeText("half a base") }
        File("${file.path}.bak").writeText("the last good copy")

        restoreAtomicFileBackup(file)

        assertEquals("the last good copy", file.readText())
        assertFalse(File("${file.path}.bak").exists())
    }

    @Test
    fun `without a backup the file is kept`() {
        val file = File(directory, "baseline.json").apply { writeText("what was written") }

        restoreAtomicFileBackup(file)

        assertEquals("what was written", file.readText())
    }
}
