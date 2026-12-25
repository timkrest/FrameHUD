<div align="center">

# FrameHUD

A debug panel over your running Android app.<br>
It splits every frame into stages and shows which one is slow.

[![Maven Central](https://img.shields.io/maven-central/v/com.timkrest/framehud)](https://central.sonatype.com/artifact/com.timkrest/framehud)
[![Build](https://github.com/timkrest/FrameHUD/actions/workflows/build.yml/badge.svg)](https://github.com/timkrest/FrameHUD/actions/workflows/build.yml)
[![License](https://img.shields.io/badge/license-Apache%202.0-blue)](LICENSE)
[![API 24+](https://img.shields.io/badge/API-24%2B-brightgreen)](https://developer.android.com/tools/releases/platforms)

[English](README.md) · [Русский](README.ru.md)

<img src="docs/panel-demo.gif" alt="The panel over the sample app: a list scrolls, two loads are switched on, and the verdict moves to delay" width="320">

</div>

In the recording a list scrolls, then two heavy loads are switched on. The verdict under the graph
moves to `delay`: the main thread was still busy when the frame was due. The render thread and GPU
rows are dimmed because this is an emulator, where the computer does that work.

## Quick start

```kotlin
dependencies {
    debugImplementation("com.timkrest:framehud:0.23.0")
}
```

Run the app. The panel starts by itself and follows whichever activity has focus.

`debugImplementation` keeps FrameHUD out of release builds. If you call `FrameHud` outside
`src/debug`, or use `framehud-compose`, which calls it for you, the release build still needs the
class to compile and run. `framehud-noop` has the same API with empty bodies:

```kotlin
releaseImplementation("com.timkrest:framehud-noop:0.23.0")
```

## Features

While the app runs:

- Time of every stage: `input`, `anim`, `layout` and `draw` on the main thread, `sync`, `command` and
  `swap` on the render thread, then `gpu`.
- The likely cause of dropped frames: thermal throttling, GC pauses, too few Choreographer ticks or a
  late start.
- Statistics per screen. FrameHUD names a screen after its activity, fragment or Navigation
  destination.
- The panel draws in its own window, so its frames stay out of your numbers.

After a run:

- Every jank burst and frozen frame, saved with the frames around it and the readings of that moment.
  If the main thread was stuck, its stack is saved too.
- How the previous launch ended: an ANR, a crash or memory reclaimed by the system, and on which
  screen. For an ANR you also see where the main thread stood.
- Session reports in JSON and HTML, adb commands for QA, sections and counters in a system trace.

JankStats gives you a callback per frame and leaves the rest to you. The
[comparison](docs/comparison.md) also covers Macrobenchmark, Perfetto and Play Vitals.

## Reading the panel

The header shows how often the main thread ticks, the frame budget and FPS. The verdict under the
graph names the stage to look at first, and `◀` marks its row. The columns are the current frame, the
average over the window and the peak since the last reset.

| Gesture | What it does |
| --- | --- |
| Drag | Moves the panel |
| Tap | Switches between all rows, the frame rows and a single line |
| Long press | Freezes the readings while collection continues |
| `▤` | Opens the [worst screens](docs/guide.md#screen-history) |
| `×` | Resets the window, the session and the peaks |

[Reading the panel](docs/metrics.md) explains every row and what to do when one turns red.

## Fail tests on jank

```kotlin
androidTestImplementation("com.timkrest:framehud-instrumentation:0.23.0")
```

```kotlin
@get:Rule val noJank = DetectJankAfterTestSuccess(JankThresholds(maxJankPercent = 2f))
```

A test can also be compared with [earlier runs on the same device](docs/guide.md#fail-tests-on-jank).

## Modules

| Artifact | What it is | Add it as |
| --- | --- | --- |
| `framehud` | The panel, with collection and the adb commands | `debugImplementation` |
| `framehud-metrics` | Collection, events and exports, with no window and no permission | a QA flavour, e.g. `qaImplementation` |
| `framehud-qa` | The adb commands for a build on `framehud-metrics` | next to `framehud-metrics` |
| `framehud-compose` | `MarkWhileScrolling` and `CountCompositions` | `implementation`, with `framehud-noop` in release |
| `framehud-instrumentation` | The jank rule for tests and `FrameHudResetRule` | `androidTestImplementation` |
| `framehud-noop` | The same API with empty bodies | `releaseImplementation` |

## Requirements

| | Minimum |
| --- | --- |
| `minSdk` | 24 |
| `compileSdk` | 34; `framehud-noop` sets none |
| Kotlin | 2.1 |
| Android Gradle Plugin | 8.6 |
| Compose, for `framehud-compose` only | 1.7.8 |

GPU timings need API 31+ and a driver that reports them.

<details>
<summary>Libraries FrameHUD can raise in your app</summary>

A library already at the version below or newer stays as it is. An older one is raised.

| Library | Version | Where |
| --- | --- | --- |
| `kotlin-stdlib` | 2.2.0 | every build |
| `kotlinx-coroutines` | 1.6.4 | every build |
| `androidx.annotation` | 1.2.0 | every build |
| `androidx.activity` | 1.7.0 | builds with `framehud` or `framehud-metrics` |
| `androidx.core` | 1.12.0 | builds with `framehud` or `framehud-metrics` |
| `androidx.tracing` | 1.0.0 | builds with `framehud` or `framehud-metrics` |

The last three bring their own dependencies, such as `androidx.lifecycle` 2.6.1.

</details>

## Sample

```
./gradlew :sample:installDebug
```

The sample has seven loads to switch on, among them overdraw, nested layouts and GC churn, and each
moves a different metric. Its other tabs show the readings without the panel and what a QA run ends
with: a baseline, past runs, incidents and an export.

## Documentation

| Page | What is in it |
| --- | --- |
| [Guide](docs/guide.md) | Configuration, events and incidents, screens and marks, exports, adb, baselines, troubleshooting |
| [Reading the panel](docs/metrics.md) | Every row, how to measure a screen, what to do when something turns red |
| [Comparing the tools](docs/comparison.md) | FrameHUD next to JankStats, Macrobenchmark, Perfetto and Play Vitals |
| [Which stage of the frame is making your app janky](docs/article-frame-phases.md) | An article on two rendering bugs that look the same to a frame counter |
| [API reference](https://javadoc.io/doc/com.timkrest/framehud-metrics) | Generated from the sources of each release |
| [Changelog](CHANGELOG.md) | What changed in each release |

[CONTRIBUTING.md](CONTRIBUTING.md) covers how to build the project and what to check before a pull
request. A bot will ask you to sign the [CLA](CLA.md).

## License

Apache 2.0. See [LICENSE](LICENSE) and [NOTICE](NOTICE).
