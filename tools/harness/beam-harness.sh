#!/usr/bin/env bash
# beam-harness.sh - compile and run a slice of this repo's calculation engines and tests
# without Gradle, without an Android SDK, on the Java that is already on the box (11 here).
#
#   ./beam-harness.sh setup                       download kotlinc + the three jars into $KC (default /tmp/kc)
#   ./beam-harness.sh beam   <repo>               compile the beam slice and run its two test classes
#   ./beam-harness.sh closure <repo> <outdir> <seed.kt...>   grow a source list until kotlinc stops reporting unresolved names
#   ./beam-harness.sh compile <repo> <outdir> <file...>      compile the given files (+ stubs) into outdir
#   ./beam-harness.sh test    <outdir> <class...>            run JUnit 4 classes from outdir
#   ./beam-harness.sh resources <repo>                      check every values strings.xml, no Android tooling
#
# Paths given to closure/compile are relative to <repo> (e.g. app/src/main/java/.../ACIBeam.kt).
#
# Three things this harness cannot prove, and says so instead of passing:
#   - @Parcelize. The Parcelize plugin does not run here (see stubs), so a class whose fields
#     the plugin rejects compiles green here and fails at compileDebugKotlin. parcelize_check.py
#     refuses that case by class and property name.
#   - Resource XML. Nothing here compiles resources; `resources` parses them for the three
#     mistakes that break mergeFreeDebugResources, reading element text and attribute values and
#     leaving comment prose alone.
#   - Android types. android.content.Context, android.content.res.Configuration and
#     android.util.DisplayMetrics are signature-only stubs (see stubs), there so a slice that
#     reaches com.civileg.app.utils.LocaleHelper through InputGuard compiles. A member they lack
#     fails as an unresolved reference, and compile reports that as a stale list rather than as
#     a green.
set -uo pipefail

KC="${KC:-/tmp/kc}"
JAVA_BIN="${JAVA_BIN:-java}"
KOTLINC="$KC/kotlinc/bin/kotlinc"
JARS="$KC/junit-4.13.2.jar:$KC/hamcrest-core-1.3.jar:$KC/gson-2.10.1.jar"
STDLIB="$KC/kotlinc/lib/kotlin-stdlib.jar"
ROOTS=(app/src/main/java core/calculations/src/main/kotlin)

fetch() { # url dest sha1
  [ -f "$2" ] || curl -sSL -o "$2" "$1"
  local got; got=$(sha1sum "$2" | cut -d' ' -f1)
  [ "$got" = "$3" ] || { echo "sha1 mismatch for $2: $got != $3" >&2; exit 1; }
  echo "ok  $2"
}

setup() {
  mkdir -p "$KC"
  if [ ! -x "$KOTLINC" ]; then
    curl -sSL -o "$KC/kotlin.zip" \
      https://github.com/JetBrains/kotlin/releases/download/v1.9.24/kotlin-compiler-1.9.24.zip
    ( cd "$KC" && unzip -q -o kotlin.zip )
  fi
  fetch https://repo1.maven.org/maven2/junit/junit/4.13.2/junit-4.13.2.jar \
        "$KC/junit-4.13.2.jar" 8ac9e16d933b6fb43bc7f576336b8f4d7eb5ba12
  fetch https://repo1.maven.org/maven2/org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar \
        "$KC/hamcrest-core-1.3.jar" 42a25dc3219429f0e5d060061f71acb49bf010a0
  fetch https://repo1.maven.org/maven2/com/google/code/gson/gson/2.10.1/gson-2.10.1.jar \
        "$KC/gson-2.10.1.jar" b3add478d4382b78ea20b1671390a858002feb6c
  echo "kotlinc: $("$KOTLINC" -version 2>&1 | head -1)"
  echo "java:    $("$JAVA_BIN" -version 2>&1 | head -1)"
}

