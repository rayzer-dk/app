package dk.musicday.app

import java.io.InputStream
import java.io.OutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.io.ByteArrayOutputStream

/** Conservative ID3v2.3/v2.4 writer: preserve existing frames and never re-encode audio.
 * Unsupported tag flags/versions are left unchanged by the caller. */
internal object Mp3Tags {
 private const val MAX_TAG=8*1024*1024
 private fun syncSize(n:Int)=byteArrayOf((n shr 21 and 127).toByte(),(n shr 14 and 127).toByte(),(n shr 7 and 127).toByte(),(n and 127).toByte())
 private fun size(b:ByteArray,at:Int,sync:Boolean):Int{
  var n=0L
  for(i in at until at+4){
   val v=b[i].toInt() and 255
   if(sync&&v>127)throw IOException("Invalid ID3 size")
   n=(n shl (if(sync)7 else 8))+v
  }
  if(n>MAX_TAG)throw IOException("ID3 tag too large")
  return n.toInt()
 }
 private fun exact(input:InputStream,n:Int):ByteArray{
  val b=ByteArray(n);var p=0
  while(p<n){val k=input.read(b,p,n-p);if(k<0)throw IOException("Truncated MP3");p+=k}
  return b
 }
 private fun frame(id:String,payload:ByteArray,version:Int):ByteArray=
  id.toByteArray(Charsets.US_ASCII)+(if(version==4)syncSize(payload.size)else ByteBuffer.allocate(4).putInt(payload.size).array())+byteArrayOf(0,0)+payload
 private fun textFrame(id:String,value:String,version:Int)=frame(id,byteArrayOf(1)+value.take(500).toByteArray(Charsets.UTF_16),version)
 fun write(input:InputStream,output:OutputStream,title:String,artist:String,album:String,cover:ByteArray?,replaceCover:Boolean=false){
  val prefix=exact(input,10)
  val tagged=prefix.copyOfRange(0,3).contentEquals("ID3".toByteArray(Charsets.US_ASCII))
  val version=if(tagged)prefix[3].toInt() and 255 else 3
  if(tagged&&(version !in 3..4||prefix[4].toInt()!=0||prefix[5].toInt()!=0))throw IOException("Unsupported ID3 flags or version")
  val body=if(tagged)exact(input,size(prefix,6,true))else ByteArray(0)
  val frames=ByteArrayOutputStream();val ids=mutableSetOf<String>();var at=0
  while(at<body.size){
   if(body[at].toInt()==0){if((at until body.size).any{body[it].toInt()!=0})throw IOException("Invalid ID3 padding");break}
   if(at+10>body.size)throw IOException("Incomplete ID3 frame")
   val id=String(body,at,4,Charsets.US_ASCII)
   if(!id.matches(Regex("[A-Z0-9]{4}")))throw IOException("Unsupported ID3 frame")
   val n=size(body,at+4,version==4)
   if(n==0||n>body.size-at-10)throw IOException("Invalid ID3 frame size")
   if(!(id=="APIC"&&replaceCover&&cover!=null&&cover.size in 1..512*1024)){ids.add(id);frames.write(body,at,10+n)};at+=10+n
  }
  for((id,value) in listOf("TIT2" to title,"TPE1" to artist,"TALB" to album))
   if(id !in ids&&value.isNotBlank())frames.write(textFrame(id,value,version))
  if("APIC" !in ids&&cover!=null&&cover.size in 1..512*1024){
   val picture=byteArrayOf(0)+"image/jpeg".toByteArray(Charsets.US_ASCII)+byteArrayOf(0,3,0)+cover
   frames.write(frame("APIC",picture,version))
  }
  if(frames.size()>MAX_TAG)throw IOException("ID3 tag too large")
  output.write(byteArrayOf(73,68,51,version.toByte(),0,0)+syncSize(frames.size()))
  frames.writeTo(output)
  if(!tagged)output.write(prefix)
  input.copyTo(output,64*1024)
 }
}
