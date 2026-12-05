package dk.musicday.app

import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.X509TrustManager

class Z3TlsTest {
 @Test fun publishedIntermediateIsExactAndCrossSignatureIsValid(){
  val chain=Z3Tls.issuers
  assertEquals(2,chain.size)
  val sha=MessageDigest.getInstance("SHA-256").digest(chain[0].encoded).joinToString(""){"%02x".format(it)}
  assertEquals("b5286796dadf16521de41772ab2fdb5818729971b5274721146c6e8172befe07",sha)
  assertEquals(chain[0].issuerX500Principal,chain[1].subjectX500Principal)
  chain[0].verify(chain[1].publicKey)
  assertTrue(chain.all{it.basicConstraints>=0})
 }
 @Test fun neverInstallsSupplementalCertificatesAsTrustAnchors(){
  val manager=object:X509TrustManager {
   override fun getAcceptedIssuers():Array<X509Certificate> = emptyArray()
   override fun checkClientTrusted(chain:Array<X509Certificate>,authType:String){throw CertificateException("denied")}
   override fun checkServerTrusted(chain:Array<X509Certificate>,authType:String){throw CertificateException("denied")}
  }
  val completing=Z3Tls.CompletingTrustManager(manager)
  assertTrue(completing.acceptedIssuers.isEmpty())
  assertNull(Z3Tls.supplement(emptyArray()))
  assertNull(Z3Tls.supplement(Z3Tls.issuers.toTypedArray()))
  try{completing.checkServerTrusted(Z3Tls.issuers.toTypedArray(),"RSA");fail("Untrusted certificates accepted")}
  catch(_:CertificateException){}
 }
}
