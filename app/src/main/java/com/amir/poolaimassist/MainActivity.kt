package com.amir.poolaimassist
import androidx.activity.ComponentActivity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
class MainActivity:ComponentActivity(){
 private lateinit var status:TextView
 private val capture=registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()){ r->
  if(r.resultCode==RESULT_OK&&r.data!=null){ val i=Intent(this,OverlayService::class.java).putExtra("code",r.resultCode).putExtra("data",r.data); startForegroundService(i); status.text="راهنما فعال شد. بازی را باز کن." }
  else status.text="اجازه ضبط صفحه داده نشد."
 }
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState)
  val box=LinearLayout(this).apply{orientation=1;setPadding(32,48,32,32)}
  status=TextView(this).apply{text="۱) اجازه نمایش روی برنامه‌های دیگر را بده.\n۲) شروع را بزن و اجازه ضبط صفحه را تأیید کن.\n۳) بازی را باز کن.\nنکته: پیش‌بینی مسیر تقریبی است."}
  box.addView(status)
  box.addView(Button(this).apply{text="اجازه نمایش روی برنامه‌ها";setOnClickListener{if(!Settings.canDrawOverlays(this@MainActivity))startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:$packageName")))}})
  box.addView(Button(this).apply{text="شروع راهنما";setOnClickListener{if(!Settings.canDrawOverlays(this@MainActivity)){status.text="اول اجازه نمایش روی برنامه‌ها را فعال کن."}else{val m=getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager;capture.launch(m.createScreenCaptureIntent())}}})
  box.addView(Button(this).apply{text="توقف راهنما";setOnClickListener{stopService(Intent(this@MainActivity,OverlayService::class.java));status.text="متوقف شد."}})
  setContentView(box,ViewGroup.LayoutParams(-1,-1))
 }
}
