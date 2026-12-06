#!/usr/bin/env bash
# Preserve instrumentation status and extract debug-app-owned files directly.
set +e
./gradlew connectedFreeDebugAndroidTest -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true --no-daemon
TEST_EXIT=$?
# Logcat is the only record of why a run died. The emulator is torn down when this script returns and the
# workflow uploads no device log, so three failures in a row could not be diagnosed from the artifact set.
# Capture it first, before any of the pulls below can exit the script.
mkdir -p app/build/device-logcat
adb logcat -d -v threadtime > app/build/device-logcat/logcat.txt 2>/dev/null
adb logcat -d -b crash -v threadtime > app/build/device-logcat/crash.txt 2>/dev/null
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
for tool in calculator converter level ruler; do
  for orientation in portrait landscape; do
    test -s "app/build/toolbox-samples/$tool-$orientation.png" || exit 1
  done
done
test -s app/build/drawing-samples/stair/design-page.png && test -s app/build/drawing-samples/stair/exported-report.pdf

# Flat slab page evidence: the samples this page must produce, or the run fails.
for f in \
  flatslab/case1-ecp-result.txt flatslab/case1-ecp-viewall.png flatslab/case1-ecp-defaults.txt \
  flatslab/case1-ecp.pdf flatslab/case1-ecp-pdf.txt \
  flatslab/case2-ecp-result.txt flatslab/case2-ecp-viewall.png flatslab/case2-ecp.pdf flatslab/case2-ecp-pdf.txt \
  flatslab/case3-ecp-250.pdf flatslab/case3-ecp-250-pdf.txt \
  flatslab/case3-ecp-300.pdf flatslab/case3-ecp-300-pdf.txt \
  flatslab/case1-sbc-result.txt flatslab/case1-aci-result.txt \
  flatslab/case2-sbc-result.txt flatslab/case2-aci-result.txt \
  flatslab/case3-sbc-result.txt flatslab/case3-aci-result.txt \
  flatslab/case1-ecp-ar-result.txt flatslab/case1-ecp-ar-viewall.png
do
  test -s "app/build/drawing-samples/$f" || { echo "missing flat slab sample: $f"; exit 1; }
done
