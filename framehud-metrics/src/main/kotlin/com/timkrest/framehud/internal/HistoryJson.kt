// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.internal

import com.timkrest.framehud.RecordedRun

internal const val HISTORY_SCHEMA_VERSION = 3

internal data class StoredRun(val runId: String, val run: RecordedRun)

internal fun List<StoredRun>.toHistoryJson(): String = buildJsonObject {
    put(SCHEMA, HISTORY_SCHEMA_VERSION)
    putArray(RUNS) {
        for (stored in this@toHistoryJson) addObject { putRun(stored) }
    }
}

internal fun parseHistory(text: String): Parsed<List<StoredRun>> =
    parseVersioned(text, HISTORY_SCHEMA_VERSION, ::historyIn)

private fun historyIn(root: JsonValue): Parsed<List<StoredRun>> {
    val listed = root.member(RUNS) as? JsonValue.Arr ?: return unreadable("it lists no runs")
    val runs = listed.items.map { item ->
        item.run() ?: return unreadable("it holds a broken run")
    }
    return Parsed.Read(runs)
}

private fun JsonObjectScope.putRun(stored: StoredRun) {
    val run = stored.run
    put(RUN_ID, stored.runId)
    put(RECORDED_AT_MS, run.recordedAtEpochMs)
    put(APP_VERSION_NAME, run.appVersionName)
    put(APP_VERSION_CODE, run.appVersionCode)
    putObject(ENVIRONMENT) { putEnvironment(run.environment) }
    putArray(INTERVALS) {
        for (report in run.intervals) addObject { putIntervalReport(report) }
    }
    run.exit?.let { exit -> putObject(EXIT) { putProcessExit(exit) } }
}

private fun JsonValue.run(): StoredRun? = readOrNull {
    val listed = member(INTERVALS) as? JsonValue.Arr ?: return@readOrNull null
    val runId = string(RUN_ID) ?: return@readOrNull null
    val run = RecordedRun.of(
        recordedAtEpochMs = long(RECORDED_AT_MS) ?: return@readOrNull null,
        environment = obj(ENVIRONMENT)?.environment() ?: return@readOrNull null,
        appVersionName = string(APP_VERSION_NAME),
        appVersionCode = long(APP_VERSION_CODE) ?: return@readOrNull null,
        intervals = listed.items.map { it.intervalReport() ?: return@readOrNull null },
        exit = when (val exit = member(EXIT)) {
            null -> null
            else -> exit.processExit() ?: return@readOrNull null
        },
    )
    StoredRun(runId, run)
}

private const val RUNS = "runs"
private const val RUN_ID = "runId"
private const val RECORDED_AT_MS = "recordedAtMs"
private const val APP_VERSION_NAME = "appVersionName"
private const val APP_VERSION_CODE = "appVersionCode"
private const val ENVIRONMENT = "environment"
private const val INTERVALS = "intervals"
private const val EXIT = "exit"
