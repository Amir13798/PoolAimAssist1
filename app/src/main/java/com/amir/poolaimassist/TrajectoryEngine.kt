package com.amir.poolaimassist
import kotlin.math.*
object TrajectoryEngine {
 private fun dot(a:Vec,b:Vec)=a.x*b.x+a.y*b.y
 private fun distPointSegment(p:Vec,a:Vec,b:Vec):Float {
  val ab=b-a; val d=dot(ab,ab); if(d<0.001f)return (p-a).len()
  val t=(dot(p-a,ab)/d).coerceIn(0f,1f); return (p-(a+ab*t)).len()
 }
 private fun blocked(a:Vec,b:Vec,balls:List<Ball>,skip:Ball,r:Float)=balls.any { it!==skip && distPointSegment(it.p,a,b)<r*1.9f }
 private fun bouncePath(start:Vec,dir:Vec,bounds:android.graphics.RectF):List<Vec> {
  var p=start; var d=dir.unit(); val out=mutableListOf(start)
  repeat(2) {
   var t=Float.POSITIVE_INFINITY; var hit:Vec?=null
   if(d.x>0){val q=(bounds.right-p.x)/d.x;if(q>1)t=q; }
   else if(d.x<0){val q=(bounds.left-p.x)/d.x;if(q>1&&q<t)t=q}
   if(d.y>0){val q=(bounds.bottom-p.y)/d.y;if(q>1&&q<t)t=q}
   else if(d.y<0){val q=(bounds.top-p.y)/d.y;if(q>1&&q<t)t=q}
   if(!t.isFinite()||t>3000f)return@repeat
   hit=p+d*t; out.add(hit!!)
   d=if(abs(hit!!.x-bounds.left)<2||abs(hit!!.x-bounds.right)<2) Vec(-d.x,d.y) else Vec(d.x,-d.y)
   p=hit!!+d*2f
  }
  return out
 }
 fun calculate(cue:Ball,balls:List<Ball>,pockets:List<Vec>,bounds:android.graphics.RectF):List<PathPlan> {
  val targets=balls.filter{!it.cue}; val all=balls
  val result=mutableListOf<PathPlan>(); val dia=cue.r*2f
  for(obj in targets) for(pocket in pockets) {
   val dir=(pocket-obj.p).unit(); if(dir.len()<.9f)continue
   val ghost=obj.p-dir*dia; val aim=(ghost-cue.p).unit()
   if(aim.len()<.9f)continue
   val cut=acos(dot(aim,dir).coerceIn(-1f,1f))*180f/PI.toFloat()
   if(cut>82f)continue
   val cueBlocked=blocked(cue.p,ghost,all,obj,cue.r)
   val objBlocked=blocked(obj.p,pocket,all,obj,cue.r)
   val cueVelocity=aim
   val objectVelocity=dir
   // Equal-mass, no-spin approximation: cue retains the component perpendicular to impact normal.
   val normal=dir
   val cueResidual=(cueVelocity-normal*dot(cueVelocity,normal)).unit()
   val after=ghost+cueResidual*dia*1.6f
   val cueEnd=(after+cueResidual*260f)
   val bank=false
   result.add(PathPlan(cue.p,ghost,obj.p,pocket,after,cueEnd,cueBlocked||objBlocked,bank,cut+(if(cueBlocked||objBlocked)1000 else 0)))
  }
  // Add a reflected-pocket bank-shot candidate for each cushion: reflect pocket over each rail.
  val reflected=listOf(Vec(2*bounds.left-pockets.first().x,pockets.first().y),Vec(2*bounds.right-pockets.first().x,pockets.first().y),
   Vec(pockets.first().x,2*bounds.top-pockets.first().y),Vec(pockets.first().x,2*bounds.bottom-pockets.first().y))
  for(obj in targets) for(rp in reflected) {
   val d=(rp-obj.p).unit(); if(d.len()<.9f)continue
   val ghost=obj.p-d*dia; val aim=(ghost-cue.p).unit()
   if(aim.len()<.9f)continue
   val cut=acos(dot(aim,d).coerceIn(-1f,1f))*180f/PI.toFloat()
   if(cut<70f)continue
   val hit=if(abs(rp.x-bounds.left)<abs(rp.x-bounds.right)&&abs(rp.x-bounds.left)<abs(rp.y-bounds.top)&&abs(rp.x-bounds.left)<abs(rp.y-bounds.bottom)) Vec(bounds.left,obj.p.y) else if(abs(rp.x-bounds.right)<abs(rp.y-bounds.top)&&abs(rp.x-bounds.right)<abs(rp.y-bounds.bottom)) Vec(bounds.right,obj.p.y) else if(abs(rp.y-bounds.top)<abs(rp.y-bounds.bottom)) Vec(obj.p.x,bounds.top) else Vec(obj.p.x,bounds.bottom)
   val isBlocked=blocked(cue.p,ghost,all,obj,cue.r)||blocked(obj.p,hit,all,obj,cue.r)||blocked(hit,pockets.first(),all,obj,cue.r)
   result.add(PathPlan(cue.p,ghost,obj.p,pockets.first(),ghost,ghost+aim*180f,isBlocked,true,cut+30f+(if(isBlocked)1000 else 0)))
  }
  return result.sortedBy{it.score}.take(12)
 }
}
