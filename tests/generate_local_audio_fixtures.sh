#!/usr/bin/env bash
set -euo pipefail

repo="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
output="${1:-$repo/app/src/androidTest/assets/musicday-formats}"
command -v ffmpeg >/dev/null || { echo 'FFmpeg is required to generate Android playback fixtures.' >&2; exit 1; }
mkdir -p -- "$output"

generate() {
  local file="$1" codec="$2"
  shift 2
  ffmpeg -nostdin -hide_banner -loglevel error -y \
    -f lavfi -i 'sine=frequency=523.25:sample_rate=48000:duration=3' \
    -map 0:a:0 -c:a "$codec" "$@" "$output/$file"
}

generate tone.mp3 libmp3lame
generate tone.flac flac
generate tone.ogg libvorbis
generate tone.opus libopus
generate tone.mp4 aac -f mp4
