# MusicDay provider-native integration

## Current state

Zaycev.NET and Z3.FM are separate providers. The HTML catalog is only the default when no provider-authorized catalog endpoint has been configured. An official client's private API is not the same as a published third-party API. The supplied Zaycev APK contains the api.zaycev.net host; this does not establish credentials, licensing or a supported integration contract for MusicDay. No official-client credentials, proprietary keys, session tokens or private authorization material are used.

## Configurable API contract

This is MusicDay's contract for a provider-approved endpoint, **not** a description of either service's private API. Configure three HTTPS endpoints in Diagnostics / provider settings: catalog, playback, download. Endpoints must be on the corresponding provider's domain. Without confirmed compatible endpoints, native API integration remains unconfigured.

Catalog GET accepts query, mode, language and optional cursor. Response is JSON with version=1, source (Z3.FM or Зайцев.NET), tracks (array of title, singer, sourcePage, optional image and duration), and optional next cursor. Track page must identify the exact same provider recording. Catalog media URLs are not accepted as a grant to play or download.

Playback and download GET accept sourcePage and language. Response is JSON with version=1, source, sourcePage, title, singer, and separately playbackAllowed/url and downloadAllowed/downloadUrl. Permission is checked separately for each operation. Explicit HTTP denials do not trigger a workaround or substitution.

## Z3 TLS chain

The previous CI run 47522256358 reported an incomplete certificate chain on dll.z3.fm (OpenSSL verify error 20). Leaf issuer was GoGetSSL RSA DV SSL CA 2. Z3Tls includes the published intermediate and the cross-signed Sectigo R46 certificate as chain-building material only; the OS trust store remains authoritative. No trust-all manager, custom trust anchor, cleartext fallback, or disabled hostname verification. Only the exact CDN client uses this chain; actual Media3 playback and the audio probe share the same trust behavior.

Certificate source: https://www.gogetssl.com/wiki/intermediate-certificates/gogetssl-intermediate-root-certificates/
Fingerprint reference: https://radar.cloudflare.com/certificate-transparency/ca/B5286796DADF16521DE41772AB2FDB5818729971B5274721146C6E8172BEFE07

## Acceptance

Unit tests and compilation alone are insufficient. The release gate still requires actual selected-source playback on Android with advancing player position for both Z3.FM and Зайцев.NET. Do not mark the providers operational based only on a catalog or a synthetic test. Download permission remains separate. 

## APK comparison (Z3 10.4 and Zaycev 11.5.1)

JADX inspection of Z3 10.4, org.angry.z3fm.content.r, shows that the public catalog parser reads data-play as a numeric recording identifier and hands the public play-mode URL to the player. MusicDay now preserves this public ID and requests play mode only after the selected recording's public play control is verified. It does not import cookies, proprietary session data, or download permissions.

Targeted JADX inspection of Zaycev 11.5.1 TrackDto and ConstraintRulesDto shows native metadata fields track, artistName, trackImageUrl and separate freemium/premium playback, download and cache constraints. The approved-provider adapter now accepts the observed metadata aliases and rejects owner-denied recordings. First-party entitlement flags alone do not authorize a third-party player. No verified compatible third-party endpoint or live authorization has yet been obtained; this is not a completed native Zaycev integration.

Both actual Android playback gates remain mandatory.

## 0.5.20: independent Z3 download

User confirmed Z3 playback works on the phone with 0.5.19. The public website publishes a separate Download control (e.g. https://z3.fm/song/16888152). This is separate from the Play control and is checked for the exact recording. Z3Download fetches the complete explicitly offered MP3 with strict HTTPS redirects and the established CDN certificate path, rejects non-audio/partial/oversized responses, checks audio metadata before publishing, and registers an offline file. It does not record arbitrary streams, read protected caches, or reinterpret a playback grant as a download grant. Wi-Fi/roaming preferences apply, repeated requests cannot start duplicate simultaneous transfers. New controls use an on-demand download check, so a displayed control does not promise that every track can be saved.

Zaycev: inspected actual TrackDto and ConstraintRulesDto again; the DTO provides a recording ID and metadata, not a playable media URL. The public track page requires JavaScript and cookies; its metadata is not the stream. Official app documentation distinguishes online playback and download/cache. No verified third-party authorization/API contract has yet been obtained; existing catalog remains intact. Do not copy private keys or spoof the official client.

Download acceptance now checks a complete offline audio file on Android. Both source-specific live playback gates remain unchanged.

## 0.5.21: download control and public session

0.5.20 build passed, Z3 playback passed; Z3 offline download failed to recognize a separate download control in the actual page. Reopened the supplied Z3 10.4 APK in JADX. In org.angry.z3fm.content.f, the download menu dispatches to U3.c, which builds a separate mobile /download/{recordingId} URL and resolves the response. This confirms the public route is not the play=on stream.

MusicDay now considers both public page layouts, recognizes download controls in sibling wrappers and ID-only controls, and uses the observed mobile route only when a visible, explicit download action and exact-track identity are verified. Ordinary cookies set by the public website stay in a fresh per-download in-memory session; no APK credentials, fabricated tokens or access-control workarounds are used. The CDN remains on its separate validated TLS transport. A refusal or non-audio response still fails the transfer. New tests cover ambiguous/hidden controls and unrelated recording IDs. Diagnostics record only tag and attribute names for unrecognized controls, not credential or URL values.

Zaycev: official Android listing confirms free listening in its own application, but that does not document a compatible third-party audio endpoint. A 2016 developer discussion on Habr mentioned a possible licensed API offering; no current public integration documentation was found. Existing adapter remains available for a provider-authorized endpoint. No new native-playback access has been established.
