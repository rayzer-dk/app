# MusicDay provider integration — 0.3.3

## Verified facts
- The native catalogs of Z3.FM and Zaycev.NET passed the catalog acceptance tests in 0.3.2.
- A generated local WAV advanced in Media3 in the 0.3.2 Android test.
- The 0.3.3 run 47085514817 failed on Android DNS resolution of z3.fm, before selected-provider playback was tested.
- Neither native commercial audio nor an ordinary downloadable attachment from these two providers has been verified.
- Zaycev.NET describes listening and downloads in its own service (https://zaycev.net/spages/about.shtml).
- The zk Music listing describes Z3-related features and foreground playback, but does not document an integration API: https://play.google.com/store/apps/details?id=com.easyapps.zkplayerpro

## Integration routes
1. Obtain the provider's documented, permitted playback and download API or SDK, including authentication, permitted regions, media type, ad/subscription requirements and offline retention.
2. Keep the existing public metadata adapters separate from playback. Never search another provider automatically for Z3 or Zaycev.
3. For an actual ordinary attachment explicitly offered by a provider's visible download button, preserve normal browser request context only within the exact origin, validate attachment response, bound file size, verify local audio, and add to the library.
4. Keep publication blocked until real selected-provider native playback advances on Android for both providers. A locally generated tone is not evidence of provider playback.

## Contact request (not sent)
Zaycev.NET support: 911@zaycev.net
zk Music developer: underamour188@gmail.com (Google Play listing; not necessarily the Z3 provider)

Ask whether an independent Android player may integrate the catalog, on-demand audio and user-initiated offline downloads. Request the official documentation, permitted authentication, licensing, advertising and subscription requirements, and a test environment or sample authorized track.

## Open issues
No public documented native API was found. The ordinary attachment handler is not a native streaming solution. Do not publish a release as working until provider playback has been verified.
