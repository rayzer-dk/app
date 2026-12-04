package dk.musicday.app

internal enum class TrackRowAction {
 HIDDEN, DOWNLOAD, CHECK_DOWNLOAD, UNAVAILABLE;

 companion object {
  fun forTrack(canDownload:Boolean, canCheckDownload:Boolean, showUnavailable:Boolean):TrackRowAction =
   when {
    canDownload -> DOWNLOAD
    canCheckDownload -> CHECK_DOWNLOAD
    showUnavailable -> UNAVAILABLE
    else -> HIDDEN
   }
 }
}
