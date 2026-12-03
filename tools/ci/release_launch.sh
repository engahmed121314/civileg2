#!/usr/bin/env bash
# Installs the minified free RELEASE apk (package com.civileg.app) and runs the same page harness.
set -x
APK=$(ls app/build/outputs/apk/free/release/*.apk | head -1)
adb install -r "$APK"
mkdir -p launch-out
aapt2 dump badging "$APK" 2>/dev/null | grep -E "package:|application-label" > launch-out/badging.txt || true
adb shell dumpsys package com.civileg.app | grep -E "versionName|versionCode" > launch-out/version.txt
python3 tools/ci/standalone_launch.py com.civileg.app launch-out
adb logcat -d -t 600 > launch-out/logcat.txt
exit 0