stubs() { # dir - android.os.Parcelable with default bodies, and the @Parcelize annotation
  local d="$1"
  mkdir -p "$d/android/os" "$d/kotlinx/parcelize"
  cat > "$d/android/os/Parcelable.kt" <<'EOF'
package android.os
interface Parcelable {
    fun describeContents(): Int = 0
    fun writeToParcel(dest: Parcel, flags: Int) {}
    interface Creator<T> {
        fun createFromParcel(source: Parcel): T
        fun newArray(size: Int): Array<T?>
    }
}
class Parcel
EOF
  cat > "$d/kotlinx/parcelize/Parcelize.kt" <<'EOF'
package kotlinx.parcelize
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class Parcelize
EOF
  # Signature-only, and only the members a slice here reaches: LocaleHelper through InputGuard.
  # A member missing from these fails as an unresolved reference, which compile reports as a
  # stale list, so the stub cannot turn a real error into a green.
  mkdir -p "$d/android/content/res" "$d/android/util"
  cat > "$d/android/content/Context.kt" <<'EOF'
package android.content

interface SharedPreferences {
    fun edit(): Editor
    fun getString(key: String, defValue: String?): String?
    interface Editor {
        fun putString(key: String, value: String?): Editor
        fun apply()
    }
}

abstract class Context {
    abstract fun getSharedPreferences(name: String, mode: Int): SharedPreferences
    abstract val resources: android.content.res.Resources
    abstract val applicationContext: Context
    abstract fun createConfigurationContext(overrideConfiguration: android.content.res.Configuration): Context
    companion object {
        const val MODE_PRIVATE = 0
    }
}
EOF
  cat > "$d/android/content/res/Configuration.kt" <<'EOF'
package android.content.res

import java.util.Locale

open class Configuration {
    constructor()
    constructor(other: Configuration)
    fun setLocale(locale: Locale) {}
    fun setLayoutDirection(locale: Locale) {}
}

class Resources {
    val configuration: Configuration get() = Configuration()
    val displayMetrics: android.util.DisplayMetrics get() = android.util.DisplayMetrics()
    fun updateConfiguration(config: Configuration, metrics: android.util.DisplayMetrics?) {}
}
EOF
  cat > "$d/android/util/DisplayMetrics.kt" <<'EOF'
package android.util

class DisplayMetrics
EOF
}

# The Parcelize plugin never runs here: the stub below is a bare annotation, so a @Parcelize
# class whose fields the plugin would reject compiles green and fails in the real build. That
# silence already happened once - 46 tests green over a class compileDebugKotlin refuses - so
# the harness refuses that case by name instead of reporting a pass it cannot support.
# parcelize_check.py decides; its header says what it treats as safe, so a @Parcelize file
# compiled as a dependency is not refused just for carrying the annotation.
parcelize_guard() { # repo file...
  local repo="$1"; shift
  python3 "$(dirname "$0")/parcelize_check.py" "$repo" "$@" || exit 3
}

compile() { # repo outdir file...
  local repo="$1" out="$2"; shift 2
  parcelize_guard "$repo" "$@"
  local sdir="$out/_stubs"
  mkdir -p "$out"; stubs "$sdir"
  local list=()
  local f
  for f in "$@"; do list+=("$repo/$f"); done
  list+=("$sdir/android/os/Parcelable.kt" "$sdir/kotlinx/parcelize/Parcelize.kt"
         "$sdir/android/content/Context.kt" "$sdir/android/content/res/Configuration.kt"
         "$sdir/android/util/DisplayMetrics.kt")
  local logf="$out/kotlinc.log"
  "$KOTLINC" -J-Xmx1200m -nowarn -cp "$JARS" -d "$out" "${list[@]}" >"$logf" 2>&1
  local rc=$?
  if [ "$rc" -ne 0 ]; then
    local names
    names=$(grep -oE "unresolved reference: [A-Za-z_0-9]+" "$logf" | awk '{print $3}' | sort -u | paste -sd, -)
    [ -z "$names" ] && names=$(grep -oE "nresolved reference '([A-Za-z_0-9]+)'" "$logf" | sed "s/.*'\(.*\)'/\1/" | sort -u | paste -sd, -)
    if [ -n "$names" ]; then
      echo "harness: source list is stale or the slice reaches an Android type the stubs lack: $names" >&2
      echo "harness: grow the list with '$0 closure $repo $out <seed...>'; a framework type needs a stub in stubs()" >&2
      echo "harness: compiler output kept at $logf" >&2
      return 4
    fi
    cat "$logf" >&2
  fi
  return "$rc"
}

