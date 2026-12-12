package com.glavtvnext.player

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

internal data class PersonalPlaylist(val id: String, val name: String, val videoIds: List<String> = emptyList())

internal fun decodePersonalPlaylists(raw: String): List<PersonalPlaylist> = runCatching {
    require(raw.length <= 8 * 1024 * 1024)
    val a = JSONArray(raw)
    (0 until minOf(a.length(),100)).mapNotNull { i ->
        val o = a.optJSONObject(i) ?: return@mapNotNull null
        val id = o.optString("id")
        val name = o.optString("name").trim().take(80)
        if (!id.matches(Regex("[a-f0-9-]{36}")) || name.isBlank()) return@mapNotNull null
        val ids = o.optJSONArray("videos") ?: JSONArray()
        PersonalPlaylist(id,name,(0 until minOf(ids.length(),1000)).map { ids.optString(it) }
            .filter { it.matches(Regex("[a-f0-9]{64}")) }.distinct())
    }.distinctBy { it.id }
}.getOrDefault(emptyList())

internal fun encodePersonalPlaylists(items: List<PersonalPlaylist>): String = JSONArray().apply {
    items.take(100).forEach { p -> put(JSONObject().put("id",p.id).put("name",p.name.take(80))
        .put("videos",JSONArray(p.videoIds.distinct().take(1000)))) }
}.toString()

internal fun createPersonalPlaylist(items: List<PersonalPlaylist>, raw: String): List<PersonalPlaylist> {
    val name=raw.trim()
    require(name.length in 1..80 && items.size < 100 && items.none { it.name.equals(name,true) })
    return items + PersonalPlaylist(UUID.randomUUID().toString(), name)
}

internal fun togglePlaylistVideo(list: PersonalPlaylist, video: Video): PersonalPlaylist {
    require(!video.isRestricted())
    require(video.id.matches(Regex("[a-f0-9]{64}")))
    return list.copy(videoIds=if(video.id in list.videoIds) list.videoIds-video.id
        else (list.videoIds+video.id).take(1000))
}

internal fun playlistRows(list: PersonalPlaylist, videos: List<Video>, query: String = ""): List<Video> {
    val byId = mergeVideos(videos).filterNot { it.isRestricted() }.associateBy { it.id }
    val term=query.trim()
    return list.videoIds.mapNotNull { byId[it] }.filter { it.title.contains(term,true) || it.description.contains(term,true) }
}

internal fun favoriteGroups(videos: List<Video>, favorites: Set<String>): List<String> =
    videos.filter { it.id in favorites }.map(::catalogKey).distinct().sorted()
