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
trap 'adb logcat -d -s MusicDayZ3:I MusicDayCatalog:I SonoraProvider:D ExoPlayerImplInternal:E > z3-native-diagnostics.txt || true' EXIT
adb install -r -t "$APP"
adb install -r -t "$TEST"
adb shell pm list instrumentation | grep -F 'dk.musicday.app.test/androidx.test.runner.AndroidJUnitRunner'
# Run every check even if a previous one fails, preserving the release gate.
failed=0
run_check() {
  local class="$1" report="$2" count="$3"
  if ! adb shell am instrument -w -e class "dk.musicday.app.$class" dk.musicday.app.test/androidx.test.runner.AndroidJUnitRunner | tee "$report"; then failed=1; fi
  local marker="^OK \($count tests?\)[[:space:]]*$"
  if ! grep -Eq "$marker" "$report" || grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED|Process crashed' "$report"; then
    failed=1
  fi
}
run_check AppVersionTest app-version.txt 1
run_check SearchResetTest search-reset.txt 3
run_check CompactPlayerTest compact-player.txt 2
run_check NativeOnlyPlaybackTest native-only.txt 1
run_check DownloadStorageTest download-storage.txt 1
run_check RadioBrowserAcceptanceTest radio-browser.txt 2
run_check LibraryCollectionsTest library-collections.txt 6
adb pull /sdcard/Android/data/dk.musicday.app/files/musicday-favorites.png favorites-ui.png || true
run_check ProviderNetworkAdapterTest provider-adapter-test.txt 7
run_check EasyAppsContractTest easyapps-contract.txt 7
run_check EasyAppsLiveTest easyapps-live.txt 2
run_check EasyAppsOfflineTest easyapps-offline.txt 2
run_check Z3LiveCatalogTest native-instrumentation.txt 1
run_check NativePlaybackTest native-playback.txt 1
run_check MusicLoudnessAudioProcessorTest music-loudness-processor.txt 2
run_check LocalAudioFormatsTest local-audio-formats.txt 5
run_check RemoteAudioAcceptanceTest remote-audio.txt 1
run_check ProviderPlaybackAcceptanceTest provider-playback.txt 3
exit "$failed"
