package dk.musicday.app

internal object EqualizerPresets {
 val names=listOf("Выключен","Ровный","Бас","Поп","Рок","Джаз","Классика","Вокал")
 private val curves=arrayOf(intArrayOf(0,0,0,0,0),intArrayOf(0,0,0,0,0),intArrayOf(400,250,0,-100,0),intArrayOf(-100,150,300,150,-100),intArrayOf(300,100,-100,150,300),intArrayOf(200,100,0,100,200),intArrayOf(200,0,-100,100,250),intArrayOf(-200,100,350,250,-100))
 fun level(preset:Int,band:Int,count:Int,min:Int,max:Int):Int{
  val curve=curves[preset.coerceIn(curves.indices)]
  val position=if(count<=1)2.0 else band.coerceIn(0,count-1)*4.0/(count-1)
  val left=position.toInt().coerceIn(0,4);val right=(left+1).coerceAtMost(4)
  return (curve[left]+(curve[right]-curve[left])*(position-left)).toInt().coerceIn(min,max)
 }
}
