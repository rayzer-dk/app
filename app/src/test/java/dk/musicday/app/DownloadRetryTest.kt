package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test

class DownloadRetryTest{
 @Test fun retriesOnlyTransientNetworkFailures(){
  assertTrue(DownloadRetry.temporary(java.net.SocketTimeoutException()))
  assertTrue(DownloadRetry.temporary(java.net.SocketException()))
  assertTrue(DownloadRetry.temporary(CatalogHttp(503)))
  assertFalse(DownloadRetry.temporary(CatalogHttp(503,60000)))
  for(code in listOf(401,403,404,410,429))assertFalse(DownloadRetry.temporary(CatalogHttp(code)))
  assertFalse(DownloadRetry.temporary(java.io.IOException("Invalid audio")))
 }
}
