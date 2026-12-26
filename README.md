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

## 0.1.5 resource and TV audit
TV launcher and banner, touchscreen optional, visible initial focus, focus ring for principal controls, remote media key handling, larger TV padding, no mobile touch overlay on TV, file-picker failure handling. Disable background mode and PiP on TV. UI progress polling only when controls are visible, never in background or PiP; Media3 stops decoders on background entry when background audio is not enabled. Keep-screen-on applies only to visible video; LibVLC clears it on stop. Device/emulator testing is still necessary; this is initial TV adaptation, not Play Store TV certification. LibVLC audio background service remains unimplemented. No measured CPU, memory, or power claims.

## 0.1.6
Adaptive vector launcher icon (round/system masks, monochrome Android 13+), matching home branding. Replace restricted dispatchKeyEvent override with public Activity key handlers; lint remains enabled. Remove duplicate lifecycle state, unused VLC ready flag and import, avoid repeated allocation of media extension sets and temporary subtitle lists, cache media filtering, avoid querying metadata for network URIs and avoid storing new network URI history keys. VLC cleanup guards against repeated detach and ensures individual release operations. CI prints all lint errors and continues independent checks. No new runtime dependencies. Actual device and TV validation is still required; VLC background audio and release signing remain pending.

## 0.1.7
Device media library from Android MediaStore (explicit optional media permissions, partial video access on Android 14+, indexed internal/removable storage), USB/SD/SAF folder access with recursive option, same-directory subtitle matching, video/music filters, path search and bounded cancellable scans. No MANAGE_EXTERNAL_STORAGE, USB raw device access or continuous background scans. TV/USB storage availability depends on the system document provider and index. Large libraries are bounded to 10,000 results, and recursive scans report limits or inaccessible folders. Scan is cancelled when leaving the visible library. Device testing pending.

## 0.1.8
Optional native Android audio-session equalizer for Media3 with device-supported frequency bands, four profiles, saved levels and release when disabled/stopped. Optional local-video seek thumbnails use a single debounced MediaMetadataRetriever task, scaled to 240x135, only during visible seeking; disabled by default, no pre-generation. Avoid rescanning completed library results after playback; refresh explicitly. Both features depend on device/format support. LibVLC equivalent background/audio effect and device measurements remain pending. No new runtime dependencies.

## 0.1.9
Redesigned launcher and in-app icon: centered four-corner video-frame mark with matched top/bottom details and optically balanced play glyph. Consistent television banner and monochrome adaptive icon. All graphics remain vector resources and introduce no runtime dependency.

## 0.2.0
LibVLC playback service owns the native player, file descriptor, audio focus and native media session; background audio uses an opt-in foreground media notification, video track is disabled when leaving the visible player, video track is restored on return. No raw view or Activity retained by service. Stop and task removal release the native player. Main Media3 idle binding released when leaving an empty library or switching engines. The background mode and notifications require verification on real Android devices; the VLC equalizer is still not implemented. APK build and lint must pass before test distribution.

## 0.2.1
Fix NotificationPermission lint by eliminating redundant notification reposts: MediaSession playback state is updated and foreground notification is posted at promotion only. Release VLC wake lock on returning to visible playback; detach video views on service teardown. Optional native LibVLC equalizer with frequency bands, separate saved settings, four shared profiles and preamp headroom. Direct guest SMB file URL routing in Compat, explicit HTTPS/RTSP routing in both builds, no embedded URL credentials, configurable VLC network caching (1/3/5 seconds). No SMB discovery or authentication, no extra runtime dependencies. Device tests and successful compilation are required, particularly native equalizer and SMB support. Android media-session notifications are exempt from the general notification runtime permission: https://developer.android.com/develop/ui/compose/notifications/notification-permission#exemptions .

## 0.2.2
Shared original Canvas icon set, orange glass overlays, centered playback buttons, 3-second auto-hide while playing, press-and-hold repeated left/right seeking (500 ms delay, 350 ms repeat), icon-only player controls with accessible descriptions, compact scrubber, immersive fullscreen, saved aspect modes. Media3: fit, fixed width, fixed height, crop, stretch. VLC: fit, crop, stretch using native scale API; width/height not exposed in VLC yet. Settings retain descriptive text, add icon labels and orange controls. No blur/render-heavy dependency added. Build/device verification required.

## 0.2.3
Separate rotate, decoder and settings icons; responsive wrapped control dock. Player-only orientation modes auto/portrait/landscape/reverse landscape. Media3 video decoder selection: auto, hardware priority, software-only (requires installed software decoder). LibVLC auto, HW (no direct rendering), HW+ (direct rendering requested), SW (hardware disabled). Decoder switches re-prepare or reopen at current position and retain play/pause intent; actual device codec availability applies. VLC playback settings now include background/PiP. Uses existing dependencies; no new native libraries. Physical device verification and build result required.

## 0.2.4
Fix file chooser/service binding race: keep binding while external picker is active and queue selected URI until Activity is visible and service is connected. Restore pending selection after recreation, avoid PiP while choosing a file, report load errors, do not abort video when an optional subtitle has an unsupported extension. Actual BuildConfig version displayed in new orange home action tiles. Settings use bounded scrollable sheet, icon labels and selected chips. Launcher/TV palette aligned with orange UI. CI verifies APK package/version from manifest and names APKs with exact version before uploading. Debug builds may use different signing certificates between CI runners; upgrade is not guaranteed. Physical reproduction of picker issue remains to be verified.

## 0.2.5
Long press anywhere on video uses continuous playback rate (1.5/2/3/5x, default 2x), instead of repetitive seeks. Restore previous playback parameters and paused state on release, cancellation, lifecycle exit and engine switch. Double tap retains seek behavior. Compact single-row icon dock (seven primary icons on phones, lock/PiP in menu), neutral dark translucent panels, no button rings except play, smaller scrubber and reduced padding. Unit tests for valid hold rates. Actual smoothness at high rates depends on device/codec; verify on device.

## 0.2.6
Central Play/Pause is a large white filled glyph (60dp landscape, 68dp portrait, 76dp TV), with a subtle contrast shadow, no circular background or decorative border. Large 100dp-wide touch target and secondary bare rewind/forward buttons. Shared by Media3 and VLC. Existing compact bottom toolbar and hold-speed behavior preserved. CI verifies actual APK package/version prior to uploading. Device validation remains required.

## 0.2.8 (source-only candidate)

- Fix media-type tabs for recognised local file extensions reported by the provider with a non-audio/video MIME type. Explicit audio/video MIME remains authoritative.

## 0.2.7
Approved orange playback styling: larger symmetrical forward/rewind buttons, orange translucent play/pause, readable settings text by explicit content color, orange selected chips and neutral dark settings backdrop. Broader media filename discovery includes legacy containers, camera formats and additional audio extensions; this does not add codecs or guarantee decoding of every discovered file. Existing Media3 HLS/DASH/RTSP and LibVLC fallback retained. No added runtime dependency. HDR, ProRes/RAW, old codecs and streams require real-device playback tests.
