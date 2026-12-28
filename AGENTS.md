# Agent Guide — CivilEG2

Before any task, read docs/AGENT_MASTER_PLAN.md and obey §1 and §9.

## Build & test from the command line

```powershell
# Full emulator workflow (boot -> build -> install -> screenshots -> tests)
powershell -File tools\emulator\Test-App.ps1

# Faster loops
powershell -File tools\emulator\Start-Emulator.ps1
powershell -File tools\emulator\Build-App.ps1
powershell -File tools\emulator\Install-App.ps1 -Launch
powershell -File tools\emulator\Capture-Screens.ps1
powershell -File tools\emulator\Run-Tests.ps1
powershell -File tools\emulator\Stop-Emulator.ps1
```

- Emulator AVD: `civileg2_api36` (Android 16 / API 36.1, Pixel 6, headless).
- App id: `com.civileg.app`; launcher: `.ui.splash.SplashActivity`.
- Artifacts: `artifacts\emulator\` (screenshots, test reports, logcat).
- One emulator at a time; never run two Gradle builds concurrently.
- Before reporting UI work as done, run `Test-App.ps1` and check the screenshots
  plus `artifacts\emulator\runs\<timestamp>\report.md`.

## Compile and run engine pins before you push

A pin you have not compiled is not a pin. The calculation engines and the entity
types compile and run under plain JUnit on the Java already on the box - no
Gradle, no Android SDK, no emulator:

```bash
tools/harness/beam-harness.sh setup          # kotlinc 1.9.24 + junit 4.13.2 + hamcrest + gson into /tmp/kc
tools/harness/beam-harness.sh beam .         # the beam slice: compile, then run its test classes
```

It works because the entity types live in `core/calculations/src/main/kotlin`,
not under `app/src/main/java`, and the script stubs `android.os.Parcelable` so a
`@Parcelize` data class needs neither the SDK nor the plugin. Use `compile` or
`closure` for any other slice - the header lists the commands.

`closure` is a convenience, not a proof. It grows the file list until the
compiler stops naming unresolved symbols, and that chase can explode: one run on
the hordi seeds went from 107 errors to 6351 with 624 unresolved names in a
single round, because the pull reaches wide packages the blacklist does not stop.
If it cannot reach a file, say so, rather than compile a subset and call it
proven.

**What it does not cover:** engines and entity types only. No Compose, no UI, no
instrumentation tests, no iText PDF reporters, no Room, no Gradle. It will not
catch what only the Android build catches, so a UI or PDF test that passes here
proves nothing about CI. One trap that reads like a broken test rather than a
missing jar: `kotlin-stdlib.jar` from the kotlinc distribution must be on the
runtime classpath, or every test fails with
`NoClassDefFoundError: kotlin/NoWhenBranchMatchedException`.

## Guards: a zero must mean zero

A guard that counts anything - files, classes, rules, callouts, citations, nodes - must be able to tell a real
zero from a scan that read nothing, and must refuse before it reports. A guard that answers a missing or empty
input with "none found" and exit 0 is not a guard: nothing downstream can tell it from a pass, and a renamed
folder, a moved module or a typo in a path constant turns the check off and leaves the green behind.

Two shapes this has already taken here, both fixed and both worth recognising in a new script:

- a guard that printed "none new" over a tree that was not there (page citations, named-argument parity,
  no-duplicate-engines, no-description-only-bar) - no-duplicate-engines went further and reported the two known
  duplicates as *burned down*, which invites a reader to ratchet the baseline to empty;
- a guard that failed, but for the wrong reason: note-rule coverage reported twenty rules DEAD when it had read
  no engine file, sending someone to repair twenty rules that were fine. Failing is not the same as failing
  correctly, and a confident wrong answer costs more than a quiet one.

So: name the artefact, count it, and fail when the count is zero because nothing was read. The compile gate in
`tools/harness/compile-gate.sh` is the same rule for a build: exit 0 is not enough, the output must exist.

## Project facts

- Root Gradle project: `SiteEngineerPro`; module `:app`; `compileSdk=36`, `minSdk=26`, `targetSdk=36`.
- Two product flavors on dimension `distribution`:
  - `free` — no ads, no billing: no AdMob/UMP/billing SDK, so no AD_ID or BILLING
    permission in its merged manifest. Ad code lives in `app/src/play/java`, with
    no-op stand-ins in `app/src/free/java`.
  - `play` — the Play Store build: AdMob banner/interstitial/native, UMP consent,
    Play Billing, and the AdMob app id from `local.properties`.
- Variant names therefore carry the flavor: `:app:assembleFreeDebug`,
  `:app:assemblePlayDebug`, `:app:bundlePlayRelease`, `:app:testFreeDebugUnitTest`.
  The emulator scripts build and install `freeDebug` so screenshots show no ads.
- UI is Jetpack Compose (`MainActivity`) with Hilt + Room.
- Unit tests: `app/src/test` (JVM). Instrumented tests: `app/src/androidTest`.
- Existing build issues unrelated to the emulator may exist in the working tree;
  do not "fix" unrelated files without being asked.

## Emulator details

See `tools/emulator/README.md` for every script, artifact path and troubleshooting
step. The setup script is idempotent:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tools\emulator\Setup-Emulator.ps1
```
