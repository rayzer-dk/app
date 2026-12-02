package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class AudiusNetworkTest {
 @Test fun transientGatewayErrorsRetryOnce() {
  for (code in listOf(502,503,504)) {
   assertEquals(500L,AudiusNetwork.retryDelay(code,null,1))
   assertNull(AudiusNetwork.retryDelay(code,null,2))
  }
 }
 @Test fun accessErrorsAreFinal() {
  for (code in listOf(400,401,403,404,429)) assertNull(AudiusNetwork.retryDelay(code,null,1))
 }
 @Test fun retryAfterIsRespected() {
  assertEquals(1000L,AudiusNetwork.retryAfter("1"))
  assertEquals(1000L,AudiusNetwork.retryDelay(503,1000L,1))
  assertNull(AudiusNetwork.retryDelay(503,AudiusNetwork.retryAfter("60"),1))
  assertNull(AudiusNetwork.retryDelay(503,AudiusNetwork.retryAfter("Wed, 02 Dec 2026 16:00:00 GMT"),1))
 }
 @Test fun headerIsBounded() {
  assertNull(AudiusNetwork.retryAfter(null))
  assertEquals(86400000L,AudiusNetwork.retryAfter("999999999"))
  assertEquals(0L,AudiusNetwork.retryAfter("-1"))
 }
}
