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

### Four things that make a slice compile

Each of these has, at least once, produced a run that looked green and proved
nothing.

1. **Explicit file lists, never package globs.** A glob over a package pulls in
   files whose own dependencies are not in the list, and the error count then
   measures the glob instead of the change: one glob over
   `app/.../domain/calculations/**` went to 2947 errors across 281 files, and the
   same work with an explicit list compiled 70 files at exit 0. `closure` is the
   same trap with a loop around it.
2. **The entities package is always in the list.** `core/calculations/.../entities`
   for core code, `app/.../domain/entities/*.kt` for app code: it holds the data
   classes every engine returns, and without it every result type is an unresolved
   reference, so the first error you read is three files away from the real one.
3. **Check the jar, not only the log.** Gate on three things: exit 0, zero
   `: error:` lines, and the `-d` jar existing. A run whose source list resolved to
   nothing exits 0, prints no errors and writes no jar, and a grep for `: error:`
   calls that clean.
4. **The two modules are not the same job.** `core/calculations` compiles whole
   under plain kotlinc with the stubs, so a slice there is a real compile and its
   tests run under JUnit. `app/src` does not fit this machine: it gets the parse
   gate, where no reported error is a syntax error and the rest are unresolved
   symbols from dependencies it does not have, plus KSP, and the PR's CI is the
   build of record. Say which module a patch touches at the top of its body, so the
   reader knows which of the two claims is being made.

```bash
# files.txt: one explicit path per line - the core module, the entities, the slice,
# the stubs, and the test class. -J-Xmx3g is the heap flag the wide slices need.
~/kotlinc/bin/kotlinc -J-Xmx3g -nowarn -jvm-target 11 \
  -cp ~/probe/libs/junit-4.13.2.jar:$HOME/probe/libs/hamcrest-core-1.3.jar \
  -d /tmp/calc.jar $(cat /tmp/files.txt)
java -cp /tmp/calc.jar:$HOME/probe/libs/junit-4.13.2.jar:$HOME/probe/libs/hamcrest-core-1.3.jar:$HOME/kotlinc/lib/kotlin-stdlib.jar \
  org.junit.runner.JUnitCore com.civileg.app.domain.calculations.SomeTest
```

**What it does not cover:** engines and entity types only. No Compose, no UI, no
instrumentation tests, no iText PDF reporters, no Room, no Gradle. It will not
catch what only the Android build catches, so a UI or PDF test that passes here
proves nothing about CI. One trap that reads like a broken test rather than a
missing jar: `kotlin-stdlib.jar` from the kotlinc distribution must be on the
runtime classpath, or every test fails with
`NoClassDefFoundError: kotlin/NoWhenBranchMatchedException`.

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
