# Sonora Desktop v0.1.6

Independent Windows branch based on the verified Sonora Android v0.9.2 source. Android is not modified.

## Stack
.NET 10 LTS, C# / WPF, LibVLCSharp 3.10.2, VideoLAN.LibVLC.Windows 3.0.24, HtmlAgilityPack 1.13.1. The native audio engine is bundled with a self-contained win-x64 publish. No WebView or browser window.

## First preview
- Dark/light theme, catalog selector, virtualized song list, search and pagination.
- Z3.FM, Zaycev.NET, UKRtone, Easy Apps RU and UA public catalog adapters ported from Android. Only server-authorized files can be saved. HTTP 401/403 remain access denials; no region spoofing, credentials, or TLS bypass.
- Play/pause, queue, previous/next, shuffle, repeat, favorites, history, simple named playlists, local files.
- Floating topmost mini-player and tray menu; close hides, Exit terminates. Mini-player position persists, normal window position is restored.
- Provider-published artwork for visible catalog rows and the current song, bounded 128-image memory cache, 3 concurrent fetches, no extra packages. Missing artwork uses a placeholder.
- Native 10-band equalizer, preamp, presets and persistent settings. Optional global Ctrl+Alt+Space/arrow shortcuts and focused multimedia keys.
- Independent MP3 downloads with a sequential queue, progress, cancellation, MIME/MP3/length checks, temporary-file cleanup and duplicate checking.
- Bounded three-minute metadata catalog cache (24 pages), explicit refresh, background parsing and suspended player UI timer while hidden. No extra dependencies.
- Offline library and preferences are stored at %LOCALAPPDATA%\Sonora\library.json; default download folder is Music\Sonora. Uninstall does not remove these files.
- Internet radio: Radio Browser directory, HTTPS MP3 stations, favorites and live playback; radio downloads are disabled. Nonpublic IPs are rejected. Online tracks support seeking when a full and consistent HTTP 206 response is available; other streams remain sequential. Muzportal and additional providers are planned. Search is server-side for Z3 and Easy Apps RU, local filtering of loaded pages for other sources.
- Windows-specific live playback/download, tray and device tests are required before calling the preview fully working.

## v0.1.5 improvements
- Native tagged ReplayGain (track/album/off), output device selection and user EQ profiles. ReplayGain mode requires restart; untagged audio is not measured or normalized.
- Optional Windows autostart, normal/tray/mini startup, system theme, compact catalog, context menu, queue reorder, active and favorite row markers, auto pagination, catalog scroll restoration, mini edge snap and wheel volume.
- Last track and position are restored on demand, and reconnect attempts are bounded; this does not assert sample-accurate playback, all devices, or online recovery under every network condition.

## v0.1.6 improvements
- Skip unavailable tracks in every playback queue, including favorites and playlists. Prefer the existing downloaded copy of the exact recording. Deleted local files and permanent server refusals do not trigger retry loops. Temporary failures may reconnect twice. Failed recordings are skipped for the current queue session; if none remain, playback stops with a quiet status. Favorites are not deleted.
- Detect truncated HTTP audio separately from normal completion. Retain the queue on restart, record history after playback starts, and show radio favorites separately.
- Self-tests cover multiple unavailable tracks, shuffle/previous, all-unavailable stop, downloaded copies, permanent HTTP status classification, truncated audio and native playback after a missing file.

## Build
Install .NET 10 SDK on Windows x64, then:
`dotnet publish windows/Sonora/Sonora.csproj -c Release -r win-x64 --self-contained true -o windows/publish`

Run Sonora.exe from the publish folder. Keep the LibVLC native libraries and plugins next to the executable. The portable ZIP contains the whole folder; the optional Inno Setup installer packages the same files.

## Verification
`Sonora.exe --self-test C:\Temp\sonora-test.txt` verifies synthetic catalog parsing, grants, MP3 signatures and actual local WAV playback through LibVLC. It also constructs and lays out the main and mini windows, switches themes and verifies equalizer bands. Synthetic HTTP range and radio address validation are also tested. It does not claim successful network playback. CI publishes an unsigned preview; SmartScreen may show a warning.

Versions use exactly three single-digit components: 0.1.0, 0.1.1 ... 0.1.9, 0.2.0.
