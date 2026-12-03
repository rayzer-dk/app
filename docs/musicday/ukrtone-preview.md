# MusicDay 0.3.4 experimental preview
Branch musicday/network-adapter. User requested an installable test build. No change to stable release branch.

Public pages verified 2026-12-03:
- https://ukrtone.com/ukrainska-muzyka/
- https://ukrtone.com/ukrainska-muzyka/page/2/
- https://ukrtone.com/novynky-muzyky/
- https://ukrtone.com/1546-botashe-tilki-ne-movchi/ (visible track heading, player and Download action)
The linked download action uses index.php?do=download&id=...; the web inspection was redirected to the track page, so actual audio transport is not verified. The adapter only follows a link present on the actual track page; it does not calculate the ID or invent a stream endpoint.

Native UKRtone source added, separate from Z3.FM and Zaycev.NET. Catalog pagination, search within the loaded page, exact track heading check, standard audio controls, separate explicit download action, audio validation after saving. No automatic alternate source. Fixture tests cover positive and negative cases; actual live HTML structure may differ. Public pages advertise listening and downloading; the service's conditions and rights for third-party distribution remain to be established. User-triggered HEAD check of the previously observed Easy Apps configuration URL reports connectivity only. Easy Apps stream API is still unknown. No private tokens or guessed paths. The original mandatory Z3.FM/Zaycev.NET playback tests remain in force. This experimental branch is not eligible for release publication.
