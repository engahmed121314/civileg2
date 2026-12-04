#!/usr/bin/env bash
# Preserve instrumentation status and extract debug-app-owned files directly.
set +e
./gradlew connectedFreeDebugAndroidTest -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true -Pandroid.testInstrumentationRunnerArguments.class=com.civileg.app.SweepHubsShardTest -Pandroid.testInstrumentationRunnerArguments.sweepBaseSha=68a106a5 --no-daemon
TEST_EXIT=$?
DIAG=app/build/drawing-samples/sweep/diag
mkdir -p "$DIAG"
pip install --user Pillow > "$DIAG/pip.log" 2>&1
command -v ffmpeg > "$DIAG/ffmpeg.txt" 2>&1 || sudo apt-get install -y ffmpeg > "$DIAG/apt.log" 2>&1
bash tools/ci/sweep-launch/launch_trace.sh app/build/drawing-samples/sweep/launch 68a106a5 > "$DIAG/launch-run.log" 2>&1
adb logcat -d -b all > "$DIAG/logcat.txt" 2>&1
grep -E "ANR in|am_anr|Input dispatching timed out|Skipped [0-9]+ frames|Davey|Blocked main thread|Choreographer" "$DIAG/logcat.txt" > "$DIAG/logcat-grep.txt"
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
exit 0
if [ "$DRAWING_PULL_EXIT" -ne 0 ] || [ "$DRAWING_UNPACK_EXIT" -ne 0 ]; then exit 1; fi
if [ "$TOOLBOX_PULL_EXIT" -ne 0 ] || [ "$TOOLBOX_UNPACK_EXIT" -ne 0 ]; then exit 1; fi
for tool in calculator converter level ruler; do
  for orientation in portrait landscape; do
    test -s "app/build/toolbox-samples/$tool-$orientation.png" || exit 1
  done
done
test -s app/build/drawing-samples/stair/design-page.png && test -s app/build/drawing-samples/stair/exported-report.pdf
