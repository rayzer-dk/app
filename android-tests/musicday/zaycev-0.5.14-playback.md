# MusicDay 0.5.14 — Zaycev playback and download

Inspected user-supplied APK SHA-256 4adfd0ebcf298a7cf1045e3a321941b7808cdfcc04a2c7454879e42a89cbf608 using local JADX output. User screenshot confirms metadata and artwork render but playback and download do not work.

Root cause in the client when no provider endpoint is configured: ProviderNetworkAdapter.inspect returns PROVIDER_ACCESS_REQUIRED for Zaycev before making a playback network request. hasDownloadCheck returns false without a valid download endpoint or playback fallback endpoint. Configuration uses ui preferences provider_api_zaycev and provider_download_api_zaycev. The existing settings UI exposes these under Дополнительно / Диагностика. The adapter expects a provider-authorized HTTPS JSON endpoint with separate playbackAllowed/downloadAllowed flags and matching track metadata. No verified compatible provider endpoint was found; no token substitution or access-control bypass attempted.

Prior public catalog probes passed: https://github.com/rayzer-dk/app/actions/runs/47516472990 and https://github.com/rayzer-dk/app/actions/runs/47516534976. They are catalog-only, not playback tests. Device configuration and server-side playback permissions remain unverified.

Next integration requires provider-authorized API documentation/endpoint and test access, followed by isolated playback/download and regression tests. Original APK and other providers unchanged. No new APK produced.
