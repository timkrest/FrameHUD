# FrameHUD guide

[English](guide.md) · [Русский](guide.ru.md)

Everything FrameHUD does once the dependency is in place.

## Collect without the panel

A build that has to report but must not draw takes `framehud-metrics` instead of `framehud`. It
collects the same numbers and sends the same events, but adds no window and no `SYSTEM_ALERT_WINDOW`
to the merged manifest.

```kotlin
qaImplementation("com.timkrest:framehud-metrics:0.22.0")
```

`FrameHud` is the same object, so the code around it stays as it is. `enabled` switches collection
alone and `overlayMode` is ignored. `framehud` is this artifact, the panel and
[the adb commands](#driving-over-adb), so a debug build needs nothing else. On its own this one
declares no exported component at all.

Such a build does not have to be debuggable. Collection, events, exports and the baseline all work
on a release-signed QA flavour. What stays behind `android:debuggable` is the `run-as` fallback
[an export](#exporting-a-session) needs on a device with no external storage.

Every number on the panel comes from the `StateFlow`s below and from `worstScreens()`, so a build that
wants its own readout, in views or in its own telemetry, has everything it needs here.

## Configure

Settings live in one immutable config. Assign a copy and it takes effect at once.

```kotlin
FrameHud.config = FrameHud.config.copy(metricsSampleWindowFrames = 240)
```

| Option | Default | What it controls |
| --- | --- | --- |
| `enabled` | `true` | While false, no window is added and no frames are collected. |
| `overlayMode` | `PREFER_SYSTEM` | `APP_WINDOW` keeps the panel inside the app window and never uses the permission. `NONE` collects without a panel. |
| `eventListeners` | `[LogcatEventListener]` | Who receives first-frame, usable-frame, jank, frozen-frame, thermal, screen, interaction and internal-failure events. |
| `metricsSampleWindowFrames` | `120` | How much history `avg` and the percentiles cover. |
| `metricsThrottleIntervalMs` | `400` | How often `metrics` is published and the panel may redraw. Lower values cost more to render. Jank is looked for every 250 ms whatever this says. |
| `fallbackRefreshRateHz` | `60` | Refresh rate assumed when the display reports none. |
| `frameBudgetsMs` | `{}` | Milliseconds a frame may take on an interval, in place of the display deadline. |
| `perfettoTrigger` | `null` | Perfetto trigger an incident activates, so a ring-buffer trace keeps the seconds around it. |
| `keptRuns` | `0` | Runs kept in `framehud/history.json`, the run in progress included. Zero writes no file. |
| `nameScreensByFragment` | `true` | Names a screen after the fragment on it instead of its activity. |

`enable()` and `disable()` are shortcuts for `enabled`: they switch collection, and the panel goes
with it. To hide the panel alone, set `overlayMode = NONE`.

`config`, `screen`, `mark` and `context` are set on the main thread; elsewhere the setter throws
`IllegalStateException`. Reading them works from any thread. A name that breaks
[the trace rule](#in-a-system-trace) throws `IllegalArgumentException`. Only a build that collects
throws: `framehud-noop` takes anything.

`FrameHud.metrics`, `memoryStats`, `thermalStats`, `processStats`, `counters`,
`choreographerTicksPerSecond` and `diagnosis` are plain `StateFlow`s, so the numbers are readable
without the panel. A reading groups into
`phases` (per-stage timings), `window` (fps, jank and p95 over the sampling window, and the budget
the last frame was judged by), `session` (since the last reset) and `display` (refresh rate and the deadline
the display hands out). `setFrozen(true)` holds these readings still while collection goes on under
them, and `reset()` lets them go.

`sessionStats()` and `intervals()` suspend until the metrics thread answers. The first covers the
session since the last reset; the second adds every screen and every mark, each with the frame
budget that judged it.

A frame belongs to the screen, the mark and the run that were set when it began to draw, after its
input, animation and layout. From Android 12 its report comes a few frames later and still counts
there. Every read, export included, waits up to half a second for reports still on their way, so it
covers the frames drawn before the call. A `ScreenEnded` or `MarkEnded` event waits the same way.
Before API 26 a report does not say when its frame was drawn, so a frame drawn right before a change
can still count after it.

## First frame

`FrameHudEvent.FirstFrame` reports how long an Activity instance took to reach its first displayed
frame. The timer starts before `onCreate` and stops at the end of that frame. The default listener
writes `MainActivity: first frame in 123.4 ms` to logcat.

Android marks first draws as expectedly slow, so FrameHUD reports them separately and keeps them out
of the rolling and session jank statistics. An Activity recreation is a new measurement; returning
to an existing Activity is not.

The start timestamp comes from `onActivityPreCreated`, so the event needs API 29. On older versions
first draws stay out of jank statistics, but no `FirstFrame` event is sent.

Android sometimes loses the report of the first frame. When it has not come half a second after the
frame was drawn, the time is taken from the frame commit callback instead, which can be a frame or
two off.

## Usable frame

A skeleton draws fast, so the first frame says little about when the screen became useful.
`FrameHudEvent.UsableFrame` reports when the app itself says the screen is ready. The measurement
ends at the end of the first frame that begins to draw after the call. The default listener writes
`MainActivity: usable in 456.7 ms` to logcat.

The first screen of a `ComponentActivity` created while FrameHUD collects needs no call. FrameHUD
listens to its `FullyDrawnReporter`, so the `ReportDrawnWhen` or `reportFullyDrawn()` an app
already has for Macrobenchmark covers the launch.

`FullyDrawnReporter` holds every report until the next draw, through a listener a window below
API 26 drops, so on Android 7 `ReportDrawn`, `ReportDrawnWhen` and the rest of that API report
nothing. There the launch needs a `FrameHud.reportUsable()` call of its own, or a direct
`reportFullyDrawn()`, which reports on every version.

Every other screen reports for itself: a screen renamed through `FrameHud.screen` or by the next
fragment, an Activity returned to, an Activity without the reporter.

```kotlin
adapter.submitList(rows) { FrameHud.reportUsable() }
```

Report once the screen is resumed. A call made inside `onCreate` belongs to no screen yet and is
dropped, while `reportFullyDrawn()` is kept until the screen starts.

Time to usable counts from the start of the screen. A new Activity counts from its creation: before
`onCreate` on API 29+, from the `super.onCreate` call below. A renamed screen counts from the
rename. Repeating a report changes nothing, and a new screen measures again.

The usable frame stays in the jank statistics. The exception is a launch that was already usable at
its first frame: that frame is a first draw, which Android marks as expectedly slow, so it stays
out.

## Jank events

You get one event per jank burst, not one per frame, with the cause already worked out. A burst is
late frames filling 5% of `metricsSampleWindowFrames`, 6 of the default 120, and it ends with its
screen. The default listener writes to logcat.

```kotlin
FrameHud.config = FrameHud.config.copy(
    eventListeners = listOf(
        LogcatEventListener,
        FrameHudEventListener { event -> analytics.log(event.summary) },
    ),
)
```

Events arrive one at a time, in order, on the `framehud-events` thread. A slow listener delays the
events behind it, not the measuring. Don't touch views from it.

`FrameHudEvent.InternalFailure` says FrameHUD caught a failure of its own instead of taking the app
down with it, and names the call it failed in. The stack reaches logcat every time; the event comes
once per call until `reset`, so a listener that forwards it to your own reporting is not flooded by
something that fails on every frame. FrameHUD ships no crash reporter and installs no
`UncaughtExceptionHandler` of its own: what it catches, it hands to you.

## Incidents

A jank burst or a frozen frame opens a short window around itself: roughly a second of frames before
the trigger and half a second after, kept with the stats they add up to and with the memory,
thermal, process and counter readings of that moment. QA saves the case instead of trying to
reproduce it later.

A main thread that goes 300 ms without handling a frame is sampled from a background thread there
and then, again 100 ms later, and after that at twice the wait each time up to 800 ms, until it
draws again. The incident keeps the calls those samples caught it in most often, so a frozen frame
names the work that held the thread and not only how long it was held. A stack taken more than two
seconds before the trigger explains nothing about it and is left out. The JSON has it as
`mainThreadBlock`, and the HTML report lists it under the incident's chart.

Occurrences that blame the same thing on the same screen under the same mark and context are one
incident, so a report says layout jank happened seven times and keeps the worst of the seven windows
rather than seven copies of it.

```kotlin
lifecycleScope.launch {
    for (incident in FrameHud.incidents()) {
        Log.w("app", "${incident.worst.trigger.summary}, ${incident.occurrences} time(s)")
    }
}
```

Incidents also land in the session export, worst case first: the HTML report draws each kept window
with the trigger marked on the chart, and the JSON carries the diagnosis, how often the case
happened, the window stats and every frame in it. Only the worst cases are kept, and `reset` clears
them. An incident read before its window is full shows the frames it has so far and keeps filling.

## Perfetto flight recorder

A trace explains the jank that `FrameMetrics` can only report, but it has to be recording before the
jank happens, and nobody records for an hour on the chance that it will.

Perfetto records into a ring buffer and keeps what it holds only when something asks. QA starts that
trace over adb, FrameHUD asks when an incident opens, and what lands on disk is the seconds around
the jank rather than the whole run.

Name a trigger, and every incident asks for it:

```kotlin
FrameHud.config = FrameHud.config.copy(perfettoTrigger = "framehud_incident")
```

Record with a config that waits for that name. `atrace_apps` puts the app's own sections in the
trace, FrameHUD's `framehud:*` among them:

```protobuf
buffers {
  size_kb: 65536
  fill_policy: RING_BUFFER
}
data_sources {
  config {
    name: "linux.ftrace"
    ftrace_config {
      ftrace_events: "sched/sched_switch"
      ftrace_events: "sched/sched_waking"
      atrace_categories: "gfx"
      atrace_categories: "view"
      atrace_apps: "com.example.app"
    }
  }
}
trigger_config {
  trigger_mode: STOP_TRACING
  trigger_timeout_ms: 1800000
  triggers {
    name: "framehud_incident"
    stop_delay_ms: 2000
  }
}
```

```
cat flight.txtpb | adb shell perfetto --txt -c - \
  -o /data/misc/perfetto-traces/flight.pftrace --background
```

`stop_delay_ms` is how much of the run after the incident the trace keeps, and `trigger_timeout_ms`
how long the recording waits for one. A trace nothing ever asks for writes nothing at all.

An app can ask at a moment of its own with `FrameHud.retainTrace()`, and QA with the `RETAIN`
broadcast from [the adb set](#driving-over-adb). Asking again within five seconds changes nothing,
so a burst of incidents costs one ask rather than one per frame. The session report names the
trigger and counts the asks, so a run that retained nothing does not look like one that was never
wired up.

FrameHUD neither starts, configures nor reads the trace. It runs `/system/bin/trigger_perfetto`,
which any app may do, and the rest is Perfetto's. Where that binary is missing the failure arrives
once as a `FrameHudEvent.InternalFailure` rather than on every incident.

## Naming screens

Stats split by screen. An activity that shows fragments is named after the fragment on screen, and
any other activity after its own class.

Navigation needs nothing more. With `app:defaultNavHost="true"` its host is the activity's primary
navigation fragment and moves its own to each destination it shows, so a single-activity app gets a
screen per destination. FrameHUD follows that chain of primary navigation fragments to its end and
looks again whenever a fragment resumes. An app that swaps fragments itself marks the one on screen
with `setPrimaryNavigationFragment` in the transaction that resumes it; `hide` and `show` leave
every fragment resumed, so a swap made that way goes unseen and the app names its screens itself.
An app without androidx.fragment keeps activity names and gains no dependency, and
`nameScreensByFragment = false` in the config keeps one screen per activity in an app with it.

A single-activity Compose app has no fragment to go by, and stays one screen for the whole session
until it names its screens. Name them with the route:

```kotlin
navController.addOnDestinationChangedListener { _, destination, _ ->
    FrameHud.screen = destination.route
}
```

Use the pattern `product/{id}`, not `product/12345`, so every product page counts as one screen.
A new name closes the stats of the previous screen and starts the next. The name holds until the
next assignment, so an app that names screens must name every screen it shows. `null` returns to
fragment and activity class names. A name has to stand apart [in a trace](#in-a-system-trace); a
mark follows the same rule. A type-safe route reads as the full name of its class, package
included, so drop the package if that can run past 110 characters.

A build R8 has been through names a fragment by what R8 left of its class. A QA flavour that wants
the names it wrote keeps them:

```
-keepnames class * extends androidx.fragment.app.Fragment
```

## Dialogs and second displays

A dialog, a popup and a `Presentation` each draw in a window of their own, and FrameHUD only finds
the one the activity in focus owns. Hand over the rest and each becomes a screen of its own:

```kotlin
dialog.setOnShowListener { FrameHud.measureWindow(dialog.window!!, "checkout/promo") }
dialog.setOnDismissListener { FrameHud.forgetWindow(dialog.window!!) }
```

Its frames count towards the session and towards that screen, so it stands next to the activity
screens in `worstScreens()`, in both reports and in the baseline comparison. The live panel readings,
marks and jank events stay with the activity, because that is the window the panel draws over.
While a window you handed over is itself the one in focus, its frames count on the focused screen.
Hand the same window over under another name and its next frames count there.
Disabling FrameHUD forgets every window handed over, so hand them over again after `enable()`.

## Screen history

Walk through the app first, then look at which screens were worst instead of reading each one live.
Tap `▤` in the panel header to switch between the metrics and the screens, and tap it again to
switch back.

```
SCREENS                            118 FPS
screen                 frm  jank   p95 frz
checkout               640  18.4  31.2   2
product/{id}          1820   6.1  19.7   0
cart                    90   2.2  13.4   0
```

```kotlin
lifecycleScope.launch {
    val worst = FrameHud.worstScreens().firstOrNull() ?: return@launch
    Log.w("app", "${worst.id.name} is the worst screen so far")
}
```

Worst first means most frozen frames, then most jank, then the slowest p95. A screen with fewer than
60 frames cannot be judged on its p95, so it comes last however bad it reads. The session report has
the same table.

## Marking an interaction

A screen summary tells you which screen is slow; a mark narrows that down to one interaction.

```kotlin
FrameHud.mark = "scroll"
try {
    listState.animateScrollToItem(lastIndex)
} finally {
    FrameHud.mark = null
}
```

Clear it in a `finally`: a mark left behind keeps taking the frames after the interaction, and a
scroll that is cancelled halfway never reaches the line below it.

A scroll under the user's finger has no line to wrap. `framehud-compose` marks a list for as long as
it scrolls:

```kotlin
implementation("com.timkrest:framehud-compose:0.22.0")
```

```kotlin
val listState = rememberLazyListState()
MarkWhileScrolling(listState, name = "feed")
```

It takes any `ScrollableState`, and leaves alone a mark set elsewhere while the list stands still.
It needs Compose 1.7.8 or later and runs on whichever FrameHUD build the variant has, so a release
build that calls it needs `framehud-noop`.

Frames that begin to draw while the mark is set belong to it. The header reads `▸ scroll` instead of
the timing and every event fired meanwhile carries the name; clearing the mark reports a `MarkEnded`
whose stats cover that stretch alone. The panel's own rows keep covering the usual window and
session, and the header only labels them.

Leaving or renaming the screen clears the mark, so a gesture never spills into the next screen.

## Measurement context

`FrameHud.context` keeps a few `key=value` pairs next to the screen and the mark: a UI variant, an
action, a test scenario. Every event carries the pairs set at the moment it happened, and exports
retain them, so a report says where jank happened and under which conditions.

```kotlin
FrameHud.context = mapOf("variant" to "new_checkout")
```

Changing the context closes nothing; it only annotates what follows.

## Exporting a session

`exportSession` writes the session since the last reset as JSON and a self-contained HTML report,
and returns both files. Each holds the stats and the phase breakdown for the session and for the
current screen, the frame window, the worst frames with wall-clock timestamps, every incident, the
process health of the run, the counters the app kept, the Perfetto trigger it asked for, context,
device, app version, measurement state and confidence issues. They land in `framehud/` under the
app's external files directory, so CI pulls them without root. A device that reports no external
storage falls back to the app's internal directory, which `adb pull` cannot read at all;
`adb exec-out run-as <package> cat files/framehud/<file>` gets a report out of there, and
`shareSession` opens the system share sheet either way. Nothing is ever uploaded. A write that
fails throws rather than returning no export, so a call that must not crash the app catches
`IOException`. `saveBaseline`, `compareWithBaseline` and `history` answer the same way.

```kotlin
lifecycleScope.launch {
    val export = FrameHud.exportSession() ?: return@launch
    FrameHud.shareSession(activity, export)
}
```

```
adb pull /sdcard/Android/data/<package>/files/framehud/
```

## Driving over adb

The commands live in an artifact of their own, which `framehud` already brings in:

```kotlin
qaImplementation("com.timkrest:framehud-qa:0.22.0")
```

A build carrying it answers broadcasts, so a QA build starts reporting, marks a scenario and pulls
the result without a rebuild:

```
adb shell am broadcast -a com.timkrest.framehud.ENABLE <package>
adb shell am broadcast -a com.timkrest.framehud.SCREEN --es name "product/{id}" <package>
adb shell am broadcast -a com.timkrest.framehud.MARK --es name checkout <package>
adb shell am broadcast -a com.timkrest.framehud.CONTEXT --es scenario smoke <package>
adb shell am broadcast -a com.timkrest.framehud.EXPORT <package>
adb shell am broadcast -a com.timkrest.framehud.BASELINE <package>
adb shell am broadcast -a com.timkrest.framehud.RETAIN <package>
adb shell am broadcast -a com.timkrest.framehud.HISTORY <package>
```

`DISABLE` and `RESET` complete the set. Omitting `--es name` clears the screen or the mark, and
`CONTEXT` without extras clears the context. A name FrameHUD refuses answers `failed:` and leaves
the one already set in place, so a script that passes an empty variable hears about it. `EXPORT`
answers with the report's path in the broadcast result, and `BASELINE` with the path of the baseline
if it updated one, so a script pulls whichever directory the device chose. `RETAIN` asks the
[flight recorder](#perfetto-flight-recorder) to keep the trace. `HISTORY` answers with the path of
the [past runs](#past-runs) once it has filled in how they ended, an ANR's main thread stack
included.

A release-signed QA flavour takes the artifact on its own, and the signing is what makes it worth
doing: R8 has run, and the timings are the ones a user's device produces.

The receiver has to be exported, because `adb shell am broadcast` cannot reach it otherwise, and it
requires the sender to hold `android.permission.DUMP`. The shell holds it; an app a user installs
cannot be granted it. A build that wants the panel without the commands drops the receiver:

```xml
<receiver
    android:name="com.timkrest.framehud.FrameHudCommandReceiver"
    tools:node="remove" />
```

## In a system trace

While a system trace records, screens and marks show up as `framehud:screen:<name>` and
`framehud:mark:<name>` sections, a jank burst as `framehud:jank_burst`, and jank percent, p95,
frozen frames and heap use as `framehud.*` counters. What the app keeps through `FrameHud.counter`
joins them as `framehud:counter:<name>`. Macrobenchmark's `TraceSectionMetric` measures the named
sections, and all of it reaches the trace a [flight recorder](#perfetto-flight-recorder) keeps
around an incident.

A name FrameHUD writes there has to stand apart from every other: not blank, no longer than 110
characters, and carrying no `|` or control character. A longer name gets cut down to one another
name could share, and the rest end the record or split it. A screen, a mark and a counter follow the
same rule, and FrameHUD refuses a name that breaks it rather than let a trace merge two of them.

## Lost time

`IntervalStats.lostTimeMs` sums how far the late frames ran past the budget in force. Jank percent
counts every late frame as one bad frame however late it ran; lost time keeps the size of the miss,
so two screens at the same 5% jank stop looking alike.

The panel adds a line for it once it is above zero, and both reports have it per session and per
screen. `JankThresholds(maxLostTimeMsPerFrame = 0.5f)` fails a test on it, spread over every frame of
the run, so a longer test does not need a larger limit.

## Frame budgets

A frame is janky when it runs past the deadline the display gave it. Below Android 12 that is one
refresh interval, 16.7 ms at 60 Hz and 8.3 ms at 120 Hz. From Android 12 the system names the
deadline of every frame itself, and it can be longer than the interval. A screen that has to hold
120 Hz on a 60 Hz test device, or one you already know is heavy, can be judged against a number you
pick instead.

```kotlin
FrameHud.config = FrameHud.config.copy(
    frameBudgetsMs = mapOf(
        IntervalId.Screen("feed") to 8.3f,
        IntervalId.Mark("scroll") to 8.3f,
    ),
)
```

A budget covers everything its interval holds. `IntervalId.Session` covers every screen, and a
screen covers the marks made on it. An entry deeper in wins. Everything that interval reports
follows the budget: jank percent, lost time, the longest jank streak, the incidents it opens and
the baseline it is compared against.

While such a screen is in focus the panel follows the same budget: the number in the header and the
line across the sparkline. `IntervalReport.frameBudgetMs` says which budget judged a row, and both
reports print it. Deadlines of one display differ by fractions of a millisecond, so when 95% of the
frames share a budget to the millisecond, it is the mean of theirs. An interval without such a
majority reports none: every frame there was judged by its own deadline.

## Where the time went

`IntervalStats.phases` breaks a session, a screen or a mark down by pipeline phase, as
`PhaseAverages`: the milliseconds an average frame spent in layout, draw, swap buffers and the rest,
and the stage it was bound by.

The panel's phase rows cover the last `metricsSampleWindowFrames` frames, so a screen that stuttered
for two seconds can look fine again by the time you read them; `IntervalStats.phases` covers every
frame of the interval. The jank cause comes from neither: it reads `window.lateFramePhases`, the
same averages over only the late frames of the window. Both reports carry the breakdown per session
and per screen, and the HTML report puts the two side by side.

`PhaseAverages.gpuMs` is null until the driver reports GPU time, which needs API 31+.

## Process health

Every few seconds FrameHUD samples the process behind the frames: CPU, PSS, thread count and open
file descriptors, each with the peak since the last reset.

```
cpu 42% ▲61 · pss 210 ▲228 MB
thr 38 ▲41 · fd 129 ▲140
```

CPU is a share of one core, so eight busy cores read 800%. Steady growth is the point: a screen that
leaks threads or file descriptors shows it here long before it janks. The figures land in the
session report and in every incident, and one the platform will not report on a device is left out
rather than read as zero.

Sampling runs on its own `framehud-process` thread, because reading PSS walks the process's mappings
and on an older device that takes long enough to hold up frame collection. Moving to another screen
does not bring a sample forward. CPU is empty in the first sample, in the first one after a reset and
in the first one after the app was away for longer than the usual interval.

## Counters

A number the frame pipeline knows nothing about can sit next to the frame data: an image decode
queue, cache misses, items in flight.

```kotlin
private val queue = FrameHud.counter("decode queue")

fun onDecodeQueued() {
    queue.set(pending.size)
}
```

`set` replaces the value, `add` moves it, and both are safe to call from any thread. FrameHUD reads
the value on its own tick, so the panel, the trace and the reports show it as sampled. The peak is
not sampled: every write raises it. A reset moves the peak down to what the counter reads then and
leaves the value alone, because the value belongs to the app: a tally keeps counting across a reset,
and a gauge keeps its last reading.

The panel gets a row per counter, four of them with the rest counted as `+N more counters`, the
session report lists them all, and every incident keeps what they read when it fired. In a system
trace the counter above becomes a `framehud:counter:decode queue` track, under the name the app gave
it, next to but never on top of the `framehud.*` tracks FrameHUD reports on itself.

Sixteen names are tracked and anything past that is dropped with a warning in logcat. A name has to
stand apart [in a trace](#in-a-system-trace), the same rule a screen and a mark follow.
`FrameHud.counters` is the same list as a `StateFlow`, for an app that reads the numbers without the
panel.

In Compose, `framehud-compose` counts how often a composable composes. Put one line at the top of
the one you suspect:

```kotlin
@Composable
fun ProductRow(product: Product) {
    CountCompositions("product rows")
    // ...
}
```

Every composition adds one, the first included, so a counter that keeps climbing while nothing on
screen changes points at a composable that recomposes more than it should.

## Measurement confidence

`IntervalStats.confidence` lists what got in the way while the stats collected: dropped
`FrameMetrics` reports, thermal throttling, power save or a battery at 15% or below, a refresh-rate
change, an emulator, a sample too short. Each issue names the figures it taints:
an emulator only the render-thread and GPU phases, a refresh-rate change jank percent, lost time and
streak (never for an interval judged by a budget from `frameBudgetsMs`), a short sample the
figures it cannot support (p99 below 300 frames, p95, jank percent and lost time below 60, p50 below
20).
The rest taint every figure.

The JSON export carries the issues for the session and the screen, the HTML report lists them, and
`ScreenEnded`/`MarkEnded` summaries end with `(suspect measurement)`.

## Past runs

Metrics live in memory, so restarting the app takes them with it. Say how many runs to keep and
FrameHUD writes each one to a file next to the exports.

```kotlin
FrameHud.config = FrameHud.config.copy(keptRuns = 10)
```

A run is everything measured since the process started, or since the last reset. It is written when
the app leaves the foreground, that is when its last started activity stops. Moving to another
activity writes it too: the first time at once, then at most once every 30 seconds. Rotating writes
nothing. A run still going rewrites its own record rather than adding one. A run killed while it is
showing holds what it had at the last write.

```kotlin
lifecycleScope.launch {
    val previous = FrameHud.history().firstOrNull() ?: return@launch
    val checkout = previous.interval(IntervalId.Screen("checkout")) ?: return@launch
    Log.w("app", "checkout ran at ${checkout.stats.p95FrameMs} ms p95 last time")
}
```

`history()` answers newest first and leaves out the run in progress. Every run carries the session,
each screen and each mark it measured, next to the device and the app version it ran on. The file is
`framehud/history.json`, and `adb pull` reaches it the way it reaches the exports; it throws when it
cannot read the file rather than answering that nothing was recorded.

On API 30+ a run also says how its process ended. `exit` carries the reason the system gives, an ANR,
a crash or memory reclaimed, with its description and the screen and mark in front of the user at
that moment. FrameHUD leaves those two with the system as they change, through
`setProcessStateSummary`, and the system hands them back once the process is gone, so the exit lands
on the run when a later process reads the history and writes it back to the file. The system keeps
one such summary per process: an app that leaves its own there loses it while runs are kept. A
process that ended in the background has no screen, and a run killed on its first activity, before
any write, has no record to carry its exit. The summary holds 128 bytes: a mark that does not fit is
left out first, then the screen.

An ANR also keeps `mainThreadStack`: the main thread's frames from the trace the system dumped, top
first, with the lock it waited on when there was one.

```kotlin
lifecycleScope.launch {
    val exit = FrameHud.history().firstOrNull()?.exit ?: return@launch
    if (exit.reason == ExitReason.ANR) {
        Log.w("app", "ANR on ${exit.screen} at ${exit.mainThreadStack.firstOrNull()}")
    }
}
```

This is not the baseline. The baseline keeps the figures of the last runs per interval and answers
whether this run is worse than usual. The history is the runs themselves, each with the time it was
written.

## Comparing with earlier runs

A fixed threshold that fits one device is flaky on the next, which is the usual reason a jank gate
ends up switched off. A baseline replaces it: a run compares itself with what earlier runs measured
on the same device and Android version.

The baseline is a file, next to the exports. CI pulls it after a run and pushes it back before the
next one, so a device that gets wiped between runs still has one.

```
adb shell am broadcast -a com.timkrest.framehud.BASELINE <package>
adb pull /sdcard/Android/data/<package>/files/framehud/baseline.json
adb push baseline.json /sdcard/Android/data/<package>/files/framehud/baseline.json
```

The command adds the session to `framehud/baseline.json` and answers with its path, which is
the one to use, or says that the run added nothing: it is in the baseline already, or too short or
tainted. A device with no external storage keeps the file inside the app, where `adb pull` and
`adb push` are refused and the round trip goes through `run-as` instead:

```
adb exec-out run-as <package> cat files/framehud/baseline.json > baseline.json
adb shell -T "run-as <package> sh -c 'cat > files/framehud/baseline.json'" < baseline.json
```

Calling the command twice without a `RESET` in between changes nothing, so a repeated command cannot
weigh one run twice.

With the file in place, both reports carry the delta per session, per screen and per mark, and name
the phase that grew the most.

A baseline holds only figures per frame or per share of frames: percentiles, jank percent, lost time
per frame, frozen frames as a percent, and the phase averages, so a run twice as long does not read
as a run twice as bad. A baseline recorded somewhere else is not compared at all, and the report
says where it came from.

For every figure the baseline keeps the last ten values, the oldest dropped first. A run is compared
with their median, so one bad run among them does not move it. The report also shows the noise: how
far apart the recorded runs usually are, 1.4826 times the median distance from the median. A change
smaller than the noise says nothing about the app.

Record ten runs of the same scenario on the same build before trusting the comparison. The gate
starts to judge at eight. After that add only runs you accept as normal, because a slow run you save
becomes part of the baseline.

Jank percent and lost time depend on the frame budget that judged them, so each budget has its own
values, rounded to the millisecond. Runs on an adaptive display, where fewer than 95% of the frames
share a deadline, form one more group and compare with each other. Percentiles and phases are
milliseconds and compare under any budget.

A figure a confidence issue taints stays out of the baseline and out of the comparison, and it never
pushes a clean value out. Thermal throttling taints every figure of a run. A sample too short taints
only the figures it cannot support, so the rest of that run still counts. A screen or a mark with fewer than
20 frames adds nothing at all. A refresh-rate change taints nothing here, because runs are already told
apart by the budget that judged them. The report says how many runs stand behind each figure.

A baseline or a history written by an older FrameHUD with another schema is ignored, which logcat
says, so record the baseline again. A file FrameHUD cannot read, or one a newer version wrote, stays as
it is: the gate, `saveBaseline`, `compareWithBaseline` and `history` throw, and an export leaves the
comparison out. Delete the file to start over.

In code, `saveBaseline` writes the file, or returns `null` when this run added nothing: it is in the
baseline already, or too short or tainted. `compareWithBaseline` returns the deltas, and
`FrameHud.baselineOverride` compares against a baseline of your own instead of the file. Start from
`Baseline(BaselineEnvironment.current(), emptyMap())` and add each run with `updatedWith`, or put the
values in yourself:

```kotlin
FrameHud.baselineOverride = Baseline(
    environment = BaselineEnvironment.current(),
    entries = mapOf(
        IntervalId.Session to BaselineEntry(
            metrics = mapOf(BaselineMetric.P95_MS to BaselineValues(11.8f, 12.1f, 12f, 12.4f, 11.9f)),
        ),
    ),
)
```

## Fail tests on jank

```kotlin
androidTestImplementation("com.timkrest:framehud-instrumentation:0.22.0")
```

```kotlin
@get:Rule val noJank = DetectJankAfterTestSuccess(JankThresholds(maxJankPercent = 2f))
```

The rule resets the collector before each test and checks the thresholds after the test passes, so a
failing test keeps its own error. Session totals outlive the panel, so the numbers survive
`ActivityScenario` closing the activity.

With no arguments the rule allows 5% jank and no frozen frame. A test that draws no frame at all
fails with `no frames were collected`, so a class that mixes UI tests with others marks the others
`@SkipJankDetection`. `Float.POSITIVE_INFINITY` or `Int.MAX_VALUE` turns a single limit off.

A threshold whose figure a confidence issue taints cannot pass or fail honestly, so the gate calls
the run inconclusive and reports both the figure and the issue. The default `OnInconclusive.FAIL`
fails the test, `OnInconclusive.WARN` logs the message and lets it pass, and `OnInconclusive.SKIP`
reports the test as skipped, which is what a shared CI device usually wants: a run the machine was
too busy to measure blocks nothing, and no regression is called clean. A violated threshold with a
clean figure fails in every mode.

A threshold can be relative instead of fixed. `BaselineThresholds` fails a test once a figure grows
too far past the baseline for that device:

```kotlin
@get:Rule val noJank = DetectJankAfterTestSuccess(JankThresholds.baselineOnly())
```

By default it checks p95, jank percent and lost time per frame. `baselineOnly` turns the fixed limits
off and leaves the comparison. Passing `baseline` to `JankThresholds` yourself keeps both, and a test
then has to clear the fixed limits as well.

A figure fails when it grew past the median by more than each of these:

- 10% of the median, `maxRelativeIncreasePercent`;
- half a millisecond for percentiles, half a percentage point for jank, a tenth of a millisecond per
  frame for lost time, nothing for frozen frames;
- 3.5 times the noise between the recorded runs.

The more the runs differ, the larger a change has to be to fail. In a simulation with 10% spread
between runs, about one unchanged run in seven failed against five baseline runs, one in fifteen
against eight and one in twenty against ten. Record ten.

A figure with fewer than `minBaselineRuns` values, eight by default, never fails. The check logs
`p95 has 2 of 8 baseline runs` and still judges the figures that have enough. With no baseline yet,
or none for this interval, it logs and passes. A baseline from another device is inconclusive, and so
is a figure this run measured with a confidence issue.

To opt out, annotate a test or class with `@SkipJankDetection`, or call
`JankAssertions.assertNoJank("checkout test")` at a point you choose. The first argument is a caption
for the message.

Both check the whole session unless you name an interval. The thresholds and the baseline then judge
that screen or mark, and an interval that was never measured fails with the names that were:

```kotlin
JankAssertions.assertNoJank("checkout test", interval = IntervalId.Mark("scroll"))
```

The gate resets the collector, and `FrameHudResetRule` clears what outlives a test on top of that:
the screen, the mark, the context and the baseline override. A suite that sets any of them starts
the next test with them still in force otherwise. The rule writes the main-thread properties on the
main thread, whichever thread the test runs on.

```kotlin
@get:Rule val resetFrameHud = FrameHudResetRule()
```

A rule that opens a mark belongs inside this one, because ending a mark reaches event listeners.

## When something looks wrong

- **No panel.** `enabled` is false, `overlayMode` is `NONE`, or the code runs in a secondary process:
  FrameHUD starts from a `ContentProvider`, which Android creates in the main process only. Without
  the overlay permission the panel lives in the app window and comes back on every activity, see
  [Overlay permission](#overlay-permission)
- **The numbers stand still.** Nothing is drawing. A static screen produces no frames to report
- **`gpu` reads `n/a`.** The device or its driver does not report GPU time, see
  [GPU](metrics.md#gpu)
- **Render rows are grey and the header says `EMU`.** An emulator times the host's GPU, see
  [On an emulator](metrics.md#on-an-emulator)
- **Fragment screens are called `a` or `b`.** R8 renamed them, see the keep rule in
  [Naming screens](#naming-screens)
- **`history()` is empty.** `keptRuns` is 0 unless set, and the run in progress is never in it
- **`exit` is null.** Below API 30, or the run was killed before its first write
- **The jank gate says no frames were collected.** The test drew nothing while the rule watched

## Overlay permission

With `SYSTEM_ALERT_WINDOW` granted, the panel lives in a system window and survives moving between
screens. Without it the window belongs to the current activity, so the panel is recreated on every
screen change, and a `⧉` button appears that opens the permission screen.

Either way the panel is on screen only while an activity of the app is in focus, and it is built after
that activity has drawn its first frame.

The library never opens it on its own. Set `overlayMode = APP_WINDOW` to stay in the app window and
hide that button.

<details>
<summary>Installing by hand instead of the provider</summary>

Drop the provider and call `FrameHud.install(application)` from `Application.onCreate()`. The panel
comes up with the next resumed activity, so a call made later skips the screen already open.

```xml
<provider
    android:name="com.timkrest.framehud.FrameHudInstaller"
    android:authorities="${applicationId}.framehud-installer"
    tools:node="remove" />
```

</details>

## Sample

```
./gradlew :sample:installDebug
```

Three tabs over one run.

**Load** is a 300-row list with seven toggles: blocking the main thread, freezing it past 700 ms
every few seconds, overdrawing, allocating per row, nesting layouts, churning garbage, decoding in
the background. Each moves a different metric,
and whichever ones you pick travel with every event and every incident as measurement context. The
switch above the list judges frames by a budget instead of the display deadline, 16 ms for the
session and 8.3 ms while the list scrolls. Scrolling is marked. A row opens as a screen named
`row/{index}` that reports itself usable once its data is in.

**Readouts** is every reading FrameHUD keeps, taken from the flows instead of from the panel: the
rolling window, the phases, the session, the diagnosis, memory, thermal, process health, counters.
Two of those counters are the app's own. `rows composed` climbs while the list recomposes, and
`decode queue` follows the background queue while that toggle is on.

**Session** is what a QA run ends with. Read the intervals with the budget each one followed, the
screens worst first, and the incidents with the readings they fired under. Save a baseline, compare
against it, keep past runs and read how the last ones went, freeze the readings, toggle collection,
share the report, hand a dialog window over to be measured, or switch the flight recorder on and
ask a Perfetto trace to keep what it holds.

## Versioning

Every FrameHUD artifact in a configuration resolves to one version, the newest any of them asks for.

Before 1.0 the public API can change in a minor release; the changelog says what to write instead.

1.0 fixes it. Within a major version binary compatibility holds, with two exceptions a minor
release may still make. Both are caught by the compiler, and rebuilding against the new version
settles both:

- An input you build gains a field, which changes the signature of its constructor and `copy`:
  `FrameHudConfig` gains an option, `JankThresholds` or `BaselineThresholds` a limit, or `Baseline`
  with its parts, `BaselineEnvironment` or an `IntervalId` grows. Building them is the point, so they
  stay public and grow with it.
- A sealed type gains a subtype or an enum a constant: a new event, a new confidence issue, a new
  jank cause, a new `ExitReason`. A `when` over it that has no `else` stops compiling.

Everything FrameHUD hands you, the stats, events, jank causes, confidence issues and comparisons,
carries no public constructor and no `copy`, so it gains figures without breaking anyone. A test
that needs one builds it with its `of` factory under `@OptIn(InternalFrameHudApi::class)`, which
promises nothing. Something on its way out is deprecated first, for at least one minor release, with
`@Deprecated` naming what replaces it, and goes in the next major version.

## Non-goals

- The panel in release builds. It is a debug tool, and `framehud-noop` exists so release code
  compiles without it.
- FPS in a notification. An app in the background draws no frames, so there is nothing to show. When
  the panel covers what you are testing, tap it down to one line or read logcat.
- Uploading anything anywhere. Measurements stay on the device.
- Process startup and production aggregates. FrameHUD times the screen in front of you, first frame
  and usable frame included; a cold start belongs to Macrobenchmark, and an installed base to Play
  Vitals and Firebase Performance.
- A system profiler or trace viewer of its own. FrameHUD leaves markers and may signal an event, but
  Perfetto records and analyzes the trace.
- Rendering outside the View and Canvas pipeline. `FrameMetrics` reports nothing for Vulkan, OpenGL or
  a game engine, so neither can FrameHUD.
- A Gradle plugin for the jank gate. It would wire `debugImplementation` and `releaseImplementation`
  per variant and save a `@get:Rule` line per module, but following AGP across versions costs more
  than both are worth.
- Other platforms. Frame phases come from `FrameMetrics`, which is Android and nothing else.
