#!/usr/bin/env bash
#
# Type-check the steel engine cluster with the project's own Kotlin compiler, without Android.
#
#   ./typecheck-steel-engines.sh <repo-root> [<work-dir>]
#
# Exit 0: no compiler errors. Exit 1: errors (they are printed, one per line, as "file:line:col: error: ...").
# Exit 2: the compiler could not be fetched, or a file in the list is missing.
#
# What this proves: the listed Kotlin files resolve against each other and type-check under Kotlin 2.4.21.
# What it does NOT prove: that the app builds. Android-specific pieces are stubbed (see stubs below), the
# kotlin-parcelize compiler plugin is not run, and the Compose screens are not in the set. Treat it as a fast
# pre-push net for the engine files, not as a substitute for CI.
#
# The Parcelize gap is closed as far as it can be without the plugin: a @Parcelize class the plugin would reject is
# refused by tools/harness/parcelize_check.py before the compiler runs, so a green exit here no longer hides one. A
# @Parcelize file that passes that check is still only checked for resolution and types, not for parcelability.
#
# Why it lives in tools/one-shots and not tools/guards: it is not a CI gate and it is not wired into
# guards.yml. It is a net a person runs before a push, and it needs a Kotlin compiler it fetches itself.
#
# THE FILE LIST IS CLOSED. It was built by starting from SteelConnectionDesign.kt and adding only the file
# each unresolved reference named, until it compiled. Add a file when an error names it, never because it
# looks related: a set built by resemblance pulls in Compose screens and the whole app, and then the compiler
# dies inside its own analyzer instead of reporting errors, which reads as a pass to anyone watching the exit
# code.
#
# TWO STUB DETAILS THAT MATTER. Parcelable is an empty interface on purpose: with no members, the @Parcelize
# classes compile without the parcelize compiler plugin, which is the only reason any of this works
# off-Android. And RawValue needs its TYPE target or the annotation is rejected where it is used.
#
# THREE EXIT CODES, AND THE ONE THAT MATTERS. 0 only when the compiler exited 0 AND produced classes. 1 for
# compiler errors or a crash. 2 for a setup problem. A non-zero compiler exit with no "error:" lines is a
# crash and is reported as one, with the head of its log - never as OK. The first version of this script read
# a crash as a pass, and it was found while writing up the result rather than before it. That is the fifth
# time in one day the same shape appeared in this repository: a check whose absence looks like success.
#
set -u

REPO=${1:-}
WORK=${2:-}
if [ -z "$REPO" ]; then
    echo "usage: $0 <repo-root> [<work-dir>]" >&2
    exit 2
fi
if [ ! -d "$REPO" ]; then
    echo "not a directory: $REPO" >&2
    exit 2
fi
REPO=$(cd "$REPO" && pwd)
WORK=${WORK:-$(mktemp -d "${TMPDIR:-/tmp}/steel-typecheck.XXXXXX")}
mkdir -p "$WORK/stubs" "$WORK/classes"

# ---------------------------------------------------------------------------
# 1. The compiler. Pinned to the version the project builds with
#    (gradle/libs.versions.toml: kotlin = "2.4.21"). A 1.x compiler is a different generation and dies in the
#    analyzer on 2.x sources with a stack trace rather than an error list, which reads as a pass.
# ---------------------------------------------------------------------------
KOTLIN_VERSION=2.4.21
KC_HOME=${KC_HOME:-${TMPDIR:-/tmp}/kotlin-compiler-$KOTLIN_VERSION}
if [ ! -x "$KC_HOME/kotlinc/bin/kotlinc" ]; then
    echo "fetching kotlinc $KOTLIN_VERSION into $KC_HOME ..." >&2
    URL="https://github.com/JetBrains/kotlin/releases/download/v$KOTLIN_VERSION/kotlin-compiler-$KOTLIN_VERSION.zip"
    if ! curl -sSL -o "$KC_HOME.zip" "$URL"; then
        echo "could not download $URL" >&2
        exit 2
    fi
    mkdir -p "$KC_HOME"
    if ! unzip -q -o "$KC_HOME.zip" -d "$KC_HOME"; then
        echo "could not unzip $KC_HOME.zip" >&2
        exit 2
    fi
fi
KOTLINC="$KC_HOME/kotlinc/bin/kotlinc"
echo "compiler: $("$KOTLINC" -version 2>&1 | head -1)"

# ---------------------------------------------------------------------------
# 2. The stubs. Four files, flat, because kotlinc reads the package from the file.
#    Parcelable is an EMPTY interface on purpose: with no members, the @Parcelize classes compile without the
#    parcelize compiler plugin, which is the only reason this works off-Android.
# ---------------------------------------------------------------------------
cat > "$WORK/stubs/Parcelable.kt" <<'STUB'
package android.os
interface Parcelable
STUB

cat > "$WORK/stubs/Parcelize.kt" <<'STUB'
package kotlinx.parcelize
@Target(AnnotationTarget.CLASS)
annotation class Parcelize
STUB

cat > "$WORK/stubs/RawValue.kt" <<'STUB'
package kotlinx.parcelize
@Target(AnnotationTarget.TYPE)
annotation class RawValue
STUB

