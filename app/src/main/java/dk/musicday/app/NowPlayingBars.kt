package dk.musicday.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.View

internal class NowPlayingBars(context:Context):View(context){
 private val ink=Paint(Paint.ANTI_ALIAS_FLAG)
 private var moving=false
 fun show(tint:Int,active:Boolean,playing:Boolean){
  ink.color=tint
  moving=active&&playing
  visibility=if(active)VISIBLE else GONE
  contentDescription=if(playing)"Сейчас играет" else "Текущий трек на паузе"
  invalidate()
 }
 override fun onDraw(canvas:Canvas){
  super.onDraw(canvas)
  val w=width.toFloat()
  val h=height.toFloat()
  val animate=moving&&isShown&&windowVisibility==VISIBLE&&ValueAnimator.areAnimatorsEnabled()
  val phase=if(animate)((SystemClock.uptimeMillis()/140)%6).toInt() else 0
  val levels=intArrayOf(3,5,4,6,2,5)
  for(i in 0..2){
   val level=levels[(i*2+phase)%levels.size]
   val x=w*(.12f+.28f*i)
   canvas.drawRoundRect(x,h*(.83f-.08f*level),x+w*.15f,h*.83f,w*.06f,w*.06f,ink)
  }
  if(animate)postInvalidateDelayed(140)
 }
}
