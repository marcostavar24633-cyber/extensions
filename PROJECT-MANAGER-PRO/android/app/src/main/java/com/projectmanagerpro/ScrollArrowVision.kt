package com.projectmanagerpro

/** Conservative local detector for a vertical down-arrow glyph. No image storage. */
object ScrollArrowVision {
 data class Point(val x:Int,val y:Int)
 fun find(width:Int,height:Int,density:Float,pixel:(Int,Int)->Int):Point? {
  if(width<32 || height<32 || density<=0f)return null
  val d=(5*density).toInt().coerceAtLeast(2)
  val step=(density/2).toInt().coerceAtLeast(1)
  fun lum(x:Int,y:Int):Int {
   val c=pixel(x,y)
   return ((c shr 16 and 255)*3+(c shr 8 and 255)*6+(c and 255))/10
  }
  val hits=mutableListOf<Point>()
  for(y in 2*d until height-2*d step step)for(x in 2*d until width-2*d step step){
   val left=lum(x-2*d,y);val right=lum(x+2*d,y)
   if(kotlin.math.abs(left-right)>35)continue
   val bg=(left+right)/2
   val sign=if(lum(x,y)>bg)1 else -1
   fun ink(a:Int,b:Int)=sign*(lum(a,b)-bg)>65
   if(ink(x,y-d)&&ink(x,y)&&ink(x,y+d)&&ink(x-d,y)&&ink(x+d,y)&&
      ink(x-d/2,y+d/2)&&ink(x+d/2,y+d/2)&&
      !ink(x-d,y-d)&&!ink(x+d,y-d)&&!ink(x-d,y+d)&&!ink(x+d,y+d)){
    if(hits.none{kotlin.math.abs(it.x-x)<d && kotlin.math.abs(it.y-y)<d})hits.add(Point(x,y))
    if(hits.size>1)return null
   }
  }
  return hits.singleOrNull()
 }
}
