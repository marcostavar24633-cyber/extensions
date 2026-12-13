package com.projectmanagerpro
import org.junit.Assert.*
import org.junit.Test

class ScrollArrowVisionTest {
 private fun detect(dark:Boolean,centers:List<Int>,arrow:Boolean=true):ScrollArrowVision.Point? {
  val bg=if(dark)0x202020 else 0xffffff
  val fg=if(dark)0xffffff else 0x202020
  return ScrollArrowVision.find(100,60,1f){x,y->
   val ink=centers.any{cx->
    val dx=x-cx;val dy=y-30
    (dx==0 && dy in -5..5) ||
    (arrow && dy in 0..5 && (kotlin.math.abs(dx)==5-dy || kotlin.math.abs(dx)==5-dy-1)) ||
    (!arrow && dy==0 && dx in -5..5)
   }
   if(ink)fg else bg
  }
 }
 @Test fun light(){assertEquals(ScrollArrowVision.Point(50,30),detect(false,listOf(50)))}
 @Test fun dark(){assertEquals(ScrollArrowVision.Point(50,30),detect(true,listOf(50)))}
 @Test fun blank(){assertNull(detect(false,emptyList()))}
 @Test fun cross(){assertNull(detect(false,listOf(50),false))}
 @Test fun ambiguous(){assertNull(detect(false,listOf(25,75)))}
}
