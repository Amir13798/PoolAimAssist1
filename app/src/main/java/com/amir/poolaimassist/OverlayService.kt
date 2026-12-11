package com.amir.poolaimassist
import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.view.*
import android.widget.Button
import android.widget.LinearLayout
import kotlin.math.*
class OverlayService:Service(){
 private var projection:MediaProjection?=null;private var vd:VirtualDisplay?=null;private var reader:ImageReader?=null
 private var guide:OverlayView?=null;private var wm:WindowManager?=null;private var handler=Handler(Looper.getMainLooper())
 override fun onBind(i:Intent?)=null
 override fun onStartCommand(i:Intent?,f:Int,id:Int):Int{
  startForeground(7,notification())
  val code=i?.getIntExtra("code",-1)?:-1
  @Suppress("DEPRECATION") val data=i?.getParcelableExtra<Intent>("data")?:return START_NOT_STICKY
  projection=(getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager).getMediaProjection(code,data)
  projection?.registerCallback(object:MediaProjection.Callback(){override fun onStop(){stopSelf()}},handler)
  wm=getSystemService(WINDOW_SERVICE) as WindowManager
  val type=WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
  guide=OverlayView(this)
  wm!!.addView(guide,WindowManager.LayoutParams(-1,-1,type,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT))
  val bar=LinearLayout(this).apply{orientation=0;setBackgroundColor(Color.argb(220,30,30,30))}
  bar.addView(Button(this).apply{text="کالیبره";setOnClickListener{statusToast("برای این نسخه، جیب‌ها به صورت خودکار تقریبی تشخیص داده می‌شوند.")}})
  bar.addView(Button(this).apply{text="توقف";setOnClickListener{stopSelf()}})
  wm!!.addView(bar,WindowManager.LayoutParams(-2,-2,type,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT).apply{gravity=Gravity.TOP or Gravity.START;x=10;y=80})
  val dm=resources.displayMetrics;val w=dm.widthPixels;val h=dm.heightPixels
  reader=ImageReader.newInstance(w,h,PixelFormat.RGBA_8888,2)
  vd=projection?.createVirtualDisplay("PoolGuide",w,h,dm.densityDpi,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader!!.surface,null,handler)
  handler.post(object:Runnable{override fun run(){process();handler.postDelayed(this,500)}})
  return START_NOT_STICKY
 }
 private fun process(){
  val img=reader?.acquireLatestImage()?:return
  try{
   val plane=img.planes[0];val buf=plane.buffer;val pixel=plane.pixelStride;val row=plane.rowStride;val bmp=Bitmap.createBitmap(img.width,img.height,Bitmap.Config.ARGB_8888)
   val padded=Bitmap.createBitmap(row/pixel,img.height,Bitmap.Config.ARGB_8888);padded.copyPixelsFromBuffer(buf);val frame=Bitmap.createBitmap(padded,0,0,img.width,img.height);padded.recycle()
   val found=detect(frame);frame.recycle()
   val cue=found.firstOrNull{it.cue};val objs=found.filter{!it.cue}
   if(cue!=null){
    val left=found.minOfOrNull{it.p.x}?:0f;val right=found.maxOfOrNull{it.p.x}?:img.width.toFloat()
    val top=found.minOfOrNull{it.p.y}?:0f;val bottom=found.maxOfOrNull{it.p.y}?:img.height.toFloat()
    val margin=cue.r*2;val b=RectF(max(0f,left-margin),max(0f,top-margin),min(img.width.toFloat(),right+margin),min(img.height.toFloat(),bottom+margin))
    val pockets=listOf(Vec(b.left,b.top),Vec((b.left+b.right)/2,b.top),Vec(b.right,b.top),Vec(b.right,b.bottom),Vec((b.left+b.right)/2,b.bottom),Vec(b.left,b.bottom))
    val plans=TrajectoryEngine.calculate(cue,found,pockets,b)
    guide?.post{guide?.balls=found;guide?.pockets=pockets;guide?.plans=plans;guide?.invalidate()}
   }
  }catch(_:Exception){}finally{img.close()}
 }
 private fun detect(b:Bitmap):List<Ball>{
  val step=5;val cols=b.width/step;val rows=b.height/step;if(cols<2||rows<2)return emptyList()
  val colors=IntArray(cols*rows);val hist=HashMap<Int,Int>()
  for(y in 0 until rows)for(x in 0 until cols){val c=b.getPixel(x*step,y*step);colors[y*cols+x]=c;val k=((c shr 19 and 31) shl 10) or ((c shr 11 and 31) shl 5) or (c shr 3 and 31);hist[k]=(hist[k]?:0)+1}
  val key=hist.maxByOrNull{it.value}?.key?:0;val tr=((key shr 10 and 31)*8);val tg=((key shr 5 and 31)*8);val tb=(key and 31)*8
  val seen=BooleanArray(colors.size);val balls=mutableListOf<Ball>()
  for(i in colors.indices){if(seen[i])continue;val c=colors[i];val r=c shr 16 and 255;val g=c shr 8 and 255;val bl=c and 255
   if(sqrt(((r-tr)*(r-tr)+(g-tg)*(g-tg)+(bl-tb)*(bl-tb)).toDouble())<65){seen[i]=true;continue}
   val q=ArrayDeque<Int>();q.add(i);seen[i]=true;var minx=i%cols;var maxx=minx;var miny=i/cols;var maxy=miny;var sr=0L;var sg=0L;var sb=0L;var n=0
   while(q.isNotEmpty()){val z=q.removeFirst();val x=z%cols;val y=z/cols;val cc=colors[z];sr+=cc shr 16 and 255;sg+=cc shr 8 and 255;sb+=cc and 255;n++;minx=min(minx,x);maxx=max(maxx,x);miny=min(miny,y);maxy=max(maxy,y)
    for(nz in intArrayOf(z-1,z+1,z-cols,z+cols)){if(nz !in colors.indices||seen[nz])continue;if(abs(nz/cols-y)>1)continue;seen[nz]=true;val nc=colors[nz];val nr=nc shr 16 and 255;val ng=nc shr 8 and 255;val nb=nc and 255;if(sqrt(((nr-tr)*(nr-tr)+(ng-tg)*(ng-tg)+(nb-tb)*(nb-tb)).toDouble())>65)q.add(nz)}
   }
   val ww=(maxx-minx+1)*step;val hh=(maxy-miny+1)*step;val d=max(ww,hh).toFloat()
   if(d in 12f..b.width*.07f && ww.toFloat()/hh in .65f..1.5f && n>2){val ar=(sr/n).toInt();val ag=(sg/n).toInt();val ab=(sb/n).toInt();balls.add(Ball(Vec((minx+maxx)*step/2f,(miny+maxy)*step/2f),d/2,ar>185&&ag>185&&ab>185))}
  }
  return balls.take(20)
 }
 private fun notification():Notification{if(Build.VERSION.SDK_INT>=26){val ch=NotificationChannel("poolguide","Pool Guide",NotificationManager.IMPORTANCE_LOW);getSystemService(NotificationManager::class.java).createNotificationChannel(ch)};return Notification.Builder(this,if(Build.VERSION.SDK_INT>=26)"poolguide" else "").setContentTitle("Pool Aim Guide فعال است").setSmallIcon(android.R.drawable.ic_menu_info_details).build()}
 private fun statusToast(s:String){android.widget.Toast.makeText(this,s,android.widget.Toast.LENGTH_LONG).show()}
 override fun onDestroy(){super.onDestroy();handler.removeCallbacksAndMessages(null);runCatching{guide?.let{wm?.removeView(it)}};runCatching{vd?.release()};runCatching{reader?.close()};runCatching{projection?.stop()}}
}
