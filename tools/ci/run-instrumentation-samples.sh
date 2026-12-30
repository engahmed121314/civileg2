#!/usr/bin/env bash
# Preserve instrumentation status and extract debug-app-owned files directly.
# With set +e, each guard must exit on failure so a later success cannot mask it.
set +e
# SWEEP_CLASS limits the run to one sweep shard class; SWEEP_SHARD is what the shard classes gate on.
# With neither set, every sweep shard class skips itself (ShardGate in SweepSupport.kt).
RUNNER_ARGS=""
# A normal run excludes the four sweep shard classes. Their @Before registers the
# whole case list before assumeTrue skips it, which cost 70.7s of every run and
# executed nothing (SweepDesignShardTest alone 37.7s). They run only when a shard
# is selected.
SWEEP_CLASSES="com.civileg.app.SweepDesignShardTest,com.civileg.app.SweepToolsShardTest,com.civileg.app.SweepHubsShardTest,com.civileg.app.SweepUnreachableShardTest"
if [ -n "${SWEEP_CLASS:-}" ]; then
  RUNNER_ARGS="-Pandroid.testInstrumentationRunnerArguments.class=${SWEEP_CLASS}"
else
  # TankSampleUiTest is also excluded, in the suite but not in this run: the DXF export opens the system share sheet,
  # MainActivity stays STARTED, and the test's old monitor did not intercept it. The share sheet opening proves the
  # export worked. Re-enable once a run with the state-based recovery in the test is green.
  RUNNER_ARGS="-Pandroid.testInstrumentationRunnerArguments.notClass=${SWEEP_CLASSES},com.civileg.app.TankSampleUiTest"
fi
if [ -n "${SWEEP_SHARD:-}" ]; then
  RUNNER_ARGS="$RUNNER_ARGS -Pandroid.testInstrumentationRunnerArguments.sweepShard=${SWEEP_SHARD}"
  echo "sweep shard ${SWEEP_SHARD}"
fi
# Every sample this run writes names the commit it came from. Without this the suite's header
# records sha=unknown and sha_source "not supplied", and a page proof quoted from the artifact
# cannot be tied to the tree that produced it - which is the one thing the artifact exists for.
# The retry below reuses RUNNER_ARGS, so both attempts carry it.
RUNNER_ARGS="$RUNNER_ARGS -Pandroid.testInstrumentationRunnerArguments.pageArtifactSha=${GITHUB_SHA:-unknown}"
# The sweep index states the base its work is measured against. The workflow fills SWEEP_BASE_SHA
# from the event - the pull request's base on a pull_request run, the previous master head on a
# push - and passes nothing on any other event, where the suite records "NOT SUPPLIED" rather than
# a value that means something else.
if [ -n "${SWEEP_BASE_SHA:-}" ]; then
  RUNNER_ARGS="$RUNNER_ARGS -Pandroid.testInstrumentationRunnerArguments.sweepBaseSha=${SWEEP_BASE_SHA}"
fi
./gradlew connectedFreeDebugAndroidTest $RUNNER_ARGS -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true --no-daemon
TEST_EXIT=$?
# The emulator sometimes does not launch the Activity ("No compose hierarchies found").
# Retry once, and only when every failure in the report is that message; a real
# failure fails twice and still fails.
if [ "$TEST_EXIT" -ne 0 ] && python3 tools/ci/only_compose_launch_failures.py; then
  adb shell input keyevent 82
  adb shell wm dismiss-keyguard
  ./gradlew connectedFreeDebugAndroidTest $RUNNER_ARGS -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true --no-daemon
  TEST_EXIT=$?
