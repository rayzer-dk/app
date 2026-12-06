package dk.musicday.app

import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketException
import java.net.UnknownHostException

/** At most one restart is performed by the caller, with a fresh download grant. */
internal object DownloadRetry {
 fun temporary(error:IOException):Boolean=when(error){
  is CatalogHttp->error.code in setOf(408,500,502,503,504)&&(error.retryAfterMs?:0L)<=1000L
  is InterruptedIOException,is SocketException,is UnknownHostException->true
  else->false
 }
}
