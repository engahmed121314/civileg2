#!/usr/bin/env bash
# Cold-start launch trace. Run on the CI host that has adb, ffmpeg, python3 + Pillow. Does not touch app code.
# usage: launch_trace.sh <out_dir> [base_sha]
# Not an instrumentation test on purpose: force-stopping the app from inside its own test process kills the test.
set -u
OUT="${1:-launch-trace}"; SHA="${2:-unknown}"; PKG=com.civileg.app
mkdir -p "$OUT"
adb shell am force-stop "$PKG"
adb shell input keyevent KEYCODE_HOME; sleep 1.5
adb shell rm -f /sdcard/launch.mp4
adb shell screenrecord --time-limit 14 --bit-rate 8000000 /sdcard/launch.mp4 &
REC=$!
sleep 1.2
START_MS=$(date +%s%3N)
adb shell am start -W -n "$PKG/.MainActivity" > "$OUT/am_start.txt" 2>&1
sleep 10
wait $REC 2>/dev/null
adb pull /sdcard/launch.mp4 "$OUT/launch.mp4" >/dev/null
echo "am_start_issued_at_ms=$START_MS" > "$OUT/run.txt"; echo "base_sha=$SHA" >> "$OUT/run.txt"
python3 "$(dirname "$0")/analyze_launch.py" "$OUT/launch.mp4" "$OUT/frames" launch_trace "$SHA"
