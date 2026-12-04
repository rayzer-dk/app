# Network and download follow-up

Base: 0.3.5 experimental network-adapter branch. The supplied MusicDay APK and zk 50.0 XAPK were inspected at DEX metadata level. The previous six-field serializer evidence is documented in easyapps-preview-0.3.5.md. No live third-party contract or credentials verified. Full JADX is not available in the isolated runtime (Java 21 is installed, GitHub DNS fails).

- Separate explicit authorized download from playback in provider adapter, including download-only records.
- Expose check-download menu independently of playback. Do not treat stream URL alone as permission for offline storage.
- For known Easy Apps CDN media route, allow extensionless candidate playback URLs; Media3 still has to actually decode the response. No new domains or access bypass. This is a hypothesis pending real server playback, not a confirmed endpoint.
- Show inspection diagnostic reason in the selected-source playback dialog and verify audio on provider download completion even for download-only tracks.
- Add contract regression tests for download-only records and extensionless known-CDN paths. No claim of passing live tests until CI reports them.
