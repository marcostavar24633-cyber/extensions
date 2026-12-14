package com.projectmanagerpro

import org.junit.Test
import kotlin.math.pow

class ProThemeTest {
 private fun luminance(color:Int):Double {
  fun channel(shift:Int):Double {
   val value=((color ushr shift) and 255)/255.0
   return if(value<=0.04045)value/12.92 else ((value+0.055)/1.055).pow(2.4)
  }
  return .2126*channel(16)+.7152*channel(8)+.0722*channel(0)
 }
 @Test fun textContrast(){
  with(ProTheme){
   for(surface in listOf(bg,panel,raised))
    for(label in listOf(text,muted,accent,amber))
     check((luminance(label)+.05)/(luminance(surface)+.05)>=4.5)
   for(fill in listOf(accent,green,red,0xff9876db.toInt()))
    check((luminance(fill)+.05)/(luminance(ink)+.05)>=4.5)
  }
 }
}
