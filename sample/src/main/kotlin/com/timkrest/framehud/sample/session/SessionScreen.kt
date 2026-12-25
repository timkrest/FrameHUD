// Copyright 2026 Timofey Krestyanov
// SPDX-License-Identifier: Apache-2.0
package com.timkrest.framehud.sample.session

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.timkrest.framehud.FrameHud
import com.timkrest.framehud.sample.SampleDestination
import com.timkrest.framehud.sample.SampleFrameHud
import com.timkrest.framehud.sample.readouts.IntervalStatsCard
import com.timkrest.framehud.sample.ui.SampleCard
import com.timkrest.framehud.sample.ui.SampleHeader
import com.timkrest.framehud.sample.ui.SampleNote
import com.timkrest.framehud.sample.ui.SampleSwitch

@Composable
fun SessionScreen(
    destination: SampleDestination,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val activity = LocalActivity.current
    val state = rememberSessionState()
    val report = state.report

    LaunchedEffect(state) { state.read() }

    if (state.dialogShown) {
        MeasuredDialog(onDismiss = state::hideDialog)
    }

    LazyColumn(
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        item { SampleHeader(title = destination.title, subtitle = destination.subtitle) }
        item {
            SessionActions(
                onRefresh = state::read,
                onReset = state::reset,
                onShare = { state.share(activity) },
                onSaveBaseline = state::saveBaseline,
                onToggleCollecting = { if (FrameHud.config.enabled) FrameHud.disable() else FrameHud.enable() },
                onMeasureDialog = state::showDialog,
                onRetainTrace = state::retainTrace,
            )
        }
        item {
            SampleSwitch(
                title = "Frozen readings",
                subtitle = "The panel holds the numbers on screen while collection carries on underneath.",
                checked = FrameHud.isFrozen,
                onCheckedChange = FrameHud::setFrozen,
            )
        }
        item {
            SampleSwitch(
                title = "Perfetto flight recorder",
                subtitle = "An incident asks the ${SampleFrameHud.PERFETTO_TRIGGER} trace to keep the seconds " +
                    "around it. Start that trace over adb first.",
                checked = SampleFrameHud.flightRecorder,
                onCheckedChange = SampleFrameHud::setFlightRecorder,
            )
        }
        item {
            SampleSwitch(
                title = "Keep past runs",
                subtitle = "Writes the last ${SampleFrameHud.KEPT_RUNS} runs to framehud/history.json every " +
                    "time the app leaves the foreground. Switch it on, leave the app, come back and hit Reset.",
                checked = SampleFrameHud.keepsRuns,
                onCheckedChange = SampleFrameHud::setKeepsRuns,
            )
        }
        state.message?.let { text ->
            item { SampleCard(title = "Last action") { SampleNote(text = text) } }
        }
        item { IntervalStatsCard(title = "Session so far", stats = report.stats) }
        item { IntervalsCard(intervals = report.intervals) }
        item { ScreensCard(screens = report.worstScreens) }
        item { IncidentsCard(incidents = report.incidents) }
        items(report.incidents) { incident -> IncidentCard(incident = incident) }
        item { BaselineCard(comparison = report.comparison) }
        item { PastRunsCard(runs = report.pastRuns) }
    }
}
