# Reading the panel

[English](metrics.md) · [Русский](metrics.ru.md)

Rows read `now avg peak` in milliseconds: the current frame, the average over the sampling window
(120 frames by default), and the peak since the last reset. `other` and `pipe` are summed from other
rows, so they track no peak of their own and stop after `avg`.

The frame budget is `FrameMetrics.DEADLINE` (API 31+, what the system allotted the frame) or
`1000 / refreshRate`. At 60 Hz that is 16.7 ms. A budget set in `frameBudgetsMs` takes its
place. Whichever is in force for the latest frame is shown in the header, and every frame is judged
by the budget it had.

On a static screen the numbers stop moving. No frames are being produced, so there is nothing to
report.

## Controls

Drag the panel with a finger. Tap it to step through the three views below, and long-press to
freeze: the readings hold still so you can read them while collection continues.

| View | What it shows |
| --- | --- |
| Full | Every row this page documents, down to the session, memory, thermals and your counters |
| Frames | The verdict, the phases the app owns, `TOTAL` and the window summary |
| One line | The sparkline, FPS, jank and the phase to blame |

The frames view leaves out the render and GPU stages, `over` and `pipe`. The app does not drive
those directly, and when one of them is what went wrong, the verdict on the first line says so.

Three buttons sit in the header. `⧉` asks for the overlay permission, and shows up only while the
panel is stuck inside the app window. `▤` switches between the readings and the worst screens.
`×` resets the window, the session and the peaks.

## Header

