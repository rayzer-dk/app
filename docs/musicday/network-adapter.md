# Experimental MusicDay network adapter

Branch: musicday/network-adapter. This is not a production release.

## Local static examination of the supplied APKs

- 18.0, classes.dex: com.easyapps.zkplayerpro.PlanA.u calls Android MediaPlayer.setDataSource, prepareAsync; onPrepared calls start. PlanA.q contains internet radio and image addresses; it is not evidence of a song-stream API.
- 50.0, classes.dex: ExoService extends MediaSessionService. The obfuscated zk2.u method builds a player media record from a URI; zk2.r calls prepare; zk2.q/r load the stored currentTrack JSON.
- 50.0, classes2.dex: the vp8 serializer declares title, singer, url, duration, image. This is a serialized track model, not an independently verified HTTP response.
- 50.0, classes.dex: ii1.a accesses cached_config_json. The configuration URL is referenced by ii1 and cd0. Its network payload could not be retrieved in GitHub run 47144517645 (URLError). It has not been established that this configuration supplies music URLs.
- The language_catalog resource exists. A content_language string also occurs in the advertising SDK; this alone does not establish a music API language parameter.
- No APK code or private credentials copied. DEX instruction references were examined, not reconstructed full source code or executed app behavior.

## Independent contract, not zk's undocumented API

ProviderNetworkAdapter is a working HTTPS JSON request/validation layer with a configurable endpoint on the corresponding provider domain. It requests the exact sourcePage and language. The response contract is independently defined by MusicDay (version 1):

{
  "version": 1,
  "source": "Z3.FM",
  "sourcePage": "https://z3.fm/song/123",
  "title": "Example song",
  "singer": "Example artist",
  "url": "https://z3.fm/example/audio.mp3",
  "playbackAllowed": true,
  "downloadAllowed": false
}

For an explicitly permitted download use downloadAllowed=true and a separate downloadUrl pointing to a supported file on the same provider domain. Example URLs are illustrative fixtures, NOT real endpoints. No automatic alternative provider, private tokens, query-signed media URLs, redirects from the JSON endpoint, cookies or client impersonation.

The settings entry allows configuring a documented provider endpoint; it is disabled by default. The native Media3 player consumes the validated direct stream; Downloads consumes a separate permitted download URL. Existing public HTML resolution remains available when unconfigured. The provider acceptance test still requires actual playback from each original service. Four Android contract tests verify parsing, exact identity, permission separation and language propagation. The release workflow cannot publish from this branch.

## Blocker

There is no verified endpoint that implements this contract for either Z3.FM or Zaycev.NET. Do not interpret the adapter or its fixture tests as successful source integration. The remaining requirement is a documented permitted source API and a source-specific mapping to its actual response.

## Device network observations, 2026-12-03

See [zk network research and continuation plan](zk-network-research-2026-12-03.md) for user-provided PCAPdroid observations, confirmed host names, traffic volumes, public references, previous test results and unresolved integration requirements. No real API is established by these observations.

## 0.5.8: playback and saving are independent
Playback checks return only the permitted stream; download checks return only a file explicitly granted by a documented provider adapter. A download-only record is not sent to the player. A playback-only record cannot start a download. The advanced settings can hold separate provider-approved HTTPS endpoints for the two operations; an older combined endpoint remains usable if it returns independent permission flags. No unsupported endpoint or credentials are provisioned. The Zaycev.NET catalog without provider access does not imply audio availability. ZK's independently confirmed public MP3s remain on their existing provider-specific path; its explicit refusals still take precedence.
