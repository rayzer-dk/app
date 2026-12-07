package dk.musicday.app

/** Public listening pages, not API endpoints or a claim that external sites are integrated. */
internal object SourceWebsites{
 data class Site(val name:String,val url:String,val note:String="")
 val groups=listOf(
  "Музыкальные источники Sonora" to listOf(
   Site("ЗК / Easy Apps","https://play.google.com/store/apps/details?id=com.easyapps.zkplayerpro","Оригинальное приложение. Отдельный общедоступный веб-плеер Easy Apps не подтверждён."),
   Site("Z3.FM","https://m.z3.fm/"),
   Site("Зайцев.NET","https://zaycev.net/"),
   Site("UKRtone","https://ukrtone.com/ukrainska-muzyka/","Доступность зависит от страны."),
   Site("Audius","https://audius.co/"),
   Site("Openverse","https://openverse.org/","Поиск открытых аудиозаписей."),
   Site("Wikimedia Commons","https://commons.wikimedia.org/"),
   Site("Jamendo","https://www.jamendo.com/"),
   Site("Internet Archive","https://archive.org/details/audio"),
   Site("SoundCloud","https://soundcloud.com/"),
   Site("PisniUA","https://pisniua.com/"),
   Site("Музпортал","https://muzportal.net/"),
   Site("Radio Browser","https://www.radio-browser.info/","Каталог интернет-радио.")
  ),
  "Дополнительные сайты · только браузер" to listOf(
   Site("VK Музыка","https://music.vk.com/","Не является источником аудио Sonora. Может потребоваться вход."),
   Site("VFM Radio","https://vfmradio.ru/","Интернет-радио; отдельная веб-ссылка, не музыкальный адаптер."),
   Site("HitmoTop","https://hitmotop.me/","Публичный музыкальный сайт. Связь со всеми записями ЗК не подтверждена.")
  )
 )
}
