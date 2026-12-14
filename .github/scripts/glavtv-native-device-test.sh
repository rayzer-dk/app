#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../../GlavTV_Next"
dest="$PWD/app/build/php86-device-diagnostics"
mkdir -p "$dest"
adb logcat -c
collect() {
    adb logcat -d -b all -v threadtime > "$dest/logcat.txt" 2>&1 || true
    grep -E "GlavTVPhp86|GlavTVNative|Fatal|PHP (Warning|Fatal)|Zygote.*exited" "$dest/logcat.txt" > "$dest/php-startup.txt" || true
    cat "$dest/php-startup.txt"
}
trap collect EXIT
gradle --no-daemon :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.glavtvnext.player.NativePhp86RuntimeTest,com.glavtvnext.player.PlaybackSmokeTest#realOpenFilmPlayback \
  -Pandroid.testInstrumentationRunnerArguments.php86Native=true \
  -Pandroid.testInstrumentationRunnerArguments.php86Profile="${PHP86_PROFILE:-minimal}"
