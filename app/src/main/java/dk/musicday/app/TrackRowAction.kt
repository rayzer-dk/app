package dk.musicday.app

internal enum class TrackRowAction {
 HIDDEN, DOWNLOAD, UNAVAILABLE, CHECK_PLAYBACK, SEARCH;

 companion object {
  fun forTrack(canDownload: Boolean, zk: Boolean, playable: Boolean, hasWebsite: Boolean): TrackRowAction =
   when {
    canDownload -> DOWNLOAD
    zk -> UNAVAILABLE
    playable -> HIDDEN
    hasWebsite -> CHECK_PLAYBACK
    else -> SEARCH
   }
 }
}
