# MusicDay 0.1.2 / Android 17 modernization

- compileSdk 37, targetSdk 37; minSdk 26.
- AGP 9.5.3, Gradle 9.6.0, built-in Kotlin, KSP 2.3.14.
- Media3 1.11.1, Material Components 1.14.0, RecyclerView 1.4.0, Room 2.8.5, OkHttp 5.5.1, Coil 3.6.3.
- Media3's latest playback resumption callback. User-triggered playback, audio focus, media buttons, persistent queue and position.
- Existing native Views retained to avoid an untested simultaneous UI migration. Google recommends Compose-first for future Material UI development.
- API 37 build, unit tests and lint required. Actual Android 17 device tests, headphone buttons, Android Auto, live streaming and battery profile remain pending. No claim of successful build until CI completes. The SDK 35 branch is a compatibility fallback.

CI explicitly falls back to SDK 36 if SDK 37 is unavailable, reports the actual SDK in the workflow summary and artifact. This is not a full Android 17 target compatibility claim.
