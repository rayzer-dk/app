# NexPlay 0.1.0 — initial Android prototype

Standalone development branch; do not merge its root into unrelated applications. Native Kotlin, Compose Material 3, Media3 1.9.3. Android API 29–36 build target; compatibility on Android 17 requires physical-device testing. No ads or analytics.

Implemented in source: Storage Access Framework file picker, ACTION_VIEW, HTTPS/RTSP playback, Media3 HLS/DASH modules, hardware-first system decoders with decoder fallback, embedded audio/text track selection, manual external SRT/SSA/ASS/WebVTT/TTML attachment, horizontal swipe seek, vertical volume/brightness, double-tap seeking, speed, lock, position persistence. No broad storage permission, no background file scan, no secondary player loaded, playback pauses on stop. No credentials sent to a third party. Cleartext HTTP disabled.

Not yet implemented: LibVLC fallback, custom subtitle appearance/delay, automatic sidecar discovery, media library, background service/PiP, TV D-pad navigation, NAS, pinch zoom, HDR/device-specific validation and release signing. Support for codecs and subtitle formats depends on the underlying extractor/decoder and actual device; not a claim of universal playback. Test on real media and Android devices.

Build using JDK 17, Android SDK 36 and Gradle 8.13: gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug. Debug APK is not a production release.

## 0.1.1
Fix CI by provisioning Android SDK command-line tools. Added local recent-file history (up to 20 persisted SAF URIs), system/light/dark theme, configurable gesture toggle and seek interval, caption size/color/background/bottom padding, aspect fit/zoom, preferred maximum video resolution for adaptive streams, and player back handling. Caption delay, LibVLC, media library, TV and actual Android 17 testing remain pending. All new code requires successful CI and device tests.

## 0.1.2
Selected-folder media library via SAF (immediate children, no broad permission, no recursive/background scan; up to 10,000 matching entries), lazy list, search and refresh, matching same-stem external subtitle in that folder, retained ASS/SSA embedded style option, local media diagnostics, and manual picture-in-picture on supported devices. PiP continues playback while visible; normal background playback is not implemented. Device tests are still required. LibVLC and TV-specific UI remain outstanding.

## 0.1.3
Lite remains Media3-only; Compat (separate application ID, arm64-v8a) includes VideoLAN LibVLC 3.7.5. Manual handoff and automatic fallback on selected decoder/container errors stop and clear Media3 before launching the VLC player. VLC screen implements basic seek, gestures, audio/text tracks, external subtitles, subtitle delay and speed. It is not yet feature-identical to the main player. PiP and adaptive quality preferences apply to Media3 only. Android 17 and all media types require real-device tests; release signing and LGPL distribution compliance review pending. LibVLC is LGPL-2.1, upstream: https://code.videolan.org/videolan/libvlcjni ; artifact: https://central.sonatype.com/artifact/org.videolan.android/libvlc-all/3.7.5 . Debug builds are for testing, not public production release. The Lite and Compat editions have independent local settings and history. No VLC native code is included in Lite.

## 0.1.4
Independent opt-in PiP and background audio preferences (default off). Both engines implement PiP entry from menu or Home gesture. Media3 is owned by a non-exported MediaSessionService with system media notification, wake mode, audio focus, service-owned lifecycle and local binding; on background entry with audio enabled, video tracks are disabled and restored on foreground return. Removing the task stops playback. LibVLC still pauses outside PiP; screen-off background service for LibVLC remains pending. Compat Fragment dependency is explicitly upgraded to 1.8.9 to address InvalidFragmentVersionForActivityResult lint failures. CI uploads lint reports even on failure. Real-device verification required for foreground service, notification, screen lock, PiP and power use.
