#!/usr/bin/env bash
set -euo pipefail
mkdir -p app/build/device-audit
out=app/build/device-audit
pkg=com.glavtvnext.player
adb shell getprop ro.build.version.sdk > "$out/api.txt"
adb shell wm size > "$out/display.txt"
adb shell dumpsys uimode > "$out/uimode.txt"
# connectedDebugAndroidTest uninstalls its target APK when the test run finishes.
shopt -s nullglob
apks=(app/build/outputs/apk/debug/*.apk)
test "${#apks[@]}" -eq 1
adb install -r "${apks[0]}" > "$out/install.txt"
adb shell am start -W -n "$pkg/.MainActivity" > "$out/start.txt"
grep -q 'Status: ok' "$out/start.txt"
sleep 5
adb shell dumpsys meminfo "$pkg" > "$out/foreground-memory.txt"
adb shell dumpsys cpuinfo > "$out/foreground-cpu.txt"
adb exec-out screencap -p > "$out/foreground.png"
adb shell input keyevent KEYCODE_HOME
sleep 15
adb shell dumpsys meminfo "$pkg" > "$out/background-memory.txt"
adb shell dumpsys cpuinfo > "$out/background-cpu.txt"
adb shell dumpsys activity services "$pkg" > "$out/background-services.txt"
adb shell am force-stop "$pkg"
adb shell pidof "$pkg" > "$out/after-force-stop.txt" || true
test ! -s "$out/after-force-stop.txt"
