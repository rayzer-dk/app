# Verified observations from zk Music APKs (18.0 and 50.0)

Static DEX examination of the supplied APKs, not an execution of either app:
- 18.0: the literal z2.fm URLs found in DEX point to JPG/PNG assets. They do not prove an audio backend or a streaming interface.
- 50.0: com.easyapps.zkplayerpro.service.ExoService extends androidx.media3.session.MediaSessionService.
- 50.0: the DEX contains the content_language and language_catalog resource identifiers and Russian/Ukrainian resources.
- 50.0: a configuration URL is present under labs.easyapps.kz/apps/z3/config.json. Its schema and allowed third-party use are not yet established.
- The similarly named requestTrackUrl and getDownloadUrl methods found in classes5.dex and classes4.dex belong to advertising SDKs, not proven music API methods.

The current MusicDay native source playback acceptance checks found no audio HTML sources on ten sample Z3.FM and Zaycev.NET pages. A successful local playback test is not a successful provider playback test.

The public configuration check reports only HTTP status and counts of JSON field categories. It does not import provider data, private endpoints, tokens or secrets. Native provider playback remains a release blocker. The downloaded zk APKs are not added to the repository.
