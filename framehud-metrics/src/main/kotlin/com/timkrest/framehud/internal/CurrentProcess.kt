// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.app.Application
import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.IOException

internal fun isMainProcess(context: Context): Boolean {
    val processName = currentProcessName() ?: return true
    return processName == context.packageName
}

internal fun currentProcessName(): String? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
    Application.getProcessName()
} else {
    readCmdline()
}

private fun readCmdline(): String? = try {
    File(CMDLINE_PATH).readText().substringBefore(Char(0)).trim().takeIf { it.isNotEmpty() }
} catch (e: IOException) {
    Log.w(LOG_TAG, "Cannot read $CMDLINE_PATH, taking this for the main process", e)
    null
}

private const val CMDLINE_PATH = "/proc/self/cmdline"
