# Engine harness

`beam-harness.sh` compiles a slice of the calculation engines, and runs JUnit classes against it, without Gradle and
without the Android SDK, on the Java already on the box.

```
./beam-harness.sh setup                      download kotlinc + the three jars into $KC (default /tmp/kc)
./beam-harness.sh beam   <repo>              compile the beam slice and run its three test classes
./beam-harness.sh closure <repo> <outdir> <seed.kt...>  grow a source list until kotlinc stops reporting unresolved names
./beam-harness.sh compile <repo> <outdir> <file...>     compile the given files (+ stubs) into outdir
./beam-harness.sh test    <outdir> <class...>           run JUnit 4 classes from outdir
./beam-harness.sh resources <repo>           check every values strings.xml, no Android tooling
```

## Why it exists

A patch that applies cleanly has proved that its text matched, and nothing else. The reds that cost a CI cycle this
month were all the same shape: a caller naming a parameter that does not exist, a caller passing the wrong arity, a
class that was never created, a member that is not on the type. Each of those fails here in seconds.

Two things this harness cannot prove, and it refuses rather than passing them:

- `@Parcelize`. The Parcelize plugin does not run here, so a class whose fields the plugin rejects compiles green and
  fails in the real build. `parcelize_check.py` refuses that case by class and property name.
- Resource XML. Nothing here compiles resources; `resources` parses them for the mistakes that break
  `mergeFreeDebugResources`.

## The call file

Write the file from the **caller**, not from the declaration: copy the argument names exactly as the page, the
ViewModel or the test spells them, then compile that against the engine sources. A call file written by reading the
signature only proves that the declaration agrees with itself, which is never what broke.

```
harness compiled, N files, exit 0, and the call it proves is <the call as the caller writes it>
```

is the line a patch message carries when this has run. When it cannot run, the message says which file stops it.

## Six things that cost time, in the order they cost it

1. **`core/calculations` is a sibling of `app/`, not a child.** The shared entities live there -
   `core/calculations/src/main/kotlin/com/civileg/app/domain/entities/`. Compiling `app/src/main` alone leaves every
   file that imports them with hundreds of unresolved references that look like a broken tree and are a missing
   directory.
2. **`core/src/test`, not `core/src/main`, is the trap.** A `find core -name "*.kt"` sweeps core's own tests in, and
   they reference app-side classes that are not in the compile. Restrict to `core/*/src/main`.
3. **`kotlinx.parcelize.RawValue` needs an explicit target.** Stub it as `@Target(AnnotationTarget.TYPE, ...)`.
   Without the TYPE target every generic field it annotates fails with "this annotation is not applicable to target
   'type usage'", which reads like a domain error and is a stub error.
4. **A `Configuration` stub needs a backing field.** A `var locale` property plus a `setLocale(Locale)` function is a
   platform declaration clash on `setLocale(Ljava/util/Locale;)V`. Keep `private var current` and expose `locale` as a
   getter.
5. **Pass `-J-Xmx3g`.** At the default heap kotlinc dies with `java.lang.OutOfMemoryError` inside `PsiBuilderImpl` and
   the output reads like a compiler crash. It is a heap setting, not a broken compile.
6. **Never stub a domain type.** Stub `Parcelable`, `Context`, the Parcelize annotations, the coroutine flow types -
   the platform. If a domain name is missing, add the file that declares it. The test is simple: if the domain could
   be broken and the harness still pass, the stub is load-bearing and wrong.

## A worked slice: the waffle rib span

The waffle and flat-slab engines reach this set, which compiles green in about 40 s with the platform stubs above
(`Context` with `getSharedPreferences`, `applicationContext`, `createConfigurationContext`, `resources`;
`SharedPreferences` with `getString`/`edit`/`putString`/`apply`; `Configuration`, `Resources`, `DisplayMetrics`;
`Dispatchers`, `Flow`, `FlowCollector`, `flow`, `flowOn`):

```
core/*/src/main/**/*.kt
app/src/main/java/com/civileg/app/domain/FlatSlabEntities.kt
app/src/main/java/com/civileg/app/domain/CommonEntities.kt
app/src/main/java/com/civileg/app/domain/calculations/ColumnPosition.kt
app/src/main/java/com/civileg/app/domain/calculations/InputGuard.kt
app/src/main/java/com/civileg/app/domain/calculations/base/{WaffleSlabDesign,WaffleBeamDesign,WaffleHeadCalc,
    FlatSlabDesign,WaffleRibCalc,RetainingWallDesign,FootingBarSpacingCeiling,SupportConditionNote,
    SlabSupportCondition,ServiceabilityNote}.kt
app/src/main/java/com/civileg/app/domain/calculations/beam/BeamBarLayout.kt
app/src/main/java/com/civileg/app/domain/calculations/ecp/{ECPWaffleSlabDesign,ECP2020JoistRules,
    ECPRetainingWall,ECP2025ConcreteShear,ECP2025Flexure}.kt
app/src/main/java/com/civileg/app/domain/calculations/utils/{UtilizationDisplay,JoistDetailCase}.kt
app/src/main/java/com/civileg/app/utils/{LocaleHelper,DesignNumberFormat}.kt
```

Grow it with `closure`: it adds the file that names each missing symbol and stops when the list settles.
