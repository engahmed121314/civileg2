# Compiling one engine on its own

The app module does not compile on a machine without the Android toolchain, so a change to an engine is normally
"parsed here, compiled by CI". For some engines that is avoidable: the engine and the pure-Kotlin helpers it calls can
be compiled together against the compiled entities module, and then the design can actually be **run** - which is the
difference between a test that checks arithmetic and a test that restates it.

This file records what has been tried, what closes, and how to tell in one attempt whether a given engine will.

## The one that works

The SBC footing engine, both entry points (`designIsolatedFooting`, `designCombinedFooting`):

```
kotlinc -nowarn \
  -cp "<entities-classes>:<android.jar>" \
  -d /tmp/engine-classes \
  app/src/main/java/com/civileg/app/domain/calculations/sbc/SBCFooting.kt \
  app/src/main/java/com/civileg/app/domain/calculations/InputGuard.kt \
  app/src/main/java/com/civileg/app/domain/calculations/base/FootingDesign.kt \
  app/src/main/java/com/civileg/app/domain/calculations/base/FootingCover.kt \
  app/src/main/java/com/civileg/app/domain/calculations/base/FootingBarSpacingCeiling.kt \
  app/src/main/java/com/civileg/app/domain/calculations/base/DistributionSteel.kt \
  app/src/main/java/com/civileg/app/domain/calculations/base/FootingDevelopmentNote.kt \
  app/src/main/java/com/civileg/app/domain/calculations/beam/RcDevelopmentLength.kt \
  app/src/main/java/com/civileg/app/domain/calculations/utils/CombinedTopBar.kt \
  app/src/main/java/com/civileg/app/domain/calculations/utils/FootingBarCount.kt \
  app/src/main/java/com/civileg/app/domain/calculations/utils/SheetBarCallout.kt \
  app/src/main/java/com/civileg/app/utils/LocaleHelper.kt
```

A test then compiles against those classes plus JUnit, and runs:

```
kotlinc -nowarn -cp "<engine-classes>:<entities-classes>:<android.jar>:<junit.jar>" -d /tmp/test-classes <Test>.kt
java -cp "<test-classes>:<engine-classes>:<entities-classes>:<android.jar>:<junit.jar>:<hamcrest.jar>:<kotlin-stdlib.jar>" \
  org.junit.runner.JUnitCore <fully.qualified.TestName>
```

`kotlin-stdlib` and `hamcrest` are both needed at run time. Without stdlib the run dies with
`NoClassDefFoundError: kotlin/jvm/internal/Intrinsics`, which reads like a compile failure and is not one.

## The closure rule: stop at the first factory

Compile the engine alone and read the **first** unresolved-reference list. If it surfaces `CalculationFactory`, or the
per-code engines behind it (`ACIColumn`, `SBCColumn`, `EcpColumnRules`, `EcpColumnShear`, ...), the closure is the
whole calculation layer and adding files one at a time will not converge - each addition brings its own imports. That is
one attempt to find out, not twenty. Stop and treat the compile as CI's.

If the first list is a handful of pure-Kotlin helpers, add them and try once more. That is the whole method: one attempt
to see the shape of the gap, one to close it, and stop.

## What has been tried, and the answer

| target | result |
|---|---|
| `sbc/SBCFooting.kt` | closes with the twelve files above; both entry points run |
| `FrameColumnDesigner.kt` | does **not** close, and is not worth attempting: its first list surfaces `CalculationFactory` plus `ACIColumn`, `SbcColumn`-side engines, `EcpColumnRules`, `EcpColumnShear`, `FrameColumnDesign`, `FrameColumnBiaxial`, `FrameMember`, `FrameNode`, `MemberForceEnvelope`, `ConcurrentEndForces`, `ColumnBracing`, `ColumnPosition` - 107 diagnostics, the calculation layer behind the factory |

Anything not in that table has not been tried. Do not assume the twelve files close it.

## If your target is not in the table

Measure it, then add the row. One compile of the engine file alone against the entities module and `android.jar`, read
the first unresolved-reference list, and write down the diagnostic count and the names that list surfaced. That is one
build, not five: the first list tells you whether the closure is a handful of pure-Kotlin helpers or the calculation
layer, and the closure rule above says what to do with each answer.

A row that says "closes" should name the entry points that were actually run, not only that the file compiled - a file
compiles and an entry point returns numbers are two different claims. Do not add a row for a target you have not
compiled: a guessed row is worse than a missing one, because the next lane will trust it and stop looking.

## What the closure does not cover

It covers **engine functions that take plain values and return a result object**: strengths, loads, dimensions, a code
enum in, a design result out. That is the shape the SBC footing has.

It does not cover, and will not be made to cover by adding files:

- anything that reaches `androidx`, Compose, a `ViewModel`, a repository, a resource, `Locale`-bound strings that go
  through Android resources, or a screen;
- an engine that resolves its code lane through `CalculationFactory` or another registry, because the registry pulls the
  layer;
- a caller that needs a saved record, a JSON model or a report writer to produce the numbers under test.

A closure that compiles is not proof the app module compiles. It proves that engine and those files compile, and that
the arithmetic inside them can be executed. State which of the two a test is when reporting it.
