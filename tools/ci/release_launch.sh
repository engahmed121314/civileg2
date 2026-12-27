#!/usr/bin/env bash
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

# Installs the minified free RELEASE apk (package com.civileg.app) and runs the same page harness.
set -x
APK=$(ls app/build/outputs/apk/free/release/*.apk | head -1)
adb install -r "$APK"
mkdir -p launch-out
aapt2 dump badging "$APK" 2>/dev/null | grep -E "package:|application-label" > launch-out/badging.txt || true
adb shell dumpsys package com.civileg.app | grep -E "versionName|versionCode" > launch-out/version.txt
python3 tools/ci/standalone_launch.py com.civileg.app launch-out
rc=$?
# The logcat is captured either way: a failed launch is when it is worth reading. The harness's verdict is the
# script's exit status; the unconditional exit 0 this used to end with reported a failed launch as a pass.
adb logcat -d -t 600 > launch-out/logcat.txt
exit $rc
