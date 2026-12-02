# MusicDay 0.1.0
Standalone native Android application. This branch is an independent project snapshot: do not merge it into the app repository's main branch.
Sources: Openverse audio search (open licenses; original attribution and source pages retained), Radio Browser HTTPS stations, user-selected local files. Z3.FM is accessible in the external browser only; its native catalog integration is not implemented because no documented API or authorization was established. No scraping/download bypass or old APK code included.
Media3 MediaLibraryService, ExoPlayer/HLS, Room, OkHttp, Coil, Material 3, RecyclerView. Android Auto browse integration is implemented but not validated on a car. Target SDK 35, min SDK 26, Android 17 physical-device validation pending. Debug APK signature is not permanent. No ads or analytics added by MusicDay.


0.1.3: Audius public streaming, Wikimedia Commons licensed files, Openverse fallback and source selector, disk cache, per-source HTTP errors and cooldown. Zaycev.FM via Radio Browser search and official website. No native Z3.FM/Zaycev.NET API or unauthorized downloading. No download of Audius streams; only license-verified Commons/Openverse audio. Live source availability remains to be tested.
