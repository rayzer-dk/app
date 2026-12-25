#!/usr/bin/env bash
set -euo pipefail
APP=app/build/outputs/apk/debug/app-debug.apk
TEST=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
mkdir -p offline-qa-reports
test -s "$APP"
test -s "$TEST"
adb wait-for-device
# Second independent barrier after manifest permission checks in the workflow.
adb shell cmd connectivity airplane-mode enable
adb shell svc wifi disable
adb shell svc data disable
test "$(adb shell settings get global airplane_mode_on | tr -d '\r')" = 1
adb install -r -t "$APP"
adb install -r -t "$TEST"
adb shell pm list instrumentation | grep -F 'dk.musicday.app.test/androidx.test.runner.AndroidJUnitRunner'
failed=0
run_check() {
  local class=$1 count=$2 report="offline-qa-reports/$1.txt"
  if ! adb shell am instrument -w -e class "dk.musicday.app.$class" dk.musicday.app.test/androidx.test.runner.AndroidJUnitRunner | tee "$report"; then failed=1; fi
  if ! grep -Eq "^OK \\($count tests?\\)[[:space:]]*$" "$report" || grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED|Process crashed' "$report"; then
    echo "::error::$class failed or executed unexpected test count"; failed=1
  fi
}
# Explicit allow-list only. Never invoke run_native_catalog_test.sh or a live suite.
run_check ProviderNetworkAdapterTest 9
run_check NativePlaybackTest 1
run_check LocalAudioFormatsTest 13
exit "$failed"
