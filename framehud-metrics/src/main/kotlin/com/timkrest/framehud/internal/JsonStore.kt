// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import android.util.Log
import androidx.annotation.WorkerThread
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

internal sealed interface Parsed<out T> {
    class Read<T>(val value: T) : Parsed<T>
    class Unreadable(val reason: String) : Parsed<Nothing>
    class Rejected(val reason: String) : Parsed<Nothing>
}

internal fun rejected(reason: String): Parsed<Nothing> = Parsed.Rejected(reason)

internal fun <T> parseVersioned(text: String, schema: Int, read: (JsonValue) -> Parsed<T>): Parsed<T> {
    val root = parseJson(text) ?: return rejected("it is not valid JSON")
    val written = root.int(SCHEMA) ?: return rejected("it names no schema")
    return when {
        written < schema -> rejected("an older FrameHUD wrote it with schema $written, so it starts over")
        written > schema -> Parsed.Unreadable("it holds schema $written, this build reads $schema")
        else -> read(root)
    }
}

@WorkerThread
internal fun <T> readJson(file: File, maxBytes: Long, empty: T, parse: (String) -> Parsed<T>): T {
    if (file.length() > maxBytes) {
        Log.w(LOG_TAG, "Ignoring ${file.path}: it is over $maxBytes bytes")
        return empty
    }
    val text = try {
        file.readBytes().decodeToString()
    } catch (e: IOException) {
        if (e is FileNotFoundException && !file.exists()) return empty
        throw IOException("Cannot open ${file.path}", e)
    }
    return when (val parsed = parse(text)) {
        is Parsed.Read -> parsed.value
        is Parsed.Unreadable -> throw IOException("Cannot read ${file.path}: ${parsed.reason}")
        is Parsed.Rejected -> {
            Log.w(LOG_TAG, "Ignoring ${file.path}: ${parsed.reason}")
            empty
        }
    }
}

internal fun <T : Any> jsonThatFits(value: T, maxBytes: Long, json: (T) -> String, smaller: (T) -> T): ByteArray =
    generateSequence(value, smaller)
        .map { json(it).encodeToByteArray() }
        .first { it.size <= maxBytes }

internal const val SCHEMA = "schema"