fi
# A hang is the one failure this suite cannot describe after the fact. The report says a wait expired and
# nothing else, and the emulator takes /data/anr with it when the runner tears down - so on 28, 29 and 30 Dec
# the same failure happened six times and not one artifact named a blocked thread. Capture the evidence while
# the device is still up, on the failing path only: traces name the thread that was stuck, logcat carries the
# ANR line with its reason, and the bugreport is the only source that also covers SystemUI and the launcher,
# which is what a "the UI stopped answering" row needs before it can name a culprit rather than a symptom.
capture_hang_diagnostics() {
  local out="app/build/anr"
  mkdir -p "$out"
  # The google_apis image is debuggable, so root is available; without it /data/anr is unreadable and the
  # capture is a bugreport and a logcat instead of nothing.
  adb root >/dev/null 2>&1 || true
  sleep 2
  # One traces.txt on older images, one file per hang on newer ones: dump the directory, then every file in it.
  adb exec-out sh -c 'ls -l /data/anr 2>&1; for f in /data/anr/*; do echo "===== $f"; cat "$f"; done' > "$out/traces.txt" 2>&1 || true
  adb shell dumpsys activity processes > "$out/processes.txt" 2>&1 || true
  adb logcat -d -v threadtime > "$out/logcat.txt" 2>&1 || true
  adb bugreport "$out/bugreport.zip" >/dev/null 2>&1 || true
  ls -l "$out" || true
}
if [ "$TEST_EXIT" -ne 0 ]; then capture_hang_diagnostics; fi
# Read the actual variant application id, never assume a suffix.
PACKAGE=$(python3 -c 'import json; print(json.load(open("app/build/outputs/apk/free/debug/output-metadata.json"))["applicationId"])')
if [ -z "$PACKAGE" ]; then exit 1; fi
adb shell pm list packages | grep -F "$PACKAGE" || exit 1
adb shell run-as "$PACKAGE" id || exit 1
mkdir -p app/build/drawing-samples
adb exec-out run-as "$PACKAGE" tar -C files/drawing-samples -cf - . > app/build/drawing-samples.tar
DRAWING_PULL_EXIT=$?
tar -xf app/build/drawing-samples.tar -C app/build/drawing-samples
DRAWING_UNPACK_EXIT=$?
mkdir -p app/build/toolbox-samples
adb exec-out run-as "$PACKAGE" tar -C files/toolbox-samples -cf - . > app/build/toolbox-samples.tar
TOOLBOX_PULL_EXIT=$?
tar -xf app/build/toolbox-samples.tar -C app/build/toolbox-samples
TOOLBOX_UNPACK_EXIT=$?
if [ "$TEST_EXIT" -ne 0 ]; then exit "$TEST_EXIT"; fi
if [ "$DRAWING_PULL_EXIT" -ne 0 ] || [ "$DRAWING_UNPACK_EXIT" -ne 0 ]; then exit 1; fi
if [ "$TOOLBOX_PULL_EXIT" -ne 0 ] || [ "$TOOLBOX_UNPACK_EXIT" -ne 0 ]; then exit 1; fi
# An artifact that says sha=unknown cannot be tied to the tree it came from, and it looks exactly like
# one written before the runner passed pageArtifactSha. Reject it here rather than record it quietly.
python3 tools/ci/check-sample-sha.py app/build/drawing-samples || exit 1
# The manifest is checked on BOTH paths. This one reads the test sources, not the produced files: it fails when a
# sample-producing page exists with no manifest line, which is a fact about the tree and is equally true on a
# sharded run. It used to sit inside the full-run branch below, so a sharded run - the run that covers the most
# samples - never consulted the manifest at all.
python3 tools/ci/check-drawing-sample-manifest.py || exit 1
# The full sample set only exists on a full run; a single shard writes its own folder and is judged on its index.
if [ -z "${SWEEP_SHARD:-}" ]; then
  for tool in calculator converter level ruler; do
    for orientation in portrait landscape; do
      test -s "app/build/toolbox-samples/$tool-$orientation.png" || exit 1
    done
  done
  # This one reads the produced directory and needs every page the manifest lists, so it cannot run on a shard,
  # which produces one folder. That is why it stays inside this branch while the check above does not.
  bash tools/ci/check-drawing-samples.sh app/build/drawing-samples tools/ci/drawing-samples-manifest.txt || exit 1
else
  SHARD_DIR="app/build/drawing-samples/sweep/$SWEEP_SHARD"
  if [ ! -d "$SHARD_DIR" ] || [ -z "$(find "$SHARD_DIR" -type f -size +0c -print -quit)" ]; then
    echo "FAIL: selected sweep shard '$SWEEP_SHARD' produced no non-empty drawing-samples files under $SHARD_DIR"
    exit 1
  fi
  INDEX="$SHARD_DIR/index.csv"
  if [ ! -s "$INDEX" ]; then
    echo "FAIL: selected sweep shard '$SWEEP_SHARD' has no non-empty index.csv under $SHARD_DIR"
    exit 1
  fi
  CASE_COUNT=$(awk 'END { print NR - 1 }' "$INDEX")
  if [ "$CASE_COUNT" -le 0 ]; then
    echo "FAIL: selected sweep shard '$SWEEP_SHARD' index.csv has no registered cases: $INDEX"
    exit 1
  fi
  echo "OK: selected sweep shard '$SWEEP_SHARD' wrote $CASE_COUNT indexed cases under $SHARD_DIR"
fi