closure() { # repo outdir seed...
  local repo="$1" out="$2"; shift 2
  local seeds=("$@")
  parcelize_guard "$repo" "${seeds[@]}"
  echo "note: closure checks the seeds for Parcelize; dependencies it discovers are not checked" >&2
  local sdir="$out/_stubs"
  mkdir -p "$out"; stubs "$sdir"
  python3 - "$repo" "$out" "$sdir" "$KC" "$JARS" "$@" <<'PY'
import os, re, subprocess, sys
repo, out, sdir, kc, jars = sys.argv[1:6]
seeds = sys.argv[6:]
roots = [repo + "/app/src/main/java", repo + "/core/calculations/src/main/kotlin"]
BLACK = {"BeamDrawingPackageBuilder.kt","WaffleBeamDesign.kt","PileFoundationDesign.kt","ShearWallDesign.kt",
         "FlatSlabDesign.kt","WaffleSlabDesign.kt","WaffleHeadCalc.kt","WaffleRibCalc.kt","StrapFootingDesign.kt"}
space = [os.path.join(dp, f) for r in roots for dp, _, fs in os.walk(r)
         for f in fs if f.endswith(".kt") and f not in BLACK]
files = [os.path.join(repo, s) for s in seeds]
files += [sdir + "/android/os/Parcelable.kt", sdir + "/kotlinx/parcelize/Parcelize.kt"]
kotlinc = kc + "/kotlinc/bin/kotlinc"
PARCELIZE = re.compile(r"^[ \t]*@Parcelize\b", re.M)
def refuse_parcelize(paths):
    for f in paths:
        if "/_stubs/" in f:
            continue
        try:
            txt = open(f, encoding="utf-8", errors="ignore").read()
        except OSError:
            continue
        if PARCELIZE.search(txt):
            print("REFUSED: %s carries @Parcelize. This harness stubs the annotation, so the"
                  " plugin never runs and a green result would not mean the app compiles."
                  % f[len(repo)+1:], file=sys.stderr)
            sys.exit(3)
refuse_parcelize(files)
for it in range(6):
    p = subprocess.run([kotlinc, "-J-Xmx1200m", "-nowarn", "-cp", jars, "-d", out] + sorted(set(files)),
                       capture_output=True, text=True)
    errs = p.stderr
    # kotlinc 1.9 prints "unresolved reference: Name", 2.0 prints "error: unresolved reference 'name'".
    missing = (set(re.findall(r"unresolved reference: (\w+)", errs))
               | set(re.findall(r"Unresolved reference '(\w+)'", errs))
               | set(re.findall(r"unresolved reference '(\w+)'", errs, re.I)))
    print("iter %d files %d errors %d missing %d" % (it, len(files), errs.count("error:"), len(missing)), file=sys.stderr)
    if not missing:
        break
    added = 0
    for name in sorted(missing):
        pat = re.compile(r"(class|object|interface|typealias|fun|val)\s+" + re.escape(name) + r"\b")
        for f in space:
            if f in files: continue
            if pat.search(open(f, encoding="utf-8", errors="ignore").read()):
                files.append(f); added += 1; break
    refuse_parcelize(files)
    if added == 0:
        print("unresolved with no declaring file: %s" % sorted(missing)[:12], file=sys.stderr); break
for f in sorted(set(files)):
    if "/_stubs/" in f: continue
    print(f[len(repo)+1:])
PY
}


# A subset run is a pre-check, never evidence, and the line that says so has to be on the
# screen every time rather than in a rule someone has to remember. suite_size counts the
# *Test.kt files the tree holds; subset_summary prints what ran, what the tree holds, and the
# selector that produced the difference, as the last line of output.
suite_size() { # repo -> number of *Test.kt files the tree holds, or "unknown"
  local repo="${1:-}"
  [ -n "$repo" ] && [ -d "$repo" ] || { echo "unknown"; return; }
  find "$repo" -name '*Test.kt' -not -path '*/build/*' -not -path '*/.git/*' | wc -l | tr -d ' '
}

subset_summary() { # rc repo selector class...
  local rc="$1" repo="$2" selector="$3"; shift 3
  local ran=$# total names
  total="$(suite_size "$repo")"
  names="$(printf '%s\n' "$@" | sed 's/.*\.//' | paste -sd, -)"
  if [ "$total" = "unknown" ]; then
    printf 'harness: subset run - %d class(es): %s; tree size unknown (set HARNESS_REPO to the repo); selector: %s. Not evidence - evidence is a CI run on the exact head.\n' \
      "$ran" "$names" "$selector"
  else
    printf 'harness: subset run - %d of %s test classes: %s; %s not run; selector: %s. Not evidence - evidence is a CI run on the exact head.\n' \
      "$ran" "$total" "$names" "$((total - ran))" "$selector"
  fi
  return "$rc"
}

