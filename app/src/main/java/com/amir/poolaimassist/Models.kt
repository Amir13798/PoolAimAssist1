package com.amir.poolaimassist
import kotlin.math.sqrt
data class Vec(val x:Float,val y:Float) {
 operator fun plus(v:Vec)=Vec(x+v.x,y+v.y)
 operator fun minus(v:Vec)=Vec(x-v.x,y-v.y)
 operator fun times(s:Float)=Vec(x*s,y*s)
 fun len()=sqrt(x*x+y*y)
 fun unit():Vec { val l=len(); return if(l<0.001f) Vec(0f,0f) else this*(1f/l) }
}
data class Ball(val p:Vec,val r:Float,val cue:Boolean)
data class PathPlan(val cueStart:Vec,val ghost:Vec,val objectStart:Vec,val pocket:Vec,val cueAfter:Vec,val cueEnd:Vec,val blocked:Boolean,val bank:Boolean,val score:Float,val cutAngle:Float=0f,val bankPoint:Vec?=null,val comboPoint:Vec?=null,val comboTarget:Vec?=null,val aimEnd:Vec?=null)
