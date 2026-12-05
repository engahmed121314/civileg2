#!/usr/bin/env bash
# Preserve instrumentation status and extract debug-app-owned files directly.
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
  # export worked. It runs with the workflow_dispatch shard "excluded" (the excluded-set run); a green default run means
  # everything except this set, a green excluded run means this set.
  RUNNER_ARGS="-Pandroid.testInstrumentationRunnerArguments.notClass=${SWEEP_CLASSES},com.civileg.app.TankSampleUiTest"
fi
if [ -n "${SWEEP_SHARD:-}" ]; then
  RUNNER_ARGS="$RUNNER_ARGS -Pandroid.testInstrumentationRunnerArguments.sweepShard=${SWEEP_SHARD}"
  echo "sweep shard ${SWEEP_SHARD}"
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
# Read the actual variant application id, never assume a suffix.
PACKAGE=$(python3 -c 'import json; print(json.load(open("app/build/outputs/apk/free/debug/output-metadata.json"))["applicationId"])')
if [ -z "$PACKAGE" ]; then exit 1; fi
adb shell pm list packages | grep -F "$PACKAGE" || exit 1
adb shell run-as "$PACKAGE" id || exit 1
# A shard writes only the sample folders its own classes touch: the excluded set (Tank) writes drawing samples - the
# report PDFs and the DXF it copies into files/drawing-samples/tank - and no toolbox samples; a toolbox shard is the
# reverse. Pull a folder only when the run created it, so an absent folder is that shard's normal state, not a failure.
# Pulling an absent folder failed the job after green tests, and skipping the pull for a whole shard threw away the
# samples that shard did write, which is the evidence the shard exists to produce.
pull_samples() { # $1: folder under the app's files dir; leaves PULL_EXIT and UNPACK_EXIT
  PULL_EXIT=0
  UNPACK_EXIT=0
  if ! adb shell run-as "$PACKAGE" test -d "files/$1"; then
    echo "no files/$1 in this run"
    return 0
  fi
  mkdir -p "app/build/$1"
  adb exec-out run-as "$PACKAGE" tar -C "files/$1" -cf - . > "app/build/$1.tar"
  PULL_EXIT=$?
  tar -xf "app/build/$1.tar" -C "app/build/$1"
  UNPACK_EXIT=$?
}
pull_samples drawing-samples
DRAWING_PULL_EXIT=$PULL_EXIT
DRAWING_UNPACK_EXIT=$UNPACK_EXIT
pull_samples toolbox-samples
TOOLBOX_PULL_EXIT=$PULL_EXIT
TOOLBOX_UNPACK_EXIT=$UNPACK_EXIT
if [ "$TEST_EXIT" -ne 0 ]; then exit "$TEST_EXIT"; fi
if [ "$DRAWING_PULL_EXIT" -ne 0 ] || [ "$DRAWING_UNPACK_EXIT" -ne 0 ]; then exit 1; fi
if [ "$TOOLBOX_PULL_EXIT" -ne 0 ] || [ "$TOOLBOX_UNPACK_EXIT" -ne 0 ]; then exit 1; fi
# The full sample set only exists on a full run; a single shard writes its own folder and is judged on its index.
if [ -z "${SWEEP_SHARD:-}" ]; then
  for tool in calculator converter level ruler; do
    for orientation in portrait landscape; do
      test -s "app/build/toolbox-samples/$tool-$orientation.png" || exit 1
    done
  done
  test -s app/build/drawing-samples/stair/design-page.png && test -s app/build/drawing-samples/stair/exported-report.pdf
fi
