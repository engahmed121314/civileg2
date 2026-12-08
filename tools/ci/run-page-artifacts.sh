#!/usr/bin/env bash
# One page's device artifacts: run PageArtifactTest for one page id on the connected emulator, pull
# everything the test wrote out of the app, and check the three files a page needs before it can be
# called done: the screenshot, the PDF the page exports, and the DXF drawing.
#
# Used by .github/workflows/page-artifacts.yml; also runnable by hand where an emulator is up:
#   bash tools/ci/run-page-artifacts.sh stair
#
# Exit codes, because the workflow retries on 3 only:
#   0  the test passed and the screenshot, the PDF and the DXF are all in the artifact folder
#   2  the test ran and wrote files, but the page is not complete: read result.txt and the dumps
#   3  nothing usable came back: the emulator, the build or the install failed before the test wrote
set -uo pipefail

PAGE="${1:?usage: run-page-artifacts.sh <page>}"
CLASS="com.civileg.app.PageArtifactTest"
OUT="app/build/page-artifacts/$PAGE"
REPORT="app/build/reports/androidTests"
# Both are this attempt's output only: a stale report from an earlier attempt would make a dead
# emulator look like a test that ran, and the retry is keyed on that difference.
rm -rf "$OUT" "$REPORT"
mkdir -p "$OUT"

./gradlew connectedFreeDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class="$CLASS" \
  -Pandroid.testInstrumentationRunnerArguments.pageArtifact="$PAGE" \
  -Pandroid.testInstrumentationRunnerArguments.pageArtifactSha="${GITHUB_SHA:-unknown}" \
  -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true \
  --no-daemon
TEST_EXIT=$?

# The real application id, never an assumed suffix.
PACKAGE=""
if [ -f app/build/outputs/apk/free/debug/output-metadata.json ]; then
  PACKAGE=$(python3 -c 'import json;print(json.load(open("app/build/outputs/apk/free/debug/output-metadata.json"))["applicationId"])' 2>/dev/null || true)
fi

if [ -n "$PACKAGE" ]; then
  # The page folder the test writes: files/drawing-samples/page/<page>.
  adb exec-out run-as "$PACKAGE" tar -C "files/drawing-samples/page/$PAGE" -cf - . > "$OUT/pull.tar" 2>/dev/null
  tar -xf "$OUT/pull.tar" -C "$OUT" 2>/dev/null
  # The files as the app wrote them, so a case that failed before copying still leaves the PDF and the DXF.
  adb exec-out run-as "$PACKAGE" tar -C "/storage/emulated/0/Android/data/$PACKAGE/files/Documents" -cf - . > "$OUT/app-documents.tar" 2>/dev/null
  if [ -s "$OUT/app-documents.tar" ]; then
    mkdir -p "$OUT/app-documents"
    tar -xf "$OUT/app-documents.tar" -C "$OUT/app-documents" 2>/dev/null
  fi
  rm -f "$OUT/pull.tar" "$OUT/app-documents.tar"
fi

MISSING=""
for f in 01-page.png 02-report.pdf 03-drawing.dxf; do
  [ -s "$OUT/$f" ] || MISSING="$MISSING $f"
done

RAN=0
if [ -d "$REPORT" ] && [ -n "$(ls -A "$REPORT" 2>/dev/null)" ]; then RAN=1; fi
if [ "$TEST_EXIT" -eq 0 ] && [ -z "$MISSING" ]; then
  EXIT_CODE=0
elif [ "$RAN" -eq 0 ]; then
  EXIT_CODE=3
else
  EXIT_CODE=2
fi

{
  echo "page=$PAGE"
  echo "version_name=$(sed -n 's/^version_name=//p' "$OUT/manifest.txt" 2>/dev/null | head -1)"
  echo "build_sha=$(sed -n 's/^sha=//p' "$OUT/manifest.txt" 2>/dev/null | head -1)"
  echo "test_exit=$TEST_EXIT"
  echo "exit=$EXIT_CODE"
  echo "missing=${MISSING:-none}"
  echo "package=${PACKAGE:-unknown}"
  echo "ci_sha=${GITHUB_SHA:-unknown}"
  for f in "$OUT"/*; do
    [ -f "$f" ] && echo "file=$(basename "$f") bytes=$(stat -c%s "$f")"
  done
} > "$OUT/result.txt"

if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
  {
    echo "## Page artifacts: $PAGE"
    echo ""
    echo "| file | bytes |"
    echo "|------|-------|"
    for f in "$OUT"/*; do
      [ -f "$f" ] && echo "| $(basename "$f") | $(stat -c%s "$f") |"
    done
    echo ""
    echo "exit=$EXIT_CODE missing=${MISSING:-none}"
  } >> "$GITHUB_STEP_SUMMARY"
fi

if [ -n "$MISSING" ]; then
  echo "::error::page $PAGE produced no:$MISSING"
fi
exit "$EXIT_CODE"
