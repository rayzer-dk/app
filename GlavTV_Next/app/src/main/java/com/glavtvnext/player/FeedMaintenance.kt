package com.glavtvnext.player

internal fun canMaintainFeed(feed: Feed): Boolean =
    feed.type in setOf("M3U", "JSON", "GlavTV XML") &&
        !feed.isRestricted() && httpsUrl(feed.url) &&
        builtinFeeds.none { it.id == feed.id }

internal fun renameFeed(feeds: List<Feed>, id: String, rawName: String): List<Feed> {
    val name = rawName.trim()
    require(name.length in 1..120)
    val existing = feeds.singleOrNull { it.id == id } ?: error("Источник не найден")
    require(canMaintainFeed(existing))
    return feeds.map { if (it.id == id) it.copy(name = name) else it }
}

internal fun catalogueCheckMessage(rows: List<Video>): String {
    val ordinary = rows.count { !it.isRestricted() }
    require(ordinary > 0) { "Нет доступных записей" }
    return "Каталог прочитан: " + ordinary + " записей. Воспроизведение не проверено."
}
