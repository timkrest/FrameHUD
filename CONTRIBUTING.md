# Contributing

Bug reports, ideas and pull requests are all welcome.

## Building

```
./gradlew build
```

That compiles every module, runs the unit tests, compiles the instrumentation tests without running
them, applies ktlint, checks the public API against the dumps under `api/`, and shrinks two builds
of the sample with R8: `release` on `framehud-noop` and `qa` on the real library. It needs JDK 21 and
an Android SDK.

Thread and window behaviour is covered by instrumentation tests, which need a device or emulator:

```
./gradlew :framehud:connectedDebugAndroidTest :framehud-metrics:connectedDebugAndroidTest \
  :framehud-qa:connectedDebugAndroidTest :sample:connectedDebugAndroidTest
```

CI runs both on API 24, 29, 31 and 36, the levels where `FrameMetrics` changes what it reports.

To try a change on a device:

```
./gradlew :sample:installDebug
```

## Before opening a pull request

- Run `./gradlew build`.
- If you changed a public declaration, run `./gradlew apiDump` and commit the updated `.api` files.
  It has to be a separate invocation, because Gradle refuses to write and verify the same dumps in
  one run.
  Declarations marked `@InternalFrameHudApi` stay out of the dumps, so nothing checks their
  signatures for you.
- Write no comments and no KDoc: names, types and test names carry the meaning. What a user has to
  know goes into `docs/guide.md` and `docs/guide.ru.md`.
- Keep `framehud-noop` in step with `framehud-metrics`: it mirrors the public API with empty bodies,
  and `checkApiParity` fails when the two drift apart.
- Add a line under `Unreleased` in [CHANGELOG.md](CHANGELOG.md) for anything a user would notice.

Contributions are covered by the [CLA](CLA.md); a bot asks you to sign it on your first pull request.

## Releasing

For maintainers:

1. Move the `Unreleased` entries under a `## [x.y.z] - yyyy-mm-dd` heading and add the matching link
   at the bottom of the changelog. The publish workflow refuses a tag with no changelog section.
   Point the dependency snippets in the READMEs and the guides at the new version in the same
   commit.
2. Commit, push `main`, then tag: `git tag -a vx.y.z -m "FrameHUD x.y.z" && git push origin vx.y.z`.
   The tag is the only source of a released version; `VERSION_NAME` in `gradle.properties` stays a
   snapshot.
3. The workflow waits for the Build of that commit on `main` and stops unless it is green, device
   tests included. Then it builds, signs, uploads a deployment to the Central Portal and opens the
   GitHub release with the notes from the changelog.
4. Release the deployment by hand in the
   [Central Portal](https://central.sonatype.com/publishing/deployments). Nothing reaches Maven
   Central until it is released there.
5. Bump `VERSION_NAME` to the next `-SNAPSHOT`.
