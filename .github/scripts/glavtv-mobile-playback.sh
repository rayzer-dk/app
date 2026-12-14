#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../../GlavTV_Next"
if [[ "${GITHUB_EVENT_NAME:-push}" == workflow_dispatch ]]; then
    gradle --no-daemon :app:connectedDebugAndroidTest
else
    gradle --no-daemon :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=com.glavtvnext.player.PlaybackSmokeTest#hls1080,com.glavtvnext.player.PlaybackSmokeTest#hls720,com.glavtvnext.player.PlaybackSmokeTest#hls480,com.glavtvnext.player.PlaybackSmokeTest#hlsFallback480,com.glavtvnext.player.PlaybackSmokeTest#dashAuto,com.glavtvnext.player.PlaybackSmokeTest#ntvActualPlayback,com.glavtvnext.player.PlaybackSmokeTest#realOpenFilmPlayback,com.glavtvnext.player.LegacyBridgeNetworkTest'
fi
bash ../.github/scripts/glavtv-device-audit.sh
