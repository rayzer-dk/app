package com.glavtvnext.player

internal enum class SourceVisual { VIDEO, TV, AUDIO, SEARCH, FAVORITES, PROGRAMME, PLAYLIST, RESTRICTED }
internal fun sourceVisual(id: String): SourceVisual = when {
    restrictedSource(id) -> SourceVisual.RESTRICTED
    id in setOf("domatvnet","tivix","tvclub","vikstv","livetvru","telego","antenasport","enigma2") -> SourceVisual.TV
    id in setOf("akado","radiopotok") -> SourceVisual.AUDIO
    id in setOf("globalsearch","imdb","kinopoisk","themoviedb","kpapiunofficial","worldart") -> SourceVisual.SEARCH
    id == "fav" -> SourceVisual.FAVORITES
    id == "epg" -> SourceVisual.PROGRAMME
    id in setOf("playlists","local") -> SourceVisual.PLAYLIST
    else -> SourceVisual.VIDEO
}

internal fun sourceTileStatus(group: CatalogGroup): String {
    val status = when {
        group.id.removePrefix("source:") in externalVideoSources -> "Открыть каталог"
        group.count > 0 -> group.count.toString()
        !group.connected && group.id.removePrefix("source:") in bundledDirectorySources -> "Справочник"
        !group.connected && group.id.removePrefix("source:") in metadataSources -> "Импорт каталога"
        group.connected -> "Нет записей"
        else -> "Не подключён"
    }
    return if (group.ageRestricted) "18+ · " + status else status
}

// Fixed vertical slots ensure a second title line does not alter tile height.
internal fun sourceTitleHeight(fontScale: Float): Float = 40f * fontScale.coerceAtLeast(1f)
internal fun sourceStatusHeight(fontScale: Float): Float = 20f * fontScale.coerceAtLeast(1f)
