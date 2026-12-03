package dk.musicday.app

internal object LiveNetworkRetry {
 fun <T> dns(block:()->T):T {
  var last:java.net.UnknownHostException?=null
  repeat(3){attempt->
   try{return block()}catch(e:java.net.UnknownHostException){last=e;if(attempt<2)Thread.sleep(3000)}
  }
  throw last?:IllegalStateException("DNS check did not run")
 }
}