- **ui N/s**: Choreographer ticks the main thread handled in the last second. Drops below the
  display rate when the main thread is busy, or when the system gives the app fewer vsyncs than the
  display runs at (see [How to read it](#how-to-read-it))
- **FPS**: frames actually rendered in the last second. `idle` means no frames at all: a static
  screen, or a frozen main thread

## CPU (main thread)

Work on the UI thread, where all your Compose and View code lives.

| Row | What it covers | Grows when |
| --- | --- | --- |
| `input` | Pointer moves the system batched for this frame: scrolls and drags, `onTouch` for `ACTION_MOVE` | Move handlers do heavy work |
| `anim` | Choreographer's animation callbacks: running animations (`Animatable`, `animate*AsState`, `Transition`), and in Compose, recomposition | Many animations run at once, recomposition reaches too far |
| `layout` | Measure and layout the View hierarchy asked for | Deep View hierarchies, `requestLayout` on every frame |
| `draw` | Recording draw commands into the display list (`Canvas.draw*`, text, backgrounds), and in Compose, measuring and placing what changed | Many elements on screen, intrinsic measurements |

Only moves wait for the frame. A finger going down or up is dispatched as soon as it arrives, and a
View posts `onClick` as a message of its own, so a heavy click handler never shows up in `input`. It
runs between frames: when it holds the main thread past the next vsync, that frame reports it as
`delay`, and when no frame is due, no row reports it.

### Compose and the CPU rows

Compose does not split its work the way the row names suggest. It recomposes in a Choreographer
frame callback, the one `FrameMetrics` files under animation, so a screen that recomposes too much
shows up in `anim`. A lazy list scrolled by a fling composes and measures the rows coming on screen
in that same callback.

Measure and layout mostly land in `draw`: Compose invalidates its view and remeasures inside
`dispatchDraw`, and asks the View hierarchy for a layout pass only when its root may change size.
`layout` close to zero is what a Compose screen normally reads.

To tell recomposition from animation inside `anim`, count compositions with
[`CountCompositions`](guide.md#counters), or look for `Recomposer:recompose` under `animation` in a
[trace](guide.md#perfetto-flight-recorder).

## RENDER (render thread)

The Android thread that takes the display list from the UI thread and turns it into GPU work.

| Row | What it covers | Grows when |
| --- | --- | --- |
| `sync` | Syncing the display list, plus uploading bitmaps as GPU textures | Images are large or newly decoded |
| `command` | Getting a buffer to draw into, then issuing the OpenGL/Vulkan calls | Hierarchies and layers get complex, or every buffer is still taken by the GPU or the display and the thread waits for one |
| `swap` | Handing the finished buffer over to the system compositor (`eglSwapBuffers`, or queueing it under Vulkan) | The driver holds the call back, usually because the GPU is saturated |

## GPU

`gpu` is the time from handing the frame to the GPU until the GPU is done with it: shaders,
textures, layer blending. It is wall time, so it also holds the wait in the queue behind earlier
work, the previous frame or another app included. It runs alongside `swap`, so the two overlap.
Needs API 31+ and a driver that reports it. The row reads `n/a` until real timings arrive, which
some drivers never send.

## Everything else

- `delay`: from the vsync signal to the frame actually starting. Grows when the main thread is busy
  with something else: a heavy callback, a click handler, IO, or the previous frame still running
- `other`: TOTAL minus `delay`, the CPU rows, `sync`, `command` and the longer of `swap` and `gpu`,
  which overlap. Mostly the UI thread's finished frame waiting for the render thread to take it.
  Normally near zero
- `TOTAL`: the full frame, from vsync until the GPU is done on API 31+, until the buffer is handed
  over below that. Should stay within budget
- `over`: TOTAL minus budget, the overrun. Negative means headroom
- `pipe:cpu|rt|gpu`: the stage with the highest average and its timings. The stages run in parallel,
  so under sustained load the frame rate is bound by this stage, not by TOTAL

## Footer

- **jank**: a frame that missed the budget in force, the system deadline unless `frameBudgetsMs`
  set one
- **win**: jank share, p95 and worst frame over the sampling window, which starts over with each
  screen
- **ses**: since the last reset, p50/p95/p99, frame count and collection time (background time
  excluded), jank share, `frz` for frozen frames (TOTAL > 700 ms, as in Play Vitals), `run` for the
  longest streak of consecutive janky frames
- **lost**: how far the late frames ran past the deadline, summed. Only shown above zero. Jank
  share counts an 18 ms frame and a 300 ms frame the same; this keeps them apart
- **drop**: `FrameMetrics` reports the system dropped before delivery. Only shown when above zero:
  averages and p95 are undersampled, so read them with suspicion
- **mem**: Java heap used/limit and native heap, `▲` marking peaks since reset. Climbing as you
  navigate back and forth means a leak
- **blocking gc**: collections a thread of the app had to run itself or wait for, and how long they
  took, since the last reset and only while a screen was on top. Collections that ran in the
  background and held nobody up are left out. Rising in step with jank means memory pressure is
  costing you frames. The diagnosis does not read these totals: it blames GC when blocking
  collections took 2% or more of the last 5 seconds
- **therm**: `PowerManager` throttling status and headroom, where 1.0 is the threshold of `SEVERE`
  throttling. Lighter throttling starts below 1.0. Hidden until the platform reports it
- **cpu** and **pss**: this process's CPU time as a share of one core, so two busy cores read 200%,
  and its proportional set size, both with peaks since the last reset. Sampled every few seconds on
  a thread of its own, and each is hidden on a device that does not report it
- **thr** and **fd**: threads and open file descriptors, sockets and pipes included, with their
  peaks. Counts that only grow are a leak the frame numbers will not show you
- counters the app keeps through `FrameHud.counter`, one row each with the value and its peak.
  Four rows at most; the rest are counted as `+N more counters`

## Marks

While an interaction is open the header reads `▸ name` in place of the timing. It labels what is
under way, not what the figures cover: the rows below stay on the usual window and session, and only
the `MarkEnded` event reports the mark alone. Marks come from `FrameHud.mark` in your app; the panel
sets none on its own.

## Verdict

The line under the header:

- `✓ ok`: jank below 5%
- `⚠ <phase> N ms`: the phase to blame and its average over the late frames of the window. The rows
  below average all frames, so a phase that ruins one frame in twenty reads far lower there. The
  same phase is marked `◀` in the list. Yellow at 5–20% jank, red at 20% or more. In the one-line
  view it shows as a `⚠<phase>` badge

Only the late frames choose the phase. When they waited to start longer than their slowest stage took,
it is `delay`. Otherwise it is the longest phase of that stage, where the stages are the CPU, RENDER
and GPU sections. `JankDiagnosis` picks between the delay and the stages by the same rule, after it
has ruled out thermal throttling, GC and a main thread that misses vsyncs. A vsync counts as missed
against the rate the system asks of the app, which on an adaptive display can be half the display's.

## Colors

Metric rows: green means TOTAL is within budget, grey is normal, red means the window average is
above the average budget of the same frames.

FPS against the rate the system asks of the app, which on an adaptive display can be half the
display's: green at 95% of that rate or better, grey at 75% or better, red below that.

Jank: below 5% is fine, 5–20% stutters, 20% and up is bad.

## How to read it

The current value jumps around; that is fine. Read the average.

1. **FPS against the refresh rate**: matching means smooth. Lower is not always bad: the system can
   render an app below the display rate, and on an adaptive display most Views ask for about 60, so
   60 FPS at 120 Hz with jank near zero is normal
2. **TOTAL average**: below budget is good
3. **jank**: the share of frames that missed the deadline
4. **p95**: sustained drops
5. **max**: one-off spikes. A high max with a healthy p95 is a single hitch, not a problem
6. **pipe**: which stage caps the frame rate under load

## Measuring a screen

1. Open the screen
2. Reset (`×`)
3. Exercise it for 5–10 seconds: scroll, navigate, animate
4. Read jank, p95, TOTAL average, and FPS with the display rate in mind
5. If it looks bad, the verdict and `pipe` point at the culprit

## When something is red

| Row | What to do |
| --- | --- |
| `input` | Heavy work in scroll, drag or `onTouch` handlers. Move it off the callback |
| `anim` | Too many concurrent animations, or recomposition. Drop the redundant animations; read fast-changing state in a lambda (`Modifier.offset { }`, `drawBehind`) so composition skips it, `derivedStateOf`, `key` and `contentType` in lazy lists |
| `layout` | The View hierarchy is remeasured. Flatten it, find what calls `requestLayout` every frame |
| `draw` | Too many elements on screen, or measuring them is expensive. Remove what is not needed, avoid intrinsic measurements in list rows |
| `sync` | Heavy images. Check bitmap dimensions, resize in your image loader |
| `command` | Too many draw commands, layers, too deep a hierarchy. With a high `gpu` it is the wait for a free buffer: start with `gpu` |
| `swap` | The driver held the finished frame back. Usually a symptom of heavy `gpu` |
| `gpu` | GPU saturated. Overdraw, blur, shadows, alpha layers, large textures |
| `delay` | Main thread blocked before the frame. A heavy `onClick`, IO or network on the wrong thread |
| `max` > 100 ms with healthy p95 | A one-off hitch. Ignore it |
| `frz` above zero | The UI visibly froze. Look for long work on the main thread |
| `blocking gc` rising with jank | Allocations in a hot path (composition, scrolling). Profile allocations |
| `mem` near the limit | Close to OOM. Look for a leak or oversized caches |

## Trusting the numbers

The panel renders in its own window, so its frames are not counted. It does share the app's main
thread: when it updates in the same frame the app draws, its work can show up in that frame's
`layout`. It is built after the first frame of an activity, so it adds nothing to `FirstFrame`, but
the frame that follows may be longer. `framehud-metrics` collects the same numbers without a panel.

Three things do distort readings, and the panel tells you about all of them: `drop` above zero means
the system discarded reports before delivery, so averages and percentiles are undersampled; `therm`
showing throttling means the device has clocked itself down and the timings are not comparable to a
cold device; `EMU` in the header means an emulator. Reports carry these and more as confidence
issues next to the stats, each naming the figures it taints.

## On an emulator

An emulator renders through the host machine, so `sync`, `command`, `swap` and `gpu` time a desktop
GPU and say nothing about a phone. Their section headers read `RENDER · host` and `GPU · host`, the
rows are greyed out, and the verdict never names them. `pipe` still does when the bottleneck lands
there, greyed out with the rest.

<img src="panel-emulator.png" alt="The panel on an emulator: an EMU badge and greyed-out host rows" width="340">

What survives is everything the app itself is responsible for: `input`, `anim`, `layout`, `draw`,
`delay`, TOTAL, jank and the session aggregates. Those are the numbers a jank gate reads, which is
why the gate is worth running on CI even though the rendering is not a device's.

`other` can be large on an emulator, which leaves more of the frame outside the phases the platform
reports. The verdict does not name it.
