package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class SourcePlaybackStatusTest {
 @Test fun catalogOnlyAccessDenialAndTimeoutStayDistinct() {
  val catalog=SourcePlaybackStatus.message("Z3.FM","NO_HTML_AUDIO_SOURCE")
  val access=SourcePlaybackStatus.message("Зайцев.NET","PROVIDER_ACCESS_REQUIRED")
  val refusal=SourcePlaybackStatus.message("Зайцев.NET",null,403,true)
  val network=SourcePlaybackStatus.message("Зайцев.NET",null,networkError=true)
  assertTrue(catalog.contains("прямой аудиопоток"))
  assertTrue(access.contains("нужен доступ"))
  assertTrue(refusal.contains("не разрешил"))
  assertTrue(network.contains("Попробуйте ещё раз"))
 }
}
