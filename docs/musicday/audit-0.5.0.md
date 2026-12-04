# MusicDay 0.5.0 — audit and regression gates

Baseline: 0.4.4 (`f2a4f76bc64e3aad47895f1b0a47cd4126228c8d`). Review covered application/UI, catalogue and playback paths, Room, download handling, WebView lifecycle, resources/manifest and dependencies, and the build/test workflow. Production source inventory on baseline: 31 Kotlin files and 36 Android resources. No runtime media modules were removed: Media3 HLS, DASH and MIDI can load through provider factories.

## Changes backed by findings

- Catalog pages, queue storage, Media3 item resolution and queue restoration no longer query Room one track at a time. Lookups bind up to 400 IDs per query and reconstruct input order (including repeated tracks). Queue writes run in one transaction and skip unchanged records. History is recorded in the playback service only.
- A superseded catalogue load is cancelled where possible, and stale work is prevented from starting or being shown. Russian and Ukrainian requests have separate request locks, with only brief shared locking for cache/cooldown.
- Removed unused automatic WebView catalogue import and unused DownloadManager attachment code. Manual catalogue import, accepted website attachments, and provider validation are preserved.
- Removed duplicate JSON/HTML parsing for log-only diagnostics. Disk cache rotation reads stored timestamps instead of parsing every cached catalogue. A track download checks only that track, and an empty download inbox does not start unnecessary database work.
- Queue uses a recycling list and reads Media3's next item; edits persist on timeline changes. Rendered tracks don't repeat source checks or reload unchanged album art. The user interface no longer offers genres that map to the same Easy Apps endpoint, and technical connection details are only shown under Diagnostics.
- Playlist-only catalogue rows can be removed even if they have no playable stream. Download policy toggles update in place. Available links, attributions, offline permissions, favorite state and EQ were preserved.

## Verification

- Unit/lint, APK signature, package/version and checksum.
- Android Room bulk lookup/duplicate cases, metadata/state preservation, visible favorite toggle and recreation, and playable offline file validation.
- Live RU/UK acceptance taps the visible track in MusicDay, checks that exact media ID and verifies advancing playback. Synthetic WAV acceptance verifies a following queued song begins automatically. Manual Android EQ is tested when the emulator exposes an equalizer.
- The legacy Z3.FM and Zaycev HTML sources are separately tested. They are not the app's primary Easy Apps source. Do not claim all providers work if those tests fail. Easy Apps does not currently expose an explicit offline download file in checked catalogue responses.
- Query counts are based on source and chunk limits, not on measured performance on a physical OnePlus. Debug builds made on separate runners may have different signers. Never instruct someone to uninstall a build with personal data without arranging a backup first.

## 0.5.1 follow-up

Now Playing uses the available viewport for a square cover. Queue and sleep timer moved to More, the equalizer now has one exit control, and source diagnostics moved behind the version label. Download actions say «Скачать» without implying support for tracks whose provider supplies no download. Corrected the missing click callback that blocked compilation of the virtualized queue.

## 0.5.2 local music follow-up

- Choose a folder through Android's Storage Access Framework. Remember its read-only grant; scan only that folder and its subfolders on selection or refresh, without copying audio or requiring all-files access. Songs go through the same queue, favorites, and playlists. A partial scan does not prune indexed files; missing files in a complete scan are hidden from that folder, without deleting favorite or playlist records.
- Optional ReplayGain uses local track-gain tags exposed by Media3; positive boost is intentionally avoided, peak clipping is limited, and untagged/remote tracks retain normal volume.
- CI generates short synthetic MP3, FLAC, Ogg/Vorbis, Opus, and MP4/AAC files. Native tests confirm playback advances for each, rather than assuming support based on extensions.
