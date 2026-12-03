#!/usr/bin/env bash
set -euo pipefail

# The application and instrumentation APKs were assembled in the preceding
# Gradle step. Execute the same AndroidJUnitRunner directly, without resolving
# extra Gradle UTP host plugins after the emulator has started.
APP=app/build/outputs/apk/debug/app-debug.apk
TEST=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
test -s "$APP"
test -s "$TEST"
adb wait-for-device
trap 'adb logcat -d -s MusicDayZ3:I > z3-native-diagnostics.txt || true' EXIT
adb install -r -t "$APP"
adb install -r -t "$TEST"
adb shell pm list instrumentation | grep -F 'dk.musicday.app.test/androidx.test.runner.AndroidJUnitRunner'
# Some instrumentation failures do not propagate through adb's exit code.
# Require the actual success marker and reject a zero-test or failed run.
adb shell am instrument -w -e class dk.musicday.app.Z3LiveCatalogTest dk.musicday.app.test/androidx.test.runner.AndroidJUnitRunner | tee native-instrumentation.txt
grep -Eq '^OK \(1 test\)[[:space:]]*$' native-instrumentation.txt
if grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED|Process crashed' native-instrumentation.txt; then
  exit 1
fi

# Verify actual playback of a generated, original local WAV through the app's MediaSession.
adb shell am instrument -w -e class dk.musicday.app.NativePlaybackTest dk.musicday.app.test/androidx.test.runner.AndroidJUnitRunner | tee native-playback.txt
grep -Eq '^OK \(1 test\)[[:space:]]*$' native-playback.txt
if grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED|Process crashed' native-playback.txt; then exit 1; fi

# Mandatory real same-provider playback, not a local tone or an alternative catalog.
adb shell am instrument -w -e class dk.musicday.app.ProviderPlaybackAcceptanceTest dk.musicday.app.test/androidx.test.runner.AndroidJUnitRunner | tee provider-playback.txt
grep -Eq '^OK \\(2 tests\\)[[:space:]]*$' provider-playback.txt
if grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED|Process crashed' provider-playback.txt; then exit 1; fi
