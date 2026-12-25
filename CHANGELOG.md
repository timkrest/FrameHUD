# Changelog

All notable changes to this project are documented here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow
[Semantic Versioning](https://semver.org/spec/v2.0.0.html) with the two exceptions the
[guide's Versioning section](docs/guide.md#versioning) names.

## [Unreleased]

## [0.23.0] - 2026-12-25

Record the baseline again after this update: the old `baseline.json` and `history.json` are ignored.

### Added

- `OverlayMode.NONE` collects without a panel.
- `JankAssertions.assertNoJank` takes an `interval`, so a test can judge one screen or one mark.
- `BaselineThresholds.minBaselineRuns`: a figure with fewer recorded runs, eight by default, is not
  judged.
- `FrameWindowStats.lateFrames` and `lateFramePhases`: how many frames of the window were late and
  where their time went.
- `MemoryStats.recentBlockingGcPercent`: the share of the last five seconds spent in blocking GC.
- `IntervalStats.lostTimeMsPerFrame` and `PhaseDelta.noiseMs`.

### Changed

- A frame counts on the screen, the mark and the run that were set when it began to draw, however
  late its report comes. The last frames before a pause, a rename or a reset are no longer lost or
  moved to the next screen. Reads, exports, `ScreenEnded` and `MarkEnded` wait up to half a second
  for reports still on their way.
- The jank cause and the verdict come from the late frames alone. They used to come from the average
  frame, so a few frames that waited to start were blamed on whatever stage the smooth ones spent
  longest in.
- A baseline keeps the last ten values of every figure instead of a running mean. A run is compared
  with their median and has to move further than the runs differ among themselves. Jank and lost time
  are kept for each frame budget apart, and runs on an adaptive display compare with each other.
- Percentiles are the mean of the frames in their bucket instead of the edge of the bucket.
- GC counts only blocking collections. A concurrent one does not stop the app and no longer explains
  jank.
- The panel is built after the first frame of the activity it appears over, and its content is put
  together off the main thread. `FirstFrame` no longer includes it.
- `metricsThrottleIntervalMs` only limits how often `metrics` is published. Jank is looked for every
  250 ms.
- A run is written to `history.json` when the app leaves the foreground and at most every 30 seconds
  while activities change, not on every pause. Rotating the device writes nothing.
- PSS and `/proc` are read every five seconds instead of also on every activity change.
- FrameHUD works with Kotlin 2.1, AGP 8.6 and `compileSdk` 34, and no longer raises Compose in an app.
  `framehud-noop` brings only the Kotlin stdlib 2.2.0, coroutines 1.6.4 and `androidx.annotation`
  1.2.0. `framehud-metrics` adds `androidx.activity` 1.7.0, `androidx.core` 1.12.0 and
  `androidx.tracing` 1.0.0 instead of the latest versions.
- `FrameHud.show()` and `hide()` are `enable()` and `disable()`, `toggleFreeze()` is `setFrozen(Boolean)`,
  and `screens()` is `worstScreens()`.
- `MetricValue.peakMs` is `peakSinceResetMs`, and the frames of `FrameWindowStats` and `IncidentWindow`
  are `history`.
- `JankThresholds.maxLostTimeMs` is `maxLostTimeMsPerFrame` and judges the lost time spread over every
  frame, so the limit does not depend on how long the test runs.
- A screen or a mark with fewer than 20 frames no longer enters the baseline, and its phases are not
  compared with it. A phase is named as grown only past its noise.
- `assertNoJank` and `compareWithBaseline` throw when `baseline.json` is damaged or cannot be read, and
  `history` when `history.json` is. The gate used to pass as if there were no baseline.
- A refresh rate change no longer makes a jank or a lost time limit inconclusive, and `isSuspect` is no
  longer true because of it: every frame is judged by the deadline it had. It is still among the issues.
- Calling `measureWindow` again with another name renames the window. It used to do nothing.
- `saveBaseline` returns `null` when the run added nothing. It used to return the baseline as if the run
  had joined it, and `BASELINE` over adb answered with a file that might not exist.
- `FrameHudResetRule` clears before a test and no longer after it, which wiped the session before
  `DetectJankAfterTestSuccess` could judge it.
- The panel colors FPS against the rate the system asks of the app, so an app held at half the display
  rate is no longer red.
- The screens table of the panel shows names up to 20 characters and five-digit frame counts. A panel
  taller than its window ends with `+N rows`.
- The fields of `PhaseAverages` end in `Ms`, `JankDiagnosis.HEALTHY` is `NOT_MEASURED`,
  `MemoryStats.gcCount` and `gcTimeMs` are `blockingGcCount` and `blockingGcTimeMs`,
  `JankCause.Gc.timePercent` is `recentTimePercent`, and `BaselineEntry.runs` is `mostRuns`.
- `BaselineEntry.get` takes the budget of the interval next to the metric.
- An interval under 60 frames is too short to judge lost time, as it already was for jank percent.
- `FrameHudCounter` asks for an opt-in to implement it.
- The export schema is 9, the baseline schema is 4, the history schema is 3.

### Removed

- `FrameHudConfig.metricsThreadName`.
- `FrameHud.toggle()`. Read `config.enabled` and call `enable()` or `disable()`.
- `BaselineEntry.of`, `MetricDelta.baseline`, `IntervalComparison.recordedRuns` and
  `IntervalComparison.gap`. Build an entry from `BaselineValues`, read `baselineMedian`, `noise` and
  `baselineRuns` of the delta, and look a gap up in `uncompared`.

### Fixed

- `unattributed` no longer counts swap buffers and the GPU twice when they overlap.
- A refresh rate change no longer marks an interval judged by a fixed budget from `frameBudgetsMs`.
- A jank burst exactly as long as the threshold is no longer lost to rounding.
- A window passed to `measureWindow` that also gets focus no longer counts every frame twice, and a
  frame the system reports twice counts once.
- A clear regression in `assertNoJank` fails the test even when another check is inconclusive.
- Renaming a screen no longer stops the count of a dialog measured under the old name.
- A frozen frame of a window passed to `measureWindow` no longer raises `FrozenFrames` for the activity
  behind it, and such a window counts nothing while the app's own activities are paused.
- `VsyncStarvation` is judged against the rate the system asks of the app. An app held at half the
  display rate is no longer blamed for it.
- A CPU reading no longer averages over the time the app spent in the background.
- The panel could stay on screen after the app left it, or stay on the activity that lost focus in
  split screen.
- On a display with a cutout the panel could be dragged past the edge, and a panel pushed back from the
  edge did not follow the finger at once.
- The panel fits the screen at a large font scale, and TalkBack reads its state and the names of its
  buttons.
- On API 35 and later the panel's own redraws no longer count when the system picks a refresh rate.
- An export made after `disable()` lost the temperature and the battery.
- A recursive call counted once per level in the calls of a blocked main thread and hid the rest.
- An incident no longer takes the reports dropped on the previous screen.
- A reset while the app was in the background left the old GC share, and the memory readings were zero
  until the next sample.
- The screens table changed while the readings were frozen, and the first tap over it did nothing.
- Calling `setFrozen` from a collector of FrameHUD's own flows could deadlock the app. A pending reset no
  longer moves readings frozen after it, and leaving an activity no longer zeroes the frozen tick rate.
- `measureWindow` called before the first activity resumed did nothing.
- An idle list with `MarkWhileScrolling` ended the mark of another list with the same name.
- An incident right after a reset could show the main thread stack from before it.
- A block of the main thread lasted up to 0.8 seconds longer in an incident than it did in the app.
- `history()` could list the run in progress when a reset came while the file was being read.

## [0.22.0] - 2026-12-23

### Changed

- The panel is drawn with plain views instead of Compose. Inside the app window it was composed anew
  on every activity, before that activity's first frame, and `FirstFrame` counted it as the app's own
  time. Views leave a small part of that. `framehud` no longer brings Compose, Lifecycle or SavedState
  into the build.
- The panel formats its numbers without `String.format`, which took as much of the main thread on every
  update as laying the text out.
- The panel takes new readings at most once per `metricsThrottleIntervalMs`. Memory, thermal and counter
  readings used to redraw it on their own in between.
- Events are delivered in order on a `framehud-events` thread instead of the metrics thread, so a slow
  listener no longer makes the system drop frame reports.

### Removed

- `ConfidenceIssue.SlowListener`: a listener can no longer hold up the measuring. A `history.json` that
  recorded one still reads.

### Fixed

- A newly opened activity was measured at `fallbackRefreshRateHz`, because its window was not attached
  to a display yet. On a display faster than 60 Hz that skewed the colour of the FPS, the refresh rate
  in the export and the verdict about too few Choreographer ticks, and below API 31 the frame budget
  itself.
- `FirstFrame` no longer goes missing when Android loses the report of that frame. The time then comes
  from the frame commit callback.
- Below API 30 the refresh rate cost a Binder call on every frame. It is now read again only when the
  display changes.

## [0.21.0] - 2026-12-11

### Changed

- `MetricValue.current`, `average` and `peak` are now `currentMs`, `averageMs` and `peakMs`, naming
  their unit like the other timings.
- The rolling window starts over with each screen, so the diagnosis and the jank events of a screen no
  longer count the frames of the one before it. A jank burst takes late frames worth 5% of the full
  window, so a single late frame on a fresh screen is not one.

### Fixed

- A frozen frame or a jank burst right before the screen, the mark or the context changes is reported
  under the ones it happened in. It used to wait for the next sample and take the new names.
- `FrameHud.incidents()` and an export show an incident that is still filling without cutting it
  short: the frames after the read stay in it.
- Reading statistics while `metricsThreadName` changes no longer answers as if nothing was collecting.
- Artifacts of different versions no longer end up in one build. Each one now constrains the others
  to its own version, so adding a newer `framehud-qa` next to `framehud` raises both instead of
  crashing with `NoSuchMethodError`.

## [0.20.0] - 2026-10-10

### Added

- `ProcessExit.mainThreadStack`: for an ANR, the main thread's frames from the trace the system
  dumped, top first, with the lock it waited on.
- `CountCompositions` in `framehud-compose`, a counter that goes up each time the composable calling
  it recomposes.
- A `HISTORY` adb command. It answers with the path of `history.json` after filling in how the
  earlier runs ended, or says why there is none.

### Changed

- `JankCause.Gc.timeShare` (0..1) is now `timePercent` (0..100), like every other share in the API.
  The export schema is 8 for the renamed key and for interval budgets that are no longer whole.
- What FrameHUD hands you has no public constructor or `copy` any more: `IntervalStats`, the
  `FrameHudEvent`, `JankCause` and `ConfidenceIssue` subtypes, `MeasurementConfidence`,
  `BaselineComparison.Compared` and `OtherEnvironment`, and `SessionExport`. They can now gain fields
  without breaking binary compatibility. A test that builds one uses its `of` factory under
  `@OptIn(InternalFrameHudApi::class)`. `IntervalStats()` as a placeholder becomes
  `IntervalStats.EMPTY`.
- Frame budgets are `Float` milliseconds everywhere: `FrameHudConfig.frameBudgetsMs`,
  `IntervalReport.frameBudgetMs`, `BaselineEntry.frameBudgetMs` and the `frameBudgetMs` parameter of
  `BaselineEntry.of`. An interval reports the mean of the budgets that judged it, 16.7 ms on a 60 Hz
  display rather than 17. Budgets that round to the same millisecond still count as the same, so
  saved baselines keep matching. `baseline.json` moves to schema 3 and `history.json` to schema 2;
  both still read the files earlier versions wrote.
- `FrameWindowStats.history` is now `frames`, as in `Incident`.
- `FrameHistory.deadlineMsAt` is now `budgetMsAt`. It always held the budget that judged each frame,
  which is the display deadline only when no `frameBudgetsMs` entry applies. The export's frames
  carry `budgetMs` instead of `deadlineMs`.
- `MeasuredMetric` is now `IntervalFigure`: the figures of `IntervalStats` a confidence issue taints.

### Fixed

- The README did not say that a release build using `framehud-compose` needs `framehud-noop`.

## [0.19.0] - 2026-10-09

### Added

- Screens are named after the visible fragment: the last fragment in the primary navigation
  fragment chain, which is the destination `NavHostFragment` shows. Single-activity apps on
  Navigation now get one screen per destination. Turn it off with
  `FrameHudConfig.nameScreensByFragment`. `androidx.fragment` is not added as a dependency.
- `framehud-compose` with `MarkWhileScrolling`, which sets a mark while a list is scrolling and
  clears it when the scroll stops. Requires Compose 1.7 or later.
- `RecordedRun.exit` on API 30+: how the run's process ended (ANR, crash, low memory, ...) and which
  screen and mark were active at the time. Needs `keptRuns > 0`. FrameHUD uses
  `setProcessStateSummary` for this, so it replaces any summary the app sets itself.

### Changed

- Apps that show fragments now report the fragment instead of the activity as the screen.
  Baselines, `frameBudgetsMs` entries and other screen names keyed by the activity no longer match,
  so save a new baseline after updating. A mark now ends when the fragment changes, as it does on
  any screen change.
- `history()` may rewrite `history.json` to store the exits it finds.

### Fixed

- The docs put recomposition under `layout`. It is reported under `anim`, and most Compose measure
  and layout time under `draw`.

## [0.18.1] - 2026-09-11

### Added

- A `Freeze` load switch in the sample, holding the main thread 900 ms at a time so a frozen frame
  and the stack sampled behind it can be seen without writing the stall yourself.

### Changed

- Dragging the panel asks the window manager to move its window once per frame instead of once per
  pointer event. A finger that travels across twenty touch events now costs one window relayout
  rather than twenty, each of which was a Binder round-trip into `system_server` on the main thread.

## [0.18.0] - 2026-09-09

### Changed

- A tap on the panel steps through how much it shows: every row, the frame rows on their own, and
  one line. The collapse arrow is gone, and the screens view moved from a tap on the header to a
  `▤` button beside the reset one.
- The frame rows on their own leave out the render and GPU stages, `over` and `pipe`. What stays is
  what the app drives, and when one of the stages left out is what went wrong, the verdict on the
  first line still names it.
- Dragging the panel moves its window instead of stretching the window over the screen and shifting
  the panel inside it. Two sources of one position disagreed for a frame whenever the readings
  changed mid-drag, which showed as the panel blinking or jumping towards the corner, and the
  full-screen window dimmed the status bar and left a black band above the navigation buttons.

### Fixed

- The one-line panel reserves room for the phase it blames, so it stops widening and narrowing as
  the verdict comes and goes.

## [0.17.0] - 2026-08-31

### Added

- `OnInconclusive.SKIP`, which reports a test as skipped instead of failing it when a confidence
  issue taints a checked figure. A busy CI device drops frame reports or holds a listener up often
  enough that `FAIL` turns noise into red builds, while `WARN` lets a real regression through as a
  pass; a skipped run says the machine could not measure it and blocks nothing.

## [0.16.1] - 2026-08-31

### Fixed

- Renaming the screen and then reporting it usable could name the screen that just ended.
  `FrameHud.screen` restarts the measurement on the main thread the moment it is set, while the
  name came from the metrics thread, which learns about the rename from a task queued behind the
  frame reports already waiting there. A report from that queue ended the new screen's measurement
  under the old name. The event now carries the name the measurement started under. Below API 26
  the platform timestamps no frame, so a frame displayed before the report cannot be told from the
  one that ends the measurement, and the mismatch showed up there on almost every rename.

## [0.16.0] - 2026-08-29

### Added

- `framehud-qa`, the artifact that answers the adb commands. A QA pass can now measure a
  release-signed build, the one R8 has been through.

### Changed

- The adb commands left `framehud-metrics`. A build that takes `framehud-metrics` alone and drives
  FrameHUD over adb adds `framehud-qa` next to it; a build on `framehud` needs no change, because it
  depends on the new artifact. `framehud-metrics` on its own now declares no exported component.
- The receiver no longer refuses a build without `android:debuggable`, which is what lets a
  release-signed QA flavour answer. It is exported, as the shell cannot reach it otherwise, and now
  requires the sender to hold `android.permission.DUMP`: the shell has it, an app a user installs
  cannot be granted it. Before, an exported receiver on a debuggable build took any sender.

## [0.15.0] - 2026-08-29

### Added

- Runs that survive a restart. `FrameHudConfig.keptRuns` says how many to keep, and FrameHUD writes
  each one to `framehud/history.json`, next to the exports. `FrameHud.history()` answers them newest
  first, without the run in progress. A run is written whenever the app leaves the foreground, and
  rewrites its own record rather than adding one.

### Changed

- A reading FrameHUD produces carries no public constructor and no `copy`: `PerformanceMetrics`,
  `FramePhases`, `FrameWindowStats`, `PhaseAverages`, `MetricValue`, `DisplayInfo`, `MemoryStats`,
  `ProcessStats`, `ThermalStats`, `CounterReading`, `Incident`, `IncidentWindow`, `MainThreadBlock`,
  `SampledCall`, `JankDiagnosis`, `IntervalReport`, `IntervalComparison`, `MetricDelta`, `PhaseDelta`
  and `UncomparedMetric`. Each can now gain a figure without breaking code compiled against an
  earlier version. Where a test or a preview built one, use `EMPTY`, or opt into
  `InternalFrameHudApi` and call `of`. What the API asks you to build is untouched: the config, a
  baseline, thresholds, an interval id, an event, and `IntervalStats`. The guide's Versioning
  section says what 1.0 promises.

### Fixed

- A read that failed no longer costs you the baseline. It used to look like a device with no
  baseline yet, so `saveBaseline()` replaced averages built over dozens of runs. It now throws and
  leaves the file alone, both when it cannot read the file and when the file names a schema this
  build does not read.
- A baseline that outgrew the size it is read back at read as empty. The intervals with the fewest
  runs behind them now go first, the way the run history drops its oldest.
- A write that never reached the disk reported success. The baseline and the history go to a
  temporary file, synced and moved into place; a failure at any of the three throws and leaves what
  was there.

## [0.14.0] - 2026-08-27

### Added

- `FrameHudResetRule`, a JUnit rule in `framehud-instrumentation` that returns `FrameHud` to its
  unmeasured state before and after each test. `FrameHud.reset()` clears the metrics but keeps the
  screen, mark, context and baseline override a test set, and those outlive the test that set them,
  so a suite had to clear them by hand, on the main thread, in every class that touched them.

### Changed

- `framehud-api` no longer exports the Compose BOM. It pinned a version of every Compose artifact
  for anyone depending on FrameHUD, release builds on `framehud-noop` included, while being there
  for one annotations-only artifact. That artifact now carries a version of its own, and an app
  resolves Compose the way it did before FrameHUD was added.
- Collecting a frame allocates less. The deadline and the refresh rate reached the aggregator boxed,
  a `DisplayInfo` was built for every frame including frames from windows that are not measured,
  walking the frame phases allocated an iterator up to six times a frame, and on a display faster
  than 120 Hz every frame boxed its refresh rate again for each interval it counted towards. The
  numbers the collection reports are unchanged.
- The metrics thread runs at background priority, as the polling threads already did. It handles the
  per-frame callback, so under CPU pressure, which is when jank happens, it yields to the app's
  threads instead of competing with them.
- Thermal status and battery are read once a second rather than on every metrics tick. Both are
  Binder calls into `system_server` for values that change far more slowly than a tick.
- The main thread watchdog takes stacks further apart the longer a block lasts, from 100 ms up to
  800 ms. Every stack suspends the main thread at a safepoint, so a two-second block used to pay for
  around seventeen suspensions on top of the block itself. A block is identified by the frame drawn
  before it, so a thread that drew and stalled again between two stacks starts a new block instead
  of extending the one before it.
- Dragging the panel lays its window out twice per gesture instead of once per frame. Every move
  went through `WindowManager.updateViewLayout`, which relayouts the window and redraws the panel on
  the main thread of the app being measured. The window covers the screen while you drag, so a
  second finger lands on the panel and not on the app under it.
- The panel follows the finger by where it is on screen, not by offsets measured inside a window
  that was moving under it. It stops at the edge of the area that window is laid out in, which the
  system bars keep short of the edge of the display.
- The collapsed panel keeps one width while its readings change. The numbers and the phase it names
  used to grow and shrink the line, and every change laid the window out again and moved the panel's
  left edge.

## [0.13.1] - 2026-08-22

### Changed

- The usable frame documentation now says that below API 26 no report made through
  `FullyDrawnReporter` reaches FrameHUD, where a launch measures through a `FrameHud.reportUsable()`
  call or a direct `reportFullyDrawn()`.

## [0.13.0] - 2026-08-22

### Fixed

- A session export counted the Perfetto asks against whatever trigger the config named when the
  report was written. Switching the trigger off after an incident hid the ask entirely, switching
  to another name credited that name with asks made to the one before it, and switching back
  started the first one over. Every trigger now keeps its own count, a report names the one asked
  last, and a trigger switched off still says what it retained.
- Asking a different Perfetto trigger no longer waits out the five seconds of the one before it.
  They are different traces, and the second one heard nothing.
- The panel and the measurements disagreed about what an emulator is, each recognising devices the
  other did not. A run on Cuttlefish, Genymotion or a Compute Engine image had its GPU readings
  dimmed in the panel while the session report, the baseline and the jank gate took the run for a
  device measurement. Both now answer from one list, which recognises every emulator either of them
  did.

## [0.12.0] - 2026-08-22

### Added

- A Perfetto flight recorder. `FrameHudConfig.perfettoTrigger` names a trigger, and every incident
  activates it, so a trace already recording into a ring buffer keeps the seconds around the jank
  rather than the whole run. QA starts and configures that trace over adb; FrameHUD runs
  `/system/bin/trigger_perfetto`, which any app may do, and neither starts, configures nor reads the
  trace itself. An app asks at a moment of its own with `FrameHud.retainTrace()`, and a script asks
  with `adb shell am broadcast -a com.timkrest.framehud.RETAIN <package>`. Asking again within five
  seconds changes nothing, so a burst of incidents costs one ask rather than one per frame. Where
  the binary is missing the failure arrives once as a `FrameHudEvent.InternalFailure`. The sample
  switches it on from its Session tab.

### Changed

- The export schema is 7: a `perfetto` object names the trigger the run asked for and counts the
  asks, so a run that had nothing to retain reads apart from one that was never wired up.

### Fixed

- Hiding FrameHUD and showing it again could leave the main thread watchdog off, so every incident
  on the screen that followed carried no stack. The watchdog is started and stopped where a window
  binds, on the main thread, but it was retired on the metrics thread, and the retirement could land
  after the next screen had already started it.

## [0.11.0] - 2026-08-22

### Added

- `FrameHudEvent.UsableFrame` reports when the app itself says the screen is ready, so a quickly
  drawn skeleton no longer counts as a ready screen. The measurement ends at the end of the next
  displayed frame. On the first screen of a `ComponentActivity` created while FrameHud collects,
  the `FullyDrawnReporter` reports on its own, so the `ReportDrawnWhen` already in place for
  Macrobenchmark is enough. Every other screen calls the new `FrameHud.reportUsable()`.
- `FrameHud.measureWindow` and `FrameHud.forgetWindow` measure a window FrameHUD cannot find on its
  own — a dialog, a popup, a `Presentation` on a second display — as a screen of its own, next to
  the activity in focus. Its frames count towards the session and towards that screen, so it reaches
  `screens()`, both reports and the baseline comparison; the live readings, marks and events stay
  with the activity the panel draws over.
- `FrameHud.processStats`, a `StateFlow<ProcessStats>` sampled every few seconds while a screen
  draws: CPU as a share of one core, PSS, thread count and open file descriptors, each with its peak
  since the last reset. The panel reads two rows from it, the session report writes it out, and
  every incident keeps the reading it was drawn under, so steady growth shows up next to the frames
  it eventually costs. Sampling runs on its own `framehud-process` thread, because reading PSS is
  slow enough on an older device to hold up frame collection.
- `FrameHud.screens()` answers with what the run measured per screen, worst first: most frozen
  frames, then most jank, then the slowest p95, with a sample too short to judge a p95 last. The
  panel shows the first eight of the same list when its header is tapped, and the HTML report has it
  as a `Screens` section. `IntervalId.name` reads the screen or mark an interval covers without
  matching on the type.
- `FrameHud.incidents()` answers with what each jank burst and frozen frame was drawn around: the
  frames on either side of the trigger, the stats those frames add up to, and the memory, thermal
  and process readings of that moment. Occurrences that blame the same thing on the same screen
  under the same mark and context are one `Incident` that counts them and keeps the worst
  `IncidentWindow`, so a report says layout jank happened seven times instead of showing seven
  copies of it.
  `FrameHudEvent.IncidentTrigger` names the events a window opens on. Both reports carry the
  incidents, worst case first, and the HTML report marks the trigger on each window's chart.
- `FrameHudEvent.InternalFailure` reports a failure FrameHUD caught in itself, with the call it
  failed in and the error, so an app can forward it to its own reporting instead of reading logcat.
  It arrives once per call until `reset`, and the stack reaches logcat every time it happens. A call
  that fails against a different version of a library the app ships is caught the same way, where it
  used to take the app down. What a listener of yours throws stays that listener's failure in the
  log, and never arrives as a failure of FrameHUD's.
- An incident keeps the stack of a main thread that was stuck within two seconds of the trigger. A
  main thread that goes 300 ms without handling a frame is sampled from a background thread every
  100 ms until it draws again, and `IncidentWindow.mainThreadBlock` says how long it was held, how
  many stacks were taken, and the calls those samples caught it in most often as `SampledCall`
  entries. The JSON has it as `mainThreadBlock`, and the HTML report lists it under the incident's
  chart.
- `FrameHud.counter` answers a `FrameHudCounter` that keeps a number the frame pipeline knows
  nothing about next to the frame data: an image decode queue, cache misses, items in flight. `set`
  replaces the value and `add` moves it, both from any thread, and the value is read on FrameHUD's
  own tick while every write raises the peak. The panel gets a row per counter and counts the rest
  past four, a system trace gets a `framehud:counter:<name>` track, the session report lists them
  all, and every incident keeps what they read when it fired. `FrameHud.counters` is the same list
  of `CounterReading` as a `StateFlow`, and sixteen names are tracked before the rest are dropped.
- `FrameHudConfig.frameBudgetsMs` gives a screen, a mark or the session a frame budget of its own,
  in place of the deadline the display hands out, so a scroll that has to hold 120 Hz no longer
  shares a threshold with a debug screen that never will. A budget covers everything its interval
  holds, and an entry deeper in wins: a screen follows the session, a mark follows its screen. Jank
  percent, lost time, the longest jank streak, the incidents an interval opens and the baseline it
  is compared against all follow the budget that judged its frames; `IntervalReport.frameBudgetMs`
  says which one that was, and the HTML report has it as a `Budget` column. The panel follows
  whichever budget is in force.
- `FrameWindowStats.frameBudgetMs` is the budget the rolling window was judged by. The panel reads
  it in place of `DisplayInfo.frameBudgetMs`, which stays what the display asked for.
- `FrameHud.diagnosis`, a `StateFlow<JankDiagnosis>` that says what the rolling window is bound by
  and what it blames. Reading it no longer means collecting four flows and calling `JankDiagnosis.of`
  yourself, which is why that factory is now internal. It reads healthy while no screen draws, and
  freezes with the other readings.
- `FrameHud.intervals()` answers with what the run measured per interval: the session, every screen
  and every mark, each with the frame budget that judged it, including the ones that drew no frame.
  `IntervalReport` was public and `Baseline.updatedWith` and `Baseline.compare` took it, but nothing
  handed one out, so a baseline of your own could only be built for the session and only without a
  budget.
- `FramePhases.get(FramePhase)` reads one phase of the last frames, the way `PhaseAverages.get`
  already read one phase of an interval.
- `BaselineEntry.of` takes the number of runs the stats already average.

### Changed

- A screen name and a mark name now follow the rule a counter name does: not blank, no longer than
  110 characters, and carrying no `|` or control character. A trace cuts a longer name down to one
  another name could share, and the rest end its record or split it, so two screens would have
  landed on one section. FrameHUD refuses such a name where the app sets it; over adb the command
  answers `failed:` and leaves the name alone.
- The export schema is 6: a `process` object holds the process health of the run and of each
  incident, and an `incidents` array holds the trigger with its diagnosis, how often the
  case happened, and the `worst` window with its stats, frames and readings. The `window` object
  carries the `frameBudgetMs` its numbers were judged by, and a `counters` array carries what the
  app kept, on the session and on each incident window alike. Each incident window also carries a
  `mainThreadBlock` object with the calls the main thread was sampled in.
- `framehud-metrics` depends on `androidx.activity`, which it reads the `FullyDrawnReporter` from.
- `SessionStats` is now `IntervalStats`, and the type that names it and carries its frame budget is
  now `IntervalReport`. Both types describe a session, a screen or a mark; only the old names said
  otherwise.
- Reading a session suspends instead of blocking. `awaitSessionStats`, `exportSession`,
  `saveBaseline` and `awaitBaselineComparison` are now `sessionStats()`, `exportSession()`,
  `saveBaseline()` and `compareWithBaseline()`, and none of them takes a timeout: wrap the call in
  `withTimeout` when a run must not wait. The export and the baseline write run on `Dispatchers.IO`
  on their own, so an app no longer has to move them off the main thread by hand. In a test without a
  coroutine, `runBlocking` does what the blocking calls did.
- `null` now says one thing per call. `sessionStats()` always answers, with `IntervalStats.EMPTY`
  when nothing was collected; `exportSession()` returns null when nothing was collecting;
  `saveBaseline()` returns null when the session recorded no frame; and a call that finds FrameHud
  uninstalled throws instead of logging and answering null.
- `compareWithBaseline()` never returns null: a device with no baseline yet is
  `BaselineComparison.NoBaseline`. The JSON export writes the same `"baseline": null` it always did.
- `IntervalComparison.interval` is now `id`, the name `IntervalReport` already uses.
- `BaselineEntry` no longer copies. Its `copy` carried the internal record of which runs measured a
  figure cleanly, so a changed number kept the trust of the number it replaced. Build an entry with
  `BaselineEntry.of`, which now takes `runs`.
- The sample now shows what this release added. Three tabs cover one run: a load screen that judges
  frames by a budget, marks its scrolls, names every screen it shows and keeps two counters of its
  own; a readouts screen that reads every flow FrameHUD exposes without the panel; and a session
  screen with the intervals and their budgets, the screens worst first, the incidents, the baseline,
  freezing, toggling collection, the report and a dialog window handed over to be measured. The
  device tests that check how a screen gets named now launch an activity of their own, so the sample
  is free to name its screens the way an app does.

## [0.10.0] - 2026-08-17

### Added

- Baselines. A run compares itself with what earlier runs measured on the same device and Android
  version, and does it per session, per screen and per mark. The baseline is a
  file: `adb shell am broadcast -a com.timkrest.framehud.BASELINE <package>` averages the session
  into `framehud/baseline.json` next to the exports, and pushing that file back before the next run
  makes both reports carry the delta and name the phase that grew the most. A baseline recorded on
  another device is not compared, and the report says where it came from. A figure a confidence
  issue taints neither enters the baseline nor compares against it, and every delta says how many
  runs stand behind it. Jank percent and lost time follow the frame budget that judged them: on a
  display that switches refresh rates they move and compare only between runs under the same budget,
  and three runs in a row under a new one restart them from the latest. Saving twice without a reset
  in between leaves the file alone, so a repeated command cannot weigh one run twice. In code the
  same runs through `FrameHud.baselineOverride`, `FrameHud.saveBaseline` and
  `FrameHud.awaitBaselineComparison`. A baseline of your own is built from `BaselineEntry.of` and
  `BaselineEnvironment.current()`.
- `BaselineMetric` names what a baseline compares: `P95_MS`, `LOST_TIME_MS_PER_FRAME`,
  `FROZEN_PERCENT` and the rest. Each is per frame or a share of frames, unlike `MeasuredMetric`,
  which keeps naming what a confidence issue taints and holds lost time as a total and frozen frames
  as a count. `BaselineThresholds.metrics` takes the new type, so a metric no baseline can hold no
  longer compiles.
- `JankThresholds.baseline` fails a test on growth over the baseline instead of over a fixed
  number, and `JankThresholds.baselineOnly()` leaves nothing but that comparison.
  `BaselineThresholds` checks p95, jank percent and lost time by default and allows 10%. Growth
  under half a millisecond or half a percentage point is noise, and for lost time, which counts per
  frame, the line is a tenth of a millisecond. With no baseline yet the check logs and passes, and a
  baseline from another device is inconclusive. A chosen metric the comparison had to leave out is
  inconclusive as well, and the message says whether this run measured it with a confidence issue or
  the two runs were judged under different frame budgets.
- The JSON export carries an `intervals` array with the stats of every screen and mark the session
  collected, and a `baseline` object with the deltas and with the metrics it could not compare. The
  session keeps its own object and now names the frame budget it was judged against. Schema 5.
- `FramePhase` names one pipeline phase, and `PhaseAverages` reads by it.

### Changed

- `JankThresholds` takes a fifth parameter. Kotlin code keeps compiling, but the four-argument
  constructor is gone from the binary, so test code compiled against 0.9 needs a rebuild. It also
  refuses NaN and negative limits at construction; before, they silently turned the check off.

### Fixed

- Stopping collection left the metrics engine frozen while the panel showed it running, and two
  threads toggling the freeze could disagree about which state won.

## [0.9.0] - 2026-08-15

### Added

- `SessionStats.lostTimeMs` sums how far the late frames ran past their deadline. Jank percent
  counts an 18 ms frame and a 300 ms frame as one bad frame each; lost time keeps the difference.
  The panel adds a line for it once it is above zero, both reports carry it per session and per
  screen, and a refresh-rate change taints it the same way it taints jank percent.
- `JankThresholds.maxLostTimeMs` fails a test once a screen loses more than the given time. It is
  infinite by default, so nothing changes until you set it.
- The HTML report shows the phase breakdown the panel shows, inside the frame window and next to its
  chart, and names the stage the frames were bound by. Until now the phases reached the JSON only,
  so a shared report said a screen was slow without saying where the time went.
- The HTML report lists a confidence issue the current screen has and the session does not, so a
  short screen no longer looks as trustworthy as the session around it.
- `SessionStats.phases` breaks a session, a screen or a mark down by pipeline phase, as
  `PhaseAverages`. Until now phases were only ever measured over the last
  `metricsSampleWindowFrames` frames, so a report could say a screen was slow without saying where
  its time went. Events carry them, both reports carry them, and the HTML report has a section
  comparing the session against the screen.

### Changed

- The export schema is 4: `session` and `screen` stats carry `lostTimeMs` and their own `phases`
  block, and the window's `phases` moved into `window`, since both describe the same last
  `metricsSampleWindowFrames` frames and not the session. `bottleneckStage` sits alongside them. A
  phase peak spans the whole session, not that window, so `peakMs` is now `peakSinceResetMs`.
- `FramePhases.gpu` and `PhaseAverages.gpu` are null until the driver reports GPU time, and
  `isGpuAvailable` is gone from both. A zero read as a real measurement before; now there is nothing
  to read. In the export, both `gpuMs` and the window's `gpu` are `null` on a device that never
  reported GPU time, and the `isGpuAvailable` field is gone.
- `FramePhases.other` and `PhaseAverages.other` are now `unattributed`.
- `FrameHudEvent.MarkEnded` takes `screen` before `mark`, the order the other events already use.
  Named construction is unaffected; positional construction silently swapped the two, since both
  are strings.
- `ScreenEnded`/`MarkEnded` summaries name lost time between jank percent and p95.
- `MemoryStats.gcCount` and `gcTimeMs` now count only while a screen is on top, matching the
  interval `SessionStats.durationMs` already measured.
- The `SessionStats` data class gained `lostTimeMs` after `jankPercent` and `phases` before
  `confidence`. Named construction and `copy` are unaffected; positional construction and code
  compiled against 0.8.0 need updating.

### Fixed

- An export taken after the app left the foreground named no screen while still reporting that
  screen's numbers. The last screen measured keeps its name until the next one binds.
- A screen named through `FrameHud.screen` stayed the active screen after its window was gone, so an
  event raised from the background carried it while a screen named after its activity carried
  nothing. Neither does now; `FrameHud.screen` still holds the name for the next window, as
  documented.
- Changing `metricsSampleWindowFrames` reset every peak, though a peak counts since the last
  `reset()` and not since the window it outlives. The window resizes now instead of being replaced.
- `MemoryStats.gcCount` and `gcTimeMs` counted collections the app ran in the background, while
  `SessionStats.durationMs` skips that time. `JankCause.Gc.timeShare` divides one by the other, so
  after a long background spell any jank was blamed on GC and the share could read above the 0..1 it
  documents. Both now cover the same interval.
- Enabling FrameHUD while the app sat in the background recorded a heap peak with no screen to
  attribute it to, because starting sampled the monitors before any window was bound. Monitors are
  now read only while a screen is on top, so `adb shell am broadcast … ENABLE` from the background
  no longer plants a peak.
- `ThermalStats.headroom` said values closer to `1.0` mean harder throttling. `1.0` is where severe
  throttling begins and anything above it is past that point; lighter throttling starts below it.
- `SessionStats` said its aggregates run since the last reset, which holds for a session and not for
  the screen and mark stats carried by `ScreenEnded` and `MarkEnded`.
- The panel put the pipeline row (`pipe:cpu`, `pipe:gpu`) one character past the label column, and
  any timing of a second or more past the value column, so the row a stall produced was the one that
  stopped lining up. Labels have room now, and a timing that does not fit drops its decimal.
- A broadcast from another app could crash a debuggable build: reading the extras of `SCREEN`,
  `MARK` or `CONTEXT` unpacks the whole bundle, and a bundle naming a class the app cannot load
  throws on the main thread. Extras that cannot be read are now logged and ignored.
- Two exports taken in the same millisecond wrote to the same two files, so the first caller was
  handed a path holding the second caller's report. Each export claims its own name.
- `JankThresholds.maxFrozenFrames` set to `Int.MAX_VALUE` still let a confidence issue on frozen
  frames make a run inconclusive, though the class documents a threshold no run can reach as off.
- `FrameHud.mark` accepted a blank name where `screen` and `context` reject one.
- A system overlay opened on the default display even when the app was running on another one, so
  the panel could sit on a screen nobody was looking at.

## [0.8.0] - 2026-08-15

### Added

- `SessionStats.confidence` lists what got in the way while the stats collected: dropped
  `FrameMetrics` reports, a slow event listener, thermal throttling, power save or low battery, a
  refresh-rate change, an emulator, a short sample. Each issue names the figures it taints.
  Exported reports carry the issues, and `ScreenEnded`/`MarkEnded` summaries end with
  `(suspect measurement)`.
- The jank gate has a third result. A checked threshold whose figure a confidence issue taints is
  inconclusive instead of passed or failed, and the message names both the figure and the issue.
  `OnInconclusive.FAIL` is the default and fails the test; `OnInconclusive.WARN` logs the message
  and passes. `assertNoJank` and `DetectJankAfterTestSuccess` take the new parameter.

### Changed

- The export schema is 2: `session` and `screen` stats carry a `confidence` block with the issues
  and the figures they affect.
- The `SessionStats` data class gained a `confidence` constructor parameter with a default, so
  sources compile as they are, but code compiled against 0.7.0 that constructs or `copy`-ies it
  needs a recompile.
- `assertNoJank` and the `DetectJankAfterTestSuccess` constructor gained an `onInconclusive`
  parameter with a default. Sources compile as they are and Java keeps the shorter overloads, but a
  test binary compiled against 0.7.0 needs a recompile.
- A gate run with fewer than 60 frames is inconclusive for jank percent and fails under the strict
  default. Render longer, or pass `OnInconclusive.WARN`.

### Removed

- `JankThresholds.maxDroppedReports`. Dropped reports now make the gate inconclusive; the strict
  default still fails CI. Delete the argument.

## [0.7.0] - 2026-08-13

### Added

- `FrameHud.screen` names the current screen with a route pattern like `product/{id}` instead of
  the activity class. A new name closes the stats of the previous screen and starts the next while
  the window stays bound, so a single-activity app is no longer one screen for the whole session.
- `FrameHud.context` keeps `key=value` measurement context — a UI variant, an action, a test
  scenario. Every `FrameHudEvent` carries the pairs set at the moment it fired.
- `FrameHud.exportSession` writes the session as JSON and a self-contained HTML report — stats, the
  frame window, the worst frames with wall-clock timestamps, context, device, API level, app
  version, refresh rate and measurement state — into `framehud/` under the app's external files
  directory. `FrameHud.shareSession` opens the system share sheet with both files. Nothing is
  uploaded anywhere.
- Broadcast commands `com.timkrest.framehud.ENABLE`, `DISABLE`, `RESET`, `SCREEN`, `MARK`,
  `CONTEXT` and `EXPORT` drive a debuggable build over `adb shell am broadcast`; `EXPORT` answers
  with the report's path. Builds that are not debuggable ignore them, and `framehud-noop` registers
  no receiver.
- A recorded system trace gains `framehud:screen:<name>` and `framehud:mark:<name>` sections, a
  `framehud:jank_burst` section, and `framehud.*` counters for jank percent, p95, frozen frames and
  heap use.

### Changed

- The `FrameHudEvent` data classes gained a `context` constructor parameter with a default, so
  sources compile as they are, but code compiled against 0.6.0 that constructs or `copy`-ies events
  needs a recompile.
- `FrameHudEvent.ScreenEnded` also fires when a screen is renamed through `FrameHud.screen`, not
  only when it pauses, is replaced or collection stops.
- `framehud-metrics` depends on `androidx.core` and `androidx.tracing` and declares a
  `FileProvider` limited to its own `framehud/` export directory.

## [0.6.0] - 2026-08-12

### Added

- `com.timkrest:framehud-metrics` collects without the panel: the same `FrameHud` API, the same
  events and session stats, no window and no `SYSTEM_ALERT_WINDOW` in the merged manifest.
- `FrameHudEvent.FirstFrame` reports how long each Activity instance took from before `onCreate` to
  its first displayed frame, on API 29 and newer. First draws remain excluded from jank and
  percentile statistics.

### Changed

- `FrameHud` ships in `framehud-metrics` now, and `framehud` holds the panel alone. Its package and
  all of its declared members are unchanged, and `framehud` depends on `framehud-metrics`, so
  `debugImplementation("com.timkrest:framehud:x.y.z")` needs no edit and code built against 0.5.0
  keeps finding the class. Only a build that takes the AAR without its transitive dependencies has
  to name `com.timkrest:framehud-metrics` itself.
- The collector is built without the Compose compiler, so `FrameHud` lost the `$stable` field that
  compiler generated. It was never a declared member, and `framehud-noop` never had one.
- `framehud-instrumentation` now depends on `framehud-metrics` instead of `framehud`, so a test APK
  that only asserts jank no longer pulls in Compose and `SYSTEM_ALERT_WINDOW`.
- A frozen panel stays frozen when the app goes to the background in `APP_WINDOW` mode. It already
  did with a system overlay.

### Fixed

- Collection no longer waits for the panel window. A window the platform refused to add left the
  session without frames for as long as it kept refusing.

## [0.5.0] - 2026-08-09

### Added

- `FrameHud.mark` attributes frames to an interaction instead of to whichever activity has focus.
  The header names it in place of the timing, every event carries it, and clearing it reports a
  `FrameHudEvent.MarkEnded` covering that stretch alone. Leaving the screen clears it.
- `JankThresholds.maxDroppedReports` — dropped `FrameMetrics` reports fail the gate. They
  undersample every other figure it checks, so a lossy run could pass on numbers nobody collected.
  Defaults to zero.

### Changed

- `FrameHud.vsyncRate` is now `choreographerTicksPerSecond`, and the matching
  `JankDiagnosis.of` parameter follows it. The old name looked like the display refresh rate; this
  value is the number of Choreographer ticks the main thread handled per second.
- `FrameHudEvent` gained `mark`, and `JankBurst`, `FrozenFrames` and `ThermalChanged` take it in the
  constructor. Only the library emits them, so this shows up in your code only if you build events
  by hand in tests.
- `FrameHudConfig.metricsSampleWindowSize` is now `metricsSampleWindowFrames`, with the default
  constant renamed to match. The unit belongs in the name, as it already is one line below.
- `JankCause.Stage.avgMs` is now `averageMs`, spelled like `MetricValue.average`.
- `FrameHud` carries `@MainThread`, `@AnyThread` and `@WorkerThread`, so lint reports a call made from
  the wrong thread instead of leaving it to the runtime check. `framehud-noop` mirrors them.
- `FrameHistory` carries the deadline each frame had beside its duration, so `get(index)` gave way
  to `totalMsAt(index)` and `deadlineMsAt(index)`. A frame can now be judged against the deadline it
  actually had rather than against the one in force at the time of reading.
- `FrameHudConfig` rejects a window of no frames, a negative throttle and a fallback refresh rate
  that is not finite and positive, instead of quietly clamping them once the collector got that far.
  The artifact is `debugImplementation` only, so the throw lands in the build that wrote the value.

### Fixed

- The refresh rate was read off the view hierarchy from the metrics thread every frame. `View.getDisplay`
  is UI-thread only; the `Display` is now taken when the window is bound and read from there.
- Events raised after leaving a screen still carried its name instead of null.
- The `over` row stayed green until a frame lost a whole extra budget. It was coloured as a frame
  time rather than as the overrun it holds.
- The panel could land off-screen after a rotation, with no way to drag it back. Its position was
  clamped to the display only while dragging, never when the display changed underneath it.
- The collapsed sparkline covered half a second where the figures printed beside it covered the whole
  window. It dropped the frames it had no room for; now each bar keeps the worst frame of its slice,
  so both span the same window and a spike survives however narrow the chart is.
- One slow frame flattened the sparkline for as long as it stayed in the window, and moved the budget
  line with it. The scale now climbs in doublings of the budget and stops at sixteen.
- Sparkline bars stretched to fill the width and narrowed as the window filled. They now keep a slot
  width and fill from the right.

## [0.4.0] - 2026-08-02

### Added

- `SessionStats.FROZEN_FRAME_MS` — the threshold Play Vitals counts as a frozen frame, so a caller
  reading `frozenFrames` can name the same number the library uses.

### Fixed

- Dragging the panel slowly moved it nowhere. Each pointer event was rounded to whole pixels on its
  own, so on a high-polling-rate screen every step rounded to zero and the fraction was lost.

## [0.3.0] - 2026-08-01

### Changed

- The Maven coordinates are `com.timkrest` and the packages are `com.timkrest.framehud`, replacing
  `io.github.timkrest` in both. Update the dependency lines and the imports; a manifest override that
  names the installer takes `com.timkrest.framehud.FrameHudInstaller`. 0.1.0 and 0.2.0 stay published
  under the old coordinates and are not republished under the new ones.
- `framehud-noop` left the documented install. `debugImplementation` already keeps the artifact, its
  provider and the `SYSTEM_ALERT_WINDOW` it declares out of a release build, so the no-op is needed
  only where app code references `FrameHud` outside `src/debug`.

### Fixed

- Split-screen on Android 10 and up resumes every visible activity, so the panel could measure a
  window other than the one being used. It follows the focused window instead.

## [0.2.0] - 2026-07-31

### Added

- On an emulator the panel shows an `EMU` badge, labels the render-thread and GPU sections `· host`
  and greys their rows out, since they measure the host GPU rather than a device. The verdict picks
  from the phases the app is responsible for instead. Collection and events are unchanged, so jank
  gates in instrumentation tests keep working on CI emulators.

### Changed

- `PerformanceMetrics` is grouped into `phases`, `window`, `session` and `display` instead of 22 flat
  fields. Read `metrics.phases.draw`, `metrics.window.fps`, `metrics.display.frameBudgetMs`.
- `cpu`, `render`, `other`, `bottleneck` and `bottleneckStage` are derived from the phase timings
  rather than stored alongside them, so they can no longer disagree with the phases they sum up.
- `MetricValue.peak` is now nullable: zero could not stand in for "no peak" once `overrun` started
  reporting the headroom of a frame that finished early, which is negative.
- `DEFAULT_REFRESH_RATE_HZ` moved from `PerformanceMetrics` to `DisplayInfo`, and
  `effectiveRefreshRate` is gone — `DisplayInfo.refreshRateHz` is always positive.
- `framehud-api` depends on Compose's stability annotations instead of the whole Compose runtime, so
  a release build on `framehud-noop` no longer drags Compose into an app that does not use it.

### Fixed

- `JankAssertions.assertNoJank()` and `DetectJankAfterTestSuccess` failed with "FrameHud is not
  collecting" in their intended use: the rule asserts after the test body, by which point
  `ActivityScenario` has closed the activity and stopped the panel. Session aggregates now survive
  the panel being torn down, and are cleared by `FrameHud.reset()` as before.
- A screen summary event could be labelled with the next screen when activities swapped faster than
  the metrics thread drained its queue.
- Leaving a screen blocked the main thread until the metrics thread had drained its queue — which
  includes your event listeners. The thread now outlives a single screen and is never waited on from
  `onPause`.
- An unexpected failure while reading frame metrics is logged instead of reaching the platform's
  uncaught handler, which took the whole app down with the overlay.
- A hidden panel kept collecting and recomposing. Its lifecycle now follows its visibility, so
  readings stop while it is off screen.
- Frames longer than the widest histogram bucket landed in no bucket at all, which pulled session
  percentiles up. They are counted in the last one instead.
- The `over` row lost its peak column until a frame missed its deadline, because a peak of zero read
  as "no peak" for a timing that is negative while frames finish early.

## [0.1.0] - 2026-07-30

### Added

- Frame timing panel with per-stage breakdown (input, animation, layout, draw, sync, command issue,
  buffer swap, GPU), rendered in its own window so it stays out of the measured window's metrics.
- Rolling window and session aggregates: jank share, p50/p95/p99, frozen frames, longest jank
  streak, dropped `FrameMetrics` reports.
- Heap, GC and thermal sampling alongside frame metrics.
- Bottleneck detection across the CPU, render and GPU stages, surfaced as a verdict line.
- `framehud-noop`, an API-compatible no-op for release builds.
- Zero-config install: a `ContentProvider` starts the panel in the main process and follows the
  resumed activity. Remove it with `tools:node="remove"` and call `FrameHud.install(application)`
  instead.
- Runtime configuration: assign a copy to `FrameHud.config` and it applies immediately.
- `JankDiagnosis`, which blames jank on thermal throttling, GC pauses, vsync starvation, a late frame
  start or the bottleneck stage, whichever fires first.
- `FrameHudEventListener` with jank burst, frozen frame, thermal change and per-screen summary
  events, each labelled with the activity it came from. `LogcatEventListener` is on by default.
- `framehud-instrumentation`: `DetectJankAfterTestSuccess`, `JankAssertions.assertNoJank()`,
  `JankThresholds` and `@SkipJankDetection` for failing instrumentation tests on jank.
- `FrameHud.awaitSessionStats()`, a blocking snapshot of the session for tests.

[Unreleased]: https://github.com/timkrest/FrameHUD/compare/v0.23.0...HEAD
[0.23.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.23.0
[0.22.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.22.0
[0.21.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.21.0
[0.20.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.20.0
[0.19.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.19.0
[0.18.1]: https://github.com/timkrest/FrameHUD/releases/tag/v0.18.1
[0.18.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.18.0
[0.17.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.17.0
[0.16.1]: https://github.com/timkrest/FrameHUD/releases/tag/v0.16.1
[0.16.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.16.0
[0.15.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.15.0
[0.14.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.14.0
[0.13.1]: https://github.com/timkrest/FrameHUD/releases/tag/v0.13.1
[0.13.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.13.0
[0.12.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.12.0
[0.11.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.11.0
[0.10.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.10.0
[0.9.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.9.0
[0.8.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.8.0
[0.7.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.7.0
[0.6.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.6.0
[0.5.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.5.0
[0.4.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.4.0
[0.3.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.3.0
[0.2.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.2.0
[0.1.0]: https://github.com/timkrest/FrameHUD/releases/tag/v0.1.0
