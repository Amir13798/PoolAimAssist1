package com.amir.poolaimassist
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import kotlin.math.roundToInt

class OverlayView(c:Context):View(c) {
 @Volatile var plans:List<PathPlan> = emptyList()
 @Volatile var balls:List<Ball> = emptyList()
 @Volatile var pockets:List<Vec> = emptyList()
 @Volatile var selectedPlanIndex=0
 @Volatile var lineThickness=5f
 @Volatile var showAllPaths=true
 @Volatile var showAim=true
 @Volatile var showObjectPath=true
 @Volatile var showCueAfter=true
 @Volatile var showBank=true
 @Volatile var showCombo=true
 @Volatile var showBalls=true
 @Volatile var showExtendedAim=true
 @Volatile var showCollisionMarker=true
 @Volatile var showObjectDestination=true
 @Volatile var showCueRailMarker=true
 val visiblePlans:List<PathPlan>
  get() = plans.filter { (showBank || !it.bank) && (showCombo || it.comboPoint == null) }
 private val p=Paint(Paint.ANTI_ALIAS_FLAG)
 private fun marker(c:Canvas,v:Vec,color:Int,label:String,r:Float=12f) {
  p.style=Paint.Style.STROKE;p.color=color;p.strokeWidth=(lineThickness*0.75f).coerceAtLeast(2f)
  c.drawCircle(v.x,v.y,r,p);c.drawLine(v.x-r*1.6f,v.y,v.x+r*1.6f,v.y,p)
  c.drawLine(v.x,v.y-r*1.6f,v.x,v.y+r*1.6f,p)
  p.style=Paint.Style.FILL;p.textSize=25f
  p.typeface=android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT,android.graphics.Typeface.BOLD)
  c.drawText(label,v.x+r+7f,v.y-r-5f,p)
 }
 override fun onDraw(c:Canvas) {
  super.onDraw(c)
  if(showBalls) {
   p.style=Paint.Style.STROKE;p.strokeWidth=3f
   balls.forEach{p.color=if(it.cue)Color.WHITE else Color.LTGRAY;c.drawCircle(it.p.x,it.p.y,it.r,p)}
   p.color=Color.CYAN;pockets.forEach{c.drawCircle(it.x,it.y,15f,p)}
  }
  if(!showAllPaths)return
  val options=visiblePlans
  if(options.isEmpty())return
  val index=selectedPlanIndex.coerceIn(0,options.lastIndex)
  val best=options[index]
  if(showAim) {
   p.style=Paint.Style.STROKE;p.color=if(best.blocked)Color.RED else Color.YELLOW;p.strokeWidth=lineThickness
   c.drawLine(best.cueStart.x,best.cueStart.y,best.ghost.x,best.ghost.y,p)
   if(showExtendedAim) {
    val d=(best.ghost-best.cueStart).unit();val e=best.aimEnd ?: (best.ghost+d*220f)
    p.strokeWidth=(lineThickness*0.55f).coerceAtLeast(2f)
    c.drawLine(best.ghost.x,best.ghost.y,e.x,e.y,p)
   }
   if(showCollisionMarker) marker(c,best.ghost,Color.YELLOW,"نقطه برخورد",13f)
  }
  if(showObjectPath) {
   p.style=Paint.Style.STROKE;p.color=Color.GREEN;p.strokeWidth=lineThickness
   val combo=best.comboPoint
   val comboTarget=best.comboTarget
   when {
    combo!=null && comboTarget!=null -> if(showCombo) {
     c.drawLine(best.objectStart.x,best.objectStart.y,combo.x,combo.y,p)
     c.drawLine(comboTarget.x,comboTarget.y,best.pocket.x,best.pocket.y,p)
     marker(c,combo,Color.CYAN,"برخورد ترکیبی",11f)
     if(showObjectDestination) marker(c,best.pocket,Color.GREEN,"مقصد توپ هدف",14f)
    }
    best.bank -> if(showBank) {
     val hit=best.bankPoint
     if(hit!=null) {
      c.drawLine(best.objectStart.x,best.objectStart.y,hit.x,hit.y,p)
      c.drawLine(hit.x,hit.y,best.pocket.x,best.pocket.y,p)
      marker(c,hit,Color.CYAN,"برخورد به باند",11f)
      if(showObjectDestination) marker(c,best.pocket,Color.GREEN,"مقصد توپ هدف",14f)
     }
    }
    else -> {
     c.drawLine(best.objectStart.x,best.objectStart.y,best.pocket.x,best.pocket.y,p)
     if(showObjectDestination) marker(c,best.pocket,Color.GREEN,"مقصد توپ هدف",14f)
    }
   }
  }
  if(showCueAfter) {
   p.style=Paint.Style.STROKE;p.color=Color.MAGENTA;p.strokeWidth=lineThickness*0.85f
   c.drawLine(best.ghost.x,best.ghost.y,best.cueAfter.x,best.cueAfter.y,p)
   c.drawLine(best.cueAfter.x,best.cueAfter.y,best.cueEnd.x,best.cueEnd.y,p)
   if(showCueRailMarker) marker(c,best.cueEnd,Color.MAGENTA,"برخورد سفید با باند",14f)
  }
  p.style=Paint.Style.FILL;p.color=Color.WHITE;p.textSize=25f
  val kind=when { best.comboPoint!=null -> "ترکیبی"; best.bank -> "بانکی"; else -> "مستقیم" }
  val state=if(best.blocked)" • مانع احتمالی" else " • مسیر باز"
  c.drawText("مسیر ${index+1}/${options.size} • زاویه برش: ${best.cutAngle.roundToInt()}° • $kind$state",18f,(height-28f).coerceAtLeast(32f),p)
 }
}
