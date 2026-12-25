# Security

Report a vulnerability through
[GitHub's private advisory form](https://github.com/timkrest/FrameHUD/security/advisories/new)
rather than a public issue. Fixes land in the latest release; older ones are not patched.

## What the panel can reach

FrameHUD reads `FrameMetrics`, the thermal status, battery level and power save mode of the device, and
the state of its own process:
heap and GC counters, CPU time, PSS, thread and open file counts, the stack of the main thread, and
from API 30 how earlier runs of the app ended, with the main thread's stack from an ANR trace.

It uploads nothing. Every file it writes goes under the app's own files directory, external when the
device reports one and internal otherwise: `exportSession` and `saveBaseline` write when you call
them, and a `keptRuns` above zero adds the run to `framehud/history.json` when the app leaves the
foreground and while it moves between activities. Outside those files, screen and mark names and the
events reach logcat and the system trace, and from API 30 the system keeps a short summary of the run
with the process record. Sharing a session hands the exported files to the app picked in the share sheet.

With `SYSTEM_ALERT_WINDOW` granted the panel draws in a system window, which sits above other apps.
That window wraps its own content rather than the screen, never takes focus, and lets touches
outside its bounds reach whatever is underneath, so none of the app's input passes through FrameHUD.
Set `overlayMode = APP_WINDOW` to keep the panel inside your own window and leave the permission
unused.

`debugImplementation` keeps the artifact, its provider and the permission out of a release build, so
none of the above reaches the app you ship.
