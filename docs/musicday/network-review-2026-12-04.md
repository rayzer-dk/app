# MusicDay network review and download UI

CI run 47270837458 for 2d9abe43ef2331be2e8d24292b5ac843137675f8 built and signed the experimental APK, passed lint, unit tests and adapter contract tests, but failed four live audio tests. Easy Apps RU and UK timed out. Five Z3 and five Zaycev track pages had no HTML audio source. No release eligibility.

JADX 1.5.7 single-class review of the supplied zk 50.0 APK recovered ExoService extending MediaSessionService and a network configuration class; parts of the obfuscated code remain unrecoverable. The exact download progress UI class did not resolve by its metadata name. No third-party code or credentials are transplanted.

Independent MusicDay changes: native DownloadManager active queue with progress and user cancellation, exposed in Media Library; status polling only while the sheet is visible, no provider polling. Unknown file length uses indeterminate progress. Existing permission checks and audio validation remain. Bounded Easy Apps connection/read/call timeout adjustment (12/12/25 seconds) addresses possible slow connections, not proven server reachability. Existing live provider acceptance gates retained. This follow-up has not yet been compiled or tested.