test() { # outdir class...
  local out="$1"; shift
  local rc=0
  "$JAVA_BIN" -cp "$out:$STDLIB:$JARS" org.junit.runner.JUnitCore "$@" || rc=$?
  subset_summary "$rc" "${HARNESS_REPO:-}" \
    "${HARNESS_SELECTOR:-explicit class list on the command line}" "$@"
}

resources() { # repo
  python3 "$(dirname "$0")/resource_xml_check.py" "$1"
}

beam() { # repo [outdir]
  local repo="$1" out="${2:-/tmp/harness-out/beam}"
  rm -rf "$out"
  resources "$repo" || exit 3
  # The beam slice: the two engines and what they need, plus the two test classes. InputGuard is
  # in it because the engines validate through it, and it reaches LocaleHelper, which is why the
  # Android stubs exist; CodeProvisions and UtilizationBearing arrived with `closure`.
  compile "$repo" "$out" \
    app/src/main/java/com/civileg/app/domain/calculations/InputGuard.kt \
    app/src/main/java/com/civileg/app/utils/LocaleHelper.kt \
    app/src/main/java/com/civileg/app/domain/calculations/aci/ACIBeam.kt \
    app/src/main/java/com/civileg/app/domain/calculations/sbc/SBCBeam.kt \
    app/src/main/java/com/civileg/app/domain/calculations/base/BeamDesign.kt \
    app/src/main/java/com/civileg/app/domain/calculations/base/SlabSupportCondition.kt \
    app/src/main/java/com/civileg/app/domain/calculations/beam/BeamBarLayout.kt \
    app/src/main/java/com/civileg/app/domain/calculations/beam/BeamRowFit.kt \
    app/src/main/java/com/civileg/app/domain/calculations/beam/RcDevelopmentLength.kt \
    core/calculations/src/main/kotlin/com/civileg/app/domain/entities/BeamEntities.kt \
    core/calculations/src/main/kotlin/com/civileg/app/domain/entities/CodeProvisions.kt \
    core/calculations/src/main/kotlin/com/civileg/app/domain/entities/CodeReference.kt \
    core/calculations/src/main/kotlin/com/civileg/app/domain/entities/ColumnEntities.kt \
    core/calculations/src/main/kotlin/com/civileg/app/domain/entities/CommonEntities.kt \
    core/calculations/src/main/kotlin/com/civileg/app/domain/entities/DesignCode.kt \
    core/calculations/src/main/kotlin/com/civileg/app/domain/entities/LoadCombination.kt \
    core/calculations/src/main/kotlin/com/civileg/app/domain/entities/RebarInventory.kt \
    core/calculations/src/main/kotlin/com/civileg/app/domain/entities/ReinforcementResult.kt \
    core/calculations/src/main/kotlin/com/civileg/app/domain/entities/UtilizationBearing.kt \
    app/src/test/java/com/civileg/app/domain/calculations/aci/ACIBeamTest.kt \
    app/src/test/java/com/civileg/app/domain/calculations/sbc/SBCBeamTest.kt
  # Add app/src/test/java/com/civileg/app/domain/calculations/beam/BeamDesignCodePinsTest.kt
  # once that branch is on master; it is not there yet, and a missing seed file fails the compile.
  echo "--- running"
  HARNESS_REPO="$repo"
  HARNESS_SELECTOR="fixed class list in the beam target"
  test "$out" com.civileg.app.domain.calculations.aci.ACIBeamTest \
               com.civileg.app.domain.calculations.sbc.SBCBeamTest
}

cmd="${1:-}"; shift || true
case "$cmd" in
  setup)   setup ;;
  compile) compile "$@" ;;
  closure) closure "$@" ;;
  test)    test "$@" ;;
  resources) resources "$@" ;;
  beam)    beam "$@" ;;
  *) sed -n '2,/^set -uo/p' "$0" | head -n -1; exit 1 ;;
esac
