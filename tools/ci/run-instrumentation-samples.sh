#!/usr/bin/env bash
# preflight: compile instrumentation sources only, run no tests
./gradlew compileFreeDebugAndroidTestKotlin --no-daemon
exit $?
