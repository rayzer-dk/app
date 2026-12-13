package com.glavtvnext.player

data class SourceDescriptor(val id: String, val title: String, val status: String, val ageRestricted: Boolean = false)
const val originalServiceCount = 53
const val restrictedServiceCount = 6

// Names are extracted from installed GlavTV 5.0.6 + SP1 service.xml descriptors.
// They are an inventory, not working stream adapters. No remote PHP or credentials are bundled.
val originalSources = listOf(
    SourceDescriptor("akado", "radio.akado.ru", "Kotlin: экспериментальный HTTPS-радиокаталог; доступ не подтверждён"),
    SourceDescriptor("anidub", "Anidub", "Kotlin: импорт метаданных оригинального формата; без сетевого воспроизведения"),
    SourceDescriptor("animespirit", "AnimeSpirit", "Kotlin: импорт метаданных оригинального формата; без сетевого воспроизведения"),
    SourceDescriptor("antenasport", "AntenaSport", "Kotlin: встроенный архивный справочник каналов и импорт событий; без потоков"),
    SourceDescriptor("arjlover", "ArjLover", "Kotlin: импорт метаданных оригинального формата; без сетевого воспроизведения"),
    SourceDescriptor("baskino", "BasKino", "Kotlin: импорт метаданных исходного формата; без сетевого воспроизведения"),
    SourceDescriptor("dokonline", "DokOnline", "Kotlin: импорт метаданных оригинального формата; без сетевого воспроизведения"),
    SourceDescriptor("domatvnet", "DomaTVnet", "Kotlin: встроенный архивный справочник и импорт JSON; без потоков"),
    SourceDescriptor("enigma2", "enigma2", "Kotlin: собственный HTTPS-ресивер, каналы, EPG и вход"),
    SourceDescriptor("epg", "EPG", "Телепрограмма Kotlin; доступ к Vsetv проверяется"),
    SourceDescriptor("fav", "Favorites", "Kotlin: сохранённое избранное и фильтр по каталогам"),
    SourceDescriptor("filmix", "Filmix", "Публичный онлайн-каталог метаданных; воспроизведение не подтверждено"),
    SourceDescriptor("filmix2", "Filmix2", "Kotlin: импорт метаданных; сетевой адаптер не подключён"),
    SourceDescriptor("filmpalast", "Filmpalast.to", "Kotlin: импорт метаданных исходного формата; без сетевого воспроизведения"),
    SourceDescriptor("globalsearch", "Глобальный поиск", "Kotlin: локальные каталоги и подключённые API метаданных"),
    SourceDescriptor("goblins", "Goblin-Online.ru", "Kotlin: импорт метаданных исходного формата; без сетевого воспроизведения"),
    SourceDescriptor("hdrezka", "HDrezka", "Kotlin: импорт метаданных; сетевой адаптер не подключён"),
    SourceDescriptor("hdvb", "HDvb", "Kotlin: импорт метаданных оригинального формата; без сетевого воспроизведения"),
    SourceDescriptor("joyfilm", "JoyFilm", "Kotlin: импорт метаданных оригинального формата; без сетевого воспроизведения"),
    SourceDescriptor("kadikama", "Kadikama", "Kotlin: импорт метаданных исходного формата; без сетевого воспроизведения"),
    SourceDescriptor("kinobd", "KinoBD", "Публичный справочник kino.is: фильмы и легальные варианты просмотра; без собственного потока"),
    SourceDescriptor("kinobox", "KinoBox", "Публичный поиск метаданных; доступность сети проверяется, воспроизведение не подключено"),
    SourceDescriptor("kinokong", "KinoKong", "Kotlin: импорт метаданных исходного формата; без сетевого воспроизведения"),
    SourceDescriptor("kinopoisk", "Kinopoisk", "Kotlin: рейтинги по ID; сеть проверяется"),
    SourceDescriptor("kinotochka", "KinoTochka", "Kotlin: импорт метаданных исходного формата; без сетевого воспроизведения"),
    SourceDescriptor("kinovibe", "KinoVibe", "Kotlin: импорт метаданных исходного формата; без сетевого воспроизведения"),
    SourceDescriptor("kodik", "Kodik", "Kotlin: импорт метаданных исходного формата; без сетевого воспроизведения"),
    SourceDescriptor("kpapiunofficial", "KpApiUnofficial", "Kotlin: поиск метаданных; нужен собственный API-ключ"),
    SourceDescriptor("livetvru", "LiveTV", "Kotlin: импорт метаданных исходного формата; без сетевого воспроизведения"),
    SourceDescriptor("mosfilm", "Mosfilm", "Kotlin: официальный каталог, жанры и пагинация; официальная лента YouTube"),
    SourceDescriptor("multlove", "MultLove", "Kotlin: импорт метаданных оригинального формата; без сетевого воспроизведения"),
    SourceDescriptor("mults", "Mults", "Kotlin: справочный HTTPS-каталог мультфильмов; без воспроизведения"),
    SourceDescriptor("playlists", "Playlists", "Kotlin: личные локальные плейлисты"),
    SourceDescriptor("radiopotok", "RadioPotok.ru", "Kotlin: онлайн-каталог и жанры, прямое аудио или официальный плеер"),
    SourceDescriptor("rufilmtv", "RuFilmTV", "Kotlin: импорт метаданных исходного формата; без сетевого воспроизведения"),
    SourceDescriptor("telego", "TeleGo", "Kotlin: встроенный архивный справочник и импорт JSON; без потоков"),
    SourceDescriptor("themoviedb", "TheMovieDb", "Kotlin: поиск фильмов через официальный API; свой токен"),
    SourceDescriptor("tivix", "Tivix.net", "Kotlin: встроенный архивный справочник и импорт JSON; без потоков"),
    SourceDescriptor("tvclub", "TVclub.us", "Личный M3U из кабинета абонента: каналы, поиск, логотипы и избранное"),
    SourceDescriptor("videocdn", "VideoCDN", "Kotlin: импорт метаданных исходного формата; без сетевого воспроизведения"),
    SourceDescriptor("vikstv", "Viks.tv", "Kotlin: встроенный архивный справочник и импорт JSON; без потоков"),
    SourceDescriptor("vkt", "VK.com", "Kotlin: личная видеотека VK через официальный API, собственный токен"),
    SourceDescriptor("voenhronika", "VoenHronika", "Kotlin: импорт метаданных исходного формата; без сетевого воспроизведения"),
    SourceDescriptor("worldart", "WorldArt", "Kotlin: метаданные по ID; сеть проверяется"),
    SourceDescriptor("yohoho", "Yohoho", "Kotlin: импорт метаданных озвучек и качества; сетевой поиск не подключён"),
    SourceDescriptor("youtube", "YouTube", "Официальные видеоленты киностудий; просмотр на YouTube"),
    SourceDescriptor("zona", "Zona", "Kotlin: импорт метаданных; сетевой адаптер не подключён"),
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

// Additional services identified in GlavTV 6.5.76; original inventory is retained unchanged.
val additionalSources = listOf(
    SourceDescriptor("imdb","IMDb","Kotlin: метаданные и постер по ID; сеть проверяется"),
    SourceDescriptor("kinovod","KinoVod","В исходном архиве отсутствует обработчик каталога; доступен импорт собственного медиакаталога"),
    SourceDescriptor("rutube","RuTube","Kotlin: поиск видео и официальный плеер внутри приложения; сеть проверяется"),
    SourceDescriptor("kinogo","KinoGo","Исходный адаптер отсутствует в предоставленном архиве; доступен импорт собственного медиакаталога"),
    SourceDescriptor("chto_gde_kogda","Что? Где? Когда?","Официальная лента YouTube; доступ проверяется при загрузке"),
    SourceDescriptor("peredelka","Переделка","Официальные каталоги Квартирный вопрос и Дачный ответ; загрузка проверяется"),
    SourceDescriptor("svoyaigra","Своя игра","Адаптер официального каталога НТВ; воспроизведение проверяется")
)
val externalSources = listOf(
    SourceDescriptor("nasa_video","NASA Video","Официальный видеокаталог NASA: поиск, изображения, открытые MP4"),
    SourceDescriptor("loc_video","Library of Congress","Официальная коллекция фильмов и видео: поиск и просмотр на сайте"),
    SourceDescriptor("commons_video","Wikimedia Commons","Открытые видео Public Domain / CC0: поиск и внутренний просмотр"),
    SourceDescriptor("blender_movies","Blender Open Movies","Официальные открытые анимационные фильмы: просмотр HLS и MP4"),
    SourceDescriptor("blender_studio","Blender Studio","Публичные видео студии; HLS/MP4 только при явной открытой лицензии"),
    SourceDescriptor("prelinger","Prelinger Archives","Исторические фильмы Public Domain; открытые MP4"),
    SourceDescriptor("archive_films","Archive Classic Films","Классическое кино с явной отметкой Public Domain; открытые MP4"),
    SourceDescriptor("archive_animation","Archive Animation","Архивная анимация с явной отметкой Public Domain; открытые MP4"),
    SourceDescriptor("archive_government","US Government Films","Исторические государственные фильмы Public Domain; открытые MP4")
)
fun visibleSources(showRestricted: Boolean): List<SourceDescriptor> = (originalSources+additionalSources+externalSources).distinctBy{it.id}.filter { showRestricted || !it.ageRestricted }
fun canAttachCatalog(source: SourceDescriptor): Boolean = !source.ageRestricted && source.id !in externalVideoSources && source.id !in setOf("epg","fav","globalsearch","playlists","vkt","enigma2","akado","radiopotok","themoviedb","kpapiunofficial")

// The original registry is authoritative even when an imported row omits its age flag.
private val restrictedSourceIds by lazy {
    originalSources.filter { it.ageRestricted }.mapTo(hashSetOf()) { it.id }
}
fun restrictedSource(id: String): Boolean = id.trim().lowercase(java.util.Locale.ROOT) in restrictedSourceIds
fun Feed.isRestricted(): Boolean = ageRestricted || restrictedSource(sourceId)
fun Video.isRestricted(): Boolean = ageRestricted || restrictedSource(sourceId) || explicitlyAdult(category)
fun Feed.withRestriction(): Feed = if (isRestricted() && !ageRestricted) copy(ageRestricted = true) else this
fun Video.withRestriction(): Video = if (isRestricted() && !ageRestricted) copy(ageRestricted = true) else this
