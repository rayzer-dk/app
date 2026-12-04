package dk.musicday.app

internal object SourcePlaybackStatus {
 fun message(source:String,reason:String?,httpCode:Int?=null,networkError:Boolean=false):String=when{
  httpCode in setOf(401,403)->"$source не разрешил MusicDay получить звук."
  httpCode in setOf(404,410)->"Аудио этой песни больше не доступно у $source."
  source=="Z3.FM"&&httpCode in setOf(502,503,504)->"Каталог Z3.FM доступен, но аудиосервер временно не отвечает. Попробуйте позже."
  httpCode==429->"$source ограничил число запросов. Попробуйте позже."
  networkError->"Не удалось проверить звук у $source. Попробуйте ещё раз."
  reason=="PROVIDER_ACCESS_REQUIRED"->"$source показывает каталог. Для звука MusicDay нужен доступ от сервиса."
  reason=="PROVIDER_STREAM_NOT_GRANTED"->"$source не разрешил воспроизвести эту песню в MusicDay."
  reason in setOf("UKRTONE_PUBLIC_PAGE","NO_HTML_AUDIO_SOURCE","CATALOG_ONLY")->"$source показывает песню в каталоге, но не предоставил прямой аудиопоток для MusicDay."
  else->"Прямой аудиопоток этой песни у $source не подтверждён."
 }
}