# Same package and same four entry points as the real object, which reads an Android Context.
cat > "$WORK/stubs/LocaleHelper.kt" <<'STUB'
package com.civileg.app.utils
object LocaleHelper {
    fun isArabic(): Boolean = true
    fun text(ar: String, en: String): String = if (isArabic()) ar else en
    fun pickLanguage(text: String): String = text
    fun errorText(arPrefix: String, enPrefix: String, detail: String?): String =
        text(arPrefix, enPrefix) + pickLanguage(detail.orEmpty())
}
STUB

# ---------------------------------------------------------------------------
# 3. The file list. Closed on purpose: this is the steel engine cluster - the connection design, the three code
#    engines and the entities they share - which is the set that has produced every compile error found so far.
#    Add a file only when a compile error names it.
# ---------------------------------------------------------------------------
FILES=(
    app/src/main/java/com/civileg/app/domain/calculations/InputGuard.kt
    app/src/main/java/com/civileg/app/domain/calculations/WarningText.kt
    app/src/main/java/com/civileg/app/domain/calculations/FlatSlabText.kt
    app/src/main/java/com/civileg/app/domain/calculations/ecp/SteelConnectionDesign.kt
    app/src/main/java/com/civileg/app/domain/calculations/ecp/EcpFilletWeld.kt
    app/src/main/java/com/civileg/app/domain/calculations/ecp/EcpGradeBridge.kt
    app/src/main/java/com/civileg/app/domain/calculations/ecp/EcpSteelStrength.kt
    app/src/main/java/com/civileg/app/domain/calculations/ecp/SteelDesignEngine.kt
    app/src/main/java/com/civileg/app/domain/calculations/ecp/SteelBasePlateDesign.kt
    app/src/main/java/com/civileg/app/domain/calculations/aci/AISCSteelDesignEngine.kt
    app/src/main/java/com/civileg/app/domain/calculations/sbc/SBCSteelDesignEngine.kt
    core/calculations/src/main/kotlin/com/civileg/app/domain/entities/SteelEntities.kt
    core/calculations/src/main/kotlin/com/civileg/app/domain/entities/CodeReference.kt
    core/calculations/src/main/kotlin/com/civileg/app/domain/entities/DesignCode.kt
    core/calculations/src/main/kotlin/com/civileg/app/domain/entities/CodeProvisions.kt
    core/calculations/src/main/kotlin/com/civileg/app/domain/entities/CommonEntities.kt
    core/calculations/src/main/kotlin/com/civileg/app/domain/entities/UtilizationBearing.kt
)

SOURCES=()
for f in "${FILES[@]}"; do
    if [ ! -f "$REPO/$f" ]; then
        echo "missing file: $f" >&2
        exit 2
    fi
    SOURCES+=("$REPO/$f")
done

# The Parcelize plugin does not run here either: the stub below is a bare annotation, so a @Parcelize class whose
# fields the plugin would reject compiles green and fails at compileDebugKotlin in the app build. The beam harness
# already refuses that case through tools/harness/parcelize_check.py; this one-shot runs the same check over the same
# list instead of growing a second opinion about what the plugin accepts. A refusal is a setup answer, not a compiler
# error, so it exits 2 with the reason: this harness cannot prove that file compiles, and only a real build can.
if ! python3 "$(dirname "$0")/../harness/parcelize_check.py" "$REPO" "${SOURCES[@]}"; then
    echo "refusing: this list carries a @Parcelize class the real plugin would reject; it needs a real build, not this harness" >&2
    exit 2
fi

# ---------------------------------------------------------------------------
# 4. Compile. No -classpath: every symbol this set needs is either in the list or in the stubs, so there are no
#    jars to fetch and nothing to keep in sync with the build.
# ---------------------------------------------------------------------------
echo "files: ${#SOURCES[@]} sources + 4 stubs"
LOG="$WORK/compiler.log"
"$KOTLINC" "${SOURCES[@]}" "$WORK"/stubs/*.kt -d "$WORK/classes" > "$LOG" 2>&1
RC=$?

ERRORS=$(grep -c "error:" "$LOG" || true)
grep "error:" "$LOG" | sed "s|$REPO/||"

# A crash must never read as a pass. kotlinc exits non-zero when it reports errors; it also exits non-zero when it
# dies in the analyzer, and in that case the log carries a stack trace and no "error:" lines. Both are failures,
# and they are reported differently so the reader knows which one they have.
if [ "$RC" -ne 0 ] && [ "$ERRORS" -eq 0 ]; then
    echo "FAIL: the compiler exited $RC without reporting any error - it crashed. First lines of its log:"
    head -12 "$LOG" | sed 's/^/    /'
    exit 1
fi
if [ "$ERRORS" -ne 0 ]; then
    echo "FAIL: $ERRORS compiler error(s)"
    exit 1
fi
CLASSES=$(find "$WORK/classes" -name '*.class' | wc -l | tr -d ' ')
if [ "$CLASSES" -eq 0 ]; then
    echo "FAIL: the compiler exited 0 but produced no classes - treat as failure"
    exit 1
fi
echo "OK: 0 compiler errors, $CLASSES classes"
