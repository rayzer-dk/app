package dk.musicday.app

internal object EqualizerPresets {
 const val MANUAL=8
 val names=listOf("Выключен","Ровный","Бас","Поп","Рок","Джаз","Классика","Вокал")
 private val curves=arrayOf(intArrayOf(0,0,0,0,0),intArrayOf(0,0,0,0,0),intArrayOf(400,250,0,-100,0),intArrayOf(-100,150,300,150,-100),intArrayOf(300,100,-100,150,300),intArrayOf(200,100,0,100,200),intArrayOf(200,0,-100,100,250),intArrayOf(-200,100,350,250,-100))
 fun level(preset:Int,band:Int,count:Int,min:Int,max:Int):Int{
  val curve=curves[preset.coerceIn(curves.indices)]
  val position=if(count<=1)2.0 else band.coerceIn(0,count-1)*4.0/(count-1)
  val left=position.toInt().coerceIn(0,4);val right=(left+1).coerceAtMost(4)
  return (curve[left]+(curve[right]-curve[left])*(position-left)).toInt().coerceIn(min,max)
 }
 fun validBand(band:Int,count:Int,value:Int,min:Int,max:Int)=band in 0 until count&&min<=max&&value in min..max
 fun profile(preset:Int,count:Int,min:Int,max:Int,custom:String?):IntArray{
  require(count in 1..32&&min<max)
  if(preset==MANUAL){
   val values=custom?.split(',')?.map{it.toIntOrNull()}
   if(values!=null&&values.size==count&&values.all{it!=null})return IntArray(count){values[it]!!.coerceIn(min,max)}
   return IntArray(count){0.coerceIn(min,max)}
  }
  return IntArray(count){level(preset,it,count,min,max)}
 }
 fun frequencyLabel(milliHz:Int):String{
  val hz=milliHz/1000.0
  return if(hz>=1000.0)String.format(java.util.Locale.getDefault(),"%.1f кГц",hz/1000.0)
   else String.format(java.util.Locale.getDefault(),"%.0f Гц",hz)
 }
 fun gainLabel(milliBels:Int):String=String.format(java.util.Locale.getDefault(),"%+.1f дБ",milliBels/100.0)

}
