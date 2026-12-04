package dk.musicday.app

import java.util.Locale

/** Conservative title-based suggestions. Not an inference of artist nationality,
 * and not a verified language of the recording or lyrics. Unknown/mixed titles
 * remain available under All. The original source and pagination are preserved. */
internal object MusicLanguage {
 val options=listOf("all" to "Вся музыка","uk" to "Українська","ru" to "Русская")
 fun normalize(raw:String?):String=raw?.takeIf{it in setOf("all","uk","ru")}?: "all"
 fun label(raw:String)=options.first{it.first==normalize(raw)}.second
 fun forProvider(provider:String,raw:String?):String=normalize(raw).let{if(provider=="ukrtone"&&it=="ru")"uk" else it}
 fun optionsFor(provider:String)=if(provider=="ukrtone")options.filter{it.first!="ru"}else options
 private val ukrainianLetters=Regex("[іїєґ]")
 private val russianLetters=Regex("[ыэёъ]")
 private val ukrainianWords=setOf("мені","тобі","кохання","кохана","коханий","кохати","коханого","ніч","нічкою","пісня","пісні","додому","вчора","сьогодні","очі","серце","мрія","мрії","зорі","дощ","червоний","білий","білі","чорний","відлітають","квіти","жінка","жінки","українська","українські")
 private val russianWords=setOf("меня","мне","тебя","тебе","любовь","любимая","любимый","ночь","ночью","песня","песни","домой","вчера","сегодня","завтра","глаза","сердце","мечта","мечты","небо","звёзды","звезды","дождь","красный","белый","белая","белые","чёрный","черный","цветы","судьба","женщина","русская","русские")
 private val sharedWords=ukrainianWords.intersect(russianWords)
 fun classify(title:String):String?{
  val text=title.lowercase(Locale.ROOT)
  val words=Regex("[\\p{L}]+").findAll(text).map{it.value}.toSet()
  val uk=ukrainianLetters.containsMatchIn(text)||words.any{it in ukrainianWords&&it !in sharedWords}
  val ru=russianLetters.containsMatchIn(text)||words.any{it in russianWords&&it !in sharedWords}
  return when{uk&&!ru->"uk";ru&&!uk->"ru";else->null}
 }
 fun apply(page:CatalogResult,language:String):CatalogResult{
  val key=normalize(language)
  if(key=="all")return page
  val selected=page.rows.filter{classify(it.title)==key}
  val detail=if(selected.isEmpty())"Нет совпадений на этой странице. Прокрутите список или выберите «Вся музыка»." else "Подборка по названиям; язык вокала не подтверждён."
  val notice=listOf("Язык музыки: "+label(key),detail,page.notice).filter{it.isNotBlank()}.joinToString(" · ")
  return page.copy(rows=selected,notice=notice)
 }
}
