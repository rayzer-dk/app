package com.glavtvnext.player
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun applyPreferredHeight(player: ExoPlayer, tracks: Tracks, target: Int?) {
    val builder = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO)
    if (target != null) {
        val supported = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }.flatMap { group ->
            (0 until group.length).filter { group.isTrackSupported(it) && group.getTrackFormat(it).height > 0 }
                .map { Triple(group, it, group.getTrackFormat(it).height) }
        }
        val height = chooseHeight(target, supported.map { it.third })
        val selected = supported.filter { it.third == height }.maxByOrNull { it.first.getTrackFormat(it.second).bitrate }
        if (selected != null) builder.addOverride(TrackSelectionOverride(selected.first.mediaTrackGroup, listOf(selected.second)))
    }
    val params = builder.build()
    if (params != player.trackSelectionParameters) player.trackSelectionParameters = params
}
