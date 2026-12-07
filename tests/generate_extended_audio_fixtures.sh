#!/usr/bin/env bash
set -euo pipefail
dir=app/src/androidTest/assets/musicday-formats
mkdir -p "$dir"
make_tone() {
  ffmpeg -hide_banner -loglevel error -y -f lavfi -i 'sine=frequency=440:sample_rate=44100:duration=3' -vn -map_metadata -1 "$@"
}
make_tone -c:a pcm_s16le "$dir/tone.wav"
make_tone -c:a aac -b:a 96k "$dir/tone.m4a"
make_tone -c:a aac -b:a 96k -f adts "$dir/tone.aac"
make_tone -c:a aac -b:a 64k -f 3gp "$dir/tone.3gp"
make_tone -c:a aac -b:a 96k -f ipod "$dir/tone.m4r"
make_tone -c:a alac "$dir/tone-alac.m4a"
make_tone -c:a ac3 -b:a 128k "$dir/tone.ac3"
