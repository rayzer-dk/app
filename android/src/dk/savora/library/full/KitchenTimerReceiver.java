package dk.savora.library.full;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.os.Build;

public class KitchenTimerReceiver extends BroadcastReceiver {
 static final String PREF="savora-timer", CHANNEL="savora-kitchen-timer", ACTION="dk.savora.library.full.KITCHEN_TIMER";
 static final int ALARM_ID=4301, NOTIFICATION_ID=4302;
 static SharedPreferences prefs(Context c){return c.getSharedPreferences(PREF,Context.MODE_PRIVATE);}
 static PendingIntent alarm(Context c,long deadline){
  Intent i=new Intent(c,KitchenTimerReceiver.class).setAction(ACTION).putExtra("deadline",deadline);
  return PendingIntent.getBroadcast(c,ALARM_ID,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
 }
 static void schedule(Context c,long deadline,String label){
  if(deadline<=System.currentTimeMillis())return;
  String l=label==null?"":label.substring(0,Math.min(label.length(),100));
  prefs(c).edit().putLong("deadline",deadline).putString("label",l).apply();
  AlarmManager am=(AlarmManager)c.getSystemService(Context.ALARM_SERVICE);
  PendingIntent pi=alarm(c,deadline);
  try{
   if(Build.VERSION.SDK_INT<31||am.canScheduleExactAlarms())am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,deadline,pi);
   else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,deadline,pi);
  }catch(SecurityException ex){am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,deadline,pi);}
 }
 static void reschedule(Context c){long d=prefs(c).getLong("deadline",0);if(d>System.currentTimeMillis())schedule(c,d,prefs(c).getString("label",""));}
 static void cancel(Context c){prefs(c).edit().clear().apply();AlarmManager am=(AlarmManager)c.getSystemService(Context.ALARM_SERVICE);am.cancel(alarm(c,0));}
 @Override public void onReceive(Context c,Intent intent){
  if(!ACTION.equals(intent.getAction()))return;
  long d=intent.getLongExtra("deadline",0);
  SharedPreferences p=prefs(c);
  if(d==0||p.getLong("deadline",0)!=d||System.currentTimeMillis()+1000<d)return;
  String label=p.getString("label","");p.edit().clear().apply();
  if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;
  NotificationManager nm=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);
  if(Build.VERSION.SDK_INT>=26){
   NotificationChannel ch=new NotificationChannel(CHANNEL,"Кухонний таймер",NotificationManager.IMPORTANCE_HIGH);
   ch.setDescription("Сповіщення після завершення кухонного таймера");
   ch.enableVibration(true);
   ch.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build());
   nm.createNotificationChannel(ch);
  }
  PendingIntent open=PendingIntent.getActivity(c,ALARM_ID,new Intent(c,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(c,CHANNEL):new Notification.Builder(c);
  b.setSmallIcon(R.drawable.savora).setContentTitle("Savora — таймер завершено").setContentText(label.isEmpty()?"Час вийшов":label).setCategory(Notification.CATEGORY_ALARM).setAutoCancel(true).setContentIntent(open);
  if(Build.VERSION.SDK_INT<26)b.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)).setPriority(Notification.PRIORITY_HIGH);
  try{nm.notify(NOTIFICATION_ID,b.build());}catch(SecurityException ignored){}
 }
}
