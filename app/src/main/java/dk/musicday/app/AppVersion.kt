package dk.musicday.app

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

internal object AppVersion {
 @Suppress("DEPRECATION")
 fun installedLabel(context:Context):String{
  val info=if(Build.VERSION.SDK_INT>=33)
   context.packageManager.getPackageInfo(context.packageName,PackageManager.PackageInfoFlags.of(0L))
  else context.packageManager.getPackageInfo(context.packageName,0)
  return "Версия "+(info.versionName?:"неизвестна")
 }
}
