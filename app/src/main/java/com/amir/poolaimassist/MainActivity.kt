package com.amir.poolaimassist
import androidx.activity.ComponentActivity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.app.AppOpsManager
import android.content.Context
import android.os.Process
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity:ComponentActivity(){
 private lateinit var status:TextView
 private val gamePackage = "com.miniclip.eightballpool"

 private fun hasUsageAccess():Boolean {
  val appOps=getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
  return appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)==AppOpsManager.MODE_ALLOWED
 }

 private fun openGame(){
  val launch = packageManager.getLaunchIntentForPackage(gamePackage)
  if(launch != null){
   launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
   startActivity(launch)
   status.text = "راهنما فعال است؛ بازی 8 Ball Pool باز شد."
  } else {
   status.text = "بازی 8 Ball Pool نصب نیست؛ صفحه نصب باز می‌شود."
   startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$gamePackage")))
  }
 }

 private val capture=registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()){ r->
  if(r.resultCode==RESULT_OK&&r.data!=null){
   val i=Intent(this,OverlayService::class.java).putExtra("code",r.resultCode).putExtra("data",r.data)
   startForegroundService(i)
   openGame()
  } else status.text="اجازه ضبط صفحه داده نشد؛ برای نمایش راهنما باید اجازه را تأیید کنی."
 }

 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState)
  val box=LinearLayout(this).apply{orientation=1;setPadding(32,48,32,32)}
  status=TextView(this).apply{text="۱) اجازه نمایش روی برنامه‌های دیگر را فعال کن.\n۲) اجازه دسترسی به آمار استفاده را فعال کن تا راهنما فقط داخل 8 Ball Pool دیده شود.\n۳) شروع را بزن و اجازه ضبط صفحه را تأیید کن.\nنکته: پیش‌بینی مسیرها تقریبی است."}
  box.addView(status)
  box.addView(Button(this).apply{text="اجازه نمایش روی برنامه‌ها";setOnClickListener{if(!Settings.canDrawOverlays(this@MainActivity))startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:$packageName")))}})
  box.addView(Button(this).apply{text="اجازه تشخیص برنامه فعال";setOnClickListener{startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))}})
  box.addView(Button(this).apply{text="شروع و ورود به بازی";setOnClickListener{
   if(!Settings.canDrawOverlays(this@MainActivity)){
    status.text="اول اجازه نمایش روی برنامه‌های دیگر را فعال کن."
   } else if(!hasUsageAccess()){
    status.text="برای نمایش فقط داخل بازی، اجازه دسترسی به آمار استفاده را فعال کن."
    startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
   } else {
    val m=getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    capture.launch(m.createScreenCaptureIntent())
   }
  }})
  box.addView(Button(this).apply{text="توقف راهنما";setOnClickListener{stopService(Intent(this@MainActivity,OverlayService::class.java));status.text="راهنما متوقف شد."}})
  setContentView(box,ViewGroup.LayoutParams(-1,-1))
 }
}
