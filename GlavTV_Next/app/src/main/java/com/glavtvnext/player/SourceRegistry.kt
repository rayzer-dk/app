package com.glavtvnext.player

data class SourceDescriptor(val id: String, val title: String, val status: String, val ageRestricted: Boolean = false)
const val originalServiceCount = 53
const val restrictedServiceCount = 6

// Names are extracted from installed GlavTV 5.0.6 + SP1 service.xml descriptors.
// They are an inventory, not working stream adapters. No remote PHP or credentials are bundled.
val originalSources = listOf(
    SourceDescriptor("akado", "radio.akado.ru", "Радио, не видеокаталог; доступ не проверен"),
    SourceDescriptor("anidub", "Anidub", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("animespirit", "AnimeSpirit", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("antenasport", "AntenaSport", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("arjlover", "ArjLover", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("baskino", "BasKino", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("dokonline", "DokOnline", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("domatvnet", "DomaTVnet", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("enigma2", "enigma2", "Нужна настройка собственного ресивера"),
    SourceDescriptor("epg", "EPG", "Служебный раздел, не видеопоставщик"),
    SourceDescriptor("fav", "Favorites", "Служебный раздел, не видеопоставщик"),
    SourceDescriptor("filmix", "Filmix", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("filmix2", "Filmix2", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("filmpalast", "Filmpalast.to", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("globalsearch", "Глобальный поиск", "Служебный раздел, не видеопоставщик"),
    SourceDescriptor("goblins", "Goblin-Online.ru", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("hdrezka", "HDrezka", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("hdvb", "HDvb", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("joyfilm", "JoyFilm", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("kadikama", "Kadikama", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("kinobd", "KinoBD", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("kinobox", "KinoBox", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("kinokong", "KinoKong", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("kinopoisk", "Kinopoisk", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("kinotochka", "KinoTochka", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("kinovibe", "KinoVibe", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("kodik", "Kodik", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("kpapiunofficial", "KpApiUnofficial", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("livetvru", "LiveTV", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("mosfilm", "Mosfilm", "Требуется подтверждённый официальный источник видео"),
    SourceDescriptor("multlove", "MultLove", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("mults", "Mults", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("playlists", "Playlists", "Служебный раздел, не видеопоставщик"),
    SourceDescriptor("radiopotok", "RadioPotok.ru", "Радио, не видеокаталог; доступ не проверен"),
    SourceDescriptor("rufilmtv", "RuFilmTV", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("telego", "TeleGo", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("themoviedb", "TheMovieDb", "Метаданные фильмов; API требует ключ"),
    SourceDescriptor("tivix", "Tivix.net", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("tvclub", "TVclub.us", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("videocdn", "VideoCDN", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("vikstv", "Viks.tv", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("vkt", "VK.com", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("voenhronika", "VoenHronika", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("worldart", "WorldArt", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("yohoho", "Yohoho", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("youtube", "YouTube", "Нужна официальная интеграция плеера; ограничения сервиса сохраняются"),
    SourceDescriptor("zona", "Zona", "Описание найдено; каталог и видео не проверены"),
    SourceDescriptor("erotixtv", "Erotix-TV", "18+; доступ и воспроизведение не проверены", ageRestricted = true),
    SourceDescriptor("hentaiz", "HentaiZ", "18+; доступ и воспроизведение не проверены", ageRestricted = true),
    SourceDescriptor("pornolab", "PornoLab", "18+; доступ и воспроизведение не проверены", ageRestricted = true),
    SourceDescriptor("prostoporno", "ProstoPorno", "18+; доступ и воспроизведение не проверены", ageRestricted = true),
    SourceDescriptor("vtraxe", "Vtraxe", "18+; доступ и воспроизведение не проверены", ageRestricted = true),
    SourceDescriptor("xnxx", "Xnxx", "18+; доступ и воспроизведение не проверены", ageRestricted = true)
)

data class PublicSample(val name: String, val url: String, val mime: String)
val publicSamples = listOf(
    PublicSample("Big Buck Bunny — HLS, адаптивное качество", "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8", "application/x-mpegURL"),
    PublicSample("Big Buck Bunny — HLS, только 480p", "https://test-streams.mux.dev/x36xhzz/url_6/193039199_mp4_h264_aac_hq_7.m3u8", "application/x-mpegURL"),
    PublicSample("Angel One — DASH, тест Shaka", "https://storage.googleapis.com/shaka-demo-assets/angel-one/dash.mpd", "application/dash+xml")
)
fun sampleVideos(): List<Video> = publicSamples.map {
    Video(videoId(it.url), it.name, it.url, category="Тестовые видео", description="Открытый тестовый поток; не оригинальный каталог GlavTV", mime=it.mime)
}

fun visibleSources(showRestricted: Boolean): List<SourceDescriptor> = originalSources.filter { showRestricted || !it.ageRestricted }
fun canAttachCatalog(source: SourceDescriptor): Boolean = !source.ageRestricted && source.id !in setOf("epg","fav","globalsearch","playlists","akado","radiopotok","themoviedb","kpapiunofficial")
