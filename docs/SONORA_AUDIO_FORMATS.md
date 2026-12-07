# Sonora local audio and third-party decoder

The existing Media3 1.6.1 platform renderer remains preferred. The application adds the matching published Jellyfin FFmpeg extension (org.jellyfin.media3:media3-ffmpeg-decoder:1.6.1+1). Upstream source and build instructions: https://github.com/jellyfin/jellyfin-androidx-media . Maven coordinates: https://central.sonatype.com/artifact/org.jellyfin.media3/media3-ffmpeg-decoder/1.6.1%2B1 . The Media3 wrapper and FFmpeg have separate licenses; retain their notices and corresponding source/build information when distributing the binary.

FFmpeg renderer decodes supported audio samples; it is not a universal file/container extractor. AIFF, CAF, ASF/WMA, APE, WavPack, DSF/DFF and protected Apple Music files are not advertised as verified playback by this change.

Android chooses the actual Bluetooth transport codec (LDAC, AAC, aptX, LC3 etc.) according to connected hardware and system settings. The app does not force a Bluetooth codec or bypass DRM.

Audio file associations use ACTION_VIEW, ACTION_SEND and ACTION_SEND_MULTIPLE and content URIs. Temporary grants are retained by a bounded private local copy when a permanent document grant is unavailable. The app does not register for arbitrary binary files or all website links.
