# NexPlay 0.1.0 — initial Android prototype

Standalone development branch; do not merge its root into unrelated applications. Native Kotlin, Compose Material 3, Media3 1.9.3. Android API 29–36 build target; compatibility on Android 17 requires physical-device testing. No ads or analytics.

Implemented in source: Storage Access Framework file picker, ACTION_VIEW, HTTPS/RTSP playback, Media3 HLS/DASH modules, hardware-first system decoders with decoder fallback, embedded audio/text track selection, manual external SRT/SSA/ASS/WebVTT/TTML attachment, horizontal swipe seek, vertical volume/brightness, double-tap seeking, speed, lock, position persistence. No broad storage permission, no background file scan, no secondary player loaded, playback pauses on stop. No credentials sent to a third party. Cleartext HTTP disabled.

Not yet implemented: LibVLC fallback, custom subtitle appearance/delay, automatic sidecar discovery, media library, background service/PiP, TV D-pad navigation, NAS, pinch zoom, HDR/device-specific validation and release signing. Support for codecs and subtitle formats depends on the underlying extractor/decoder and actual device; not a claim of universal playback. Test on real media and Android devices.

Build using JDK 17, Android SDK 36 and Gradle 8.13: gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug. Debug APK is not a production release.

## 0.1.1
Fix CI by provisioning Android SDK command-line tools. Added local recent-file history (up to 20 persisted SAF URIs), system/light/dark theme, configurable gesture toggle and seek interval, caption size/color/background/bottom padding, aspect fit/zoom, preferred maximum video resolution for adaptive streams, and player back handling. Caption delay, LibVLC, media library, TV and actual Android 17 testing remain pending. All new code requires successful CI and device tests.

## 0.1.2
Selected-folder media library via SAF (immediate children, no broad permission, no recursive/background scan; up to 10,000 matching entries), lazy list, search and refresh, matching same-stem external subtitle in that folder, retained ASS/SSA embedded style option, local media diagnostics, and manual picture-in-picture on supported devices. PiP continues playback while visible; normal background playback is not implemented. Device tests are still required. LibVLC and TV-specific UI remain outstanding.
