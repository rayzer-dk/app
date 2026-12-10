# NexPlay device verification matrix

Run Lite and Compat separately on a physical Android phone (including OnePlus 15), an Android tablet and Android TV/Google TV. Record OS, chipset, app version, codec, resolution, screen state and elapsed test duration. Use the same non-DRM test clips and compare identical conditions.

| Case | Expected |
|---|---|
| Idle library | No continuous folder scans; no active video or audio decoder |
| Playback H.264 / HEVC / AV1 / AAC | Hardware decoder when supported; no unexplained dropped frames |
| Unsupported container / codec | Compat switches to VLC once; Media3 playback stops |
| Home, both toggles off | Pauses; Media3 stops decoding |
| Screen lock, background audio on | Media3 audio continues; video disabled; notification controls |
| Home, PiP on | Video remains visible; no UI polling loop |
| Close file / remove task | Playback stops; no playing session or foreground service retained |
| Android TV launcher | Appears in launcher; D-pad focus visible; no touchscreen required |
| TV navigation | Browse, select, play/pause, seek, subtitles, settings and back with D-pad |
| Rotation and tablet | No lost player state; no overlap, clipped controls or navigation issues |
| Compat | Check native decoder and 16 KB page-size device support separately |

Capture CPU/RAM, media codecs and services during baseline, playback, screen lock and 60 seconds after close:
`adb shell dumpsys meminfo dk.rayzer.nexplay`
`adb shell dumpsys cpuinfo`
`adb shell dumpsys activity services dk.rayzer.nexplay`
`adb shell dumpsys media.codec`
`adb shell dumpsys media_session`
`adb shell dumpsys batterystats`
Use the .compat package for Compat. Capture Perfetto traces for sustained playback and UI frame pacing. Do not equate APK size with RAM consumption or claim energy savings before measurement.

Status: static source review only; device metrics not yet collected. TV picker availability is device-specific.
