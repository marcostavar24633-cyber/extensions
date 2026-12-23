package com.projectmanagerpro

import java.util.Locale

/** Only the two visually confirmed Sol positions; never infer others. */
internal enum class SolLevel(val position:Float,val title:String) {
 INSTANT(0f,"Instant"), MEDIUM(1f,"Средний");
 companion object {
  fun parse(label:String):SolLevel?=when(label.trim().lowercase(Locale.ROOT)){
   "6.2 sol instant"->INSTANT
   "6.2 sol средний","6.2 sol medium"->MEDIUM
   else->null
  }
 }
}
internal object ModelPickerPolicy {
 fun isOpener(label:String):Boolean=label.trim().lowercase(Locale.ROOT) in setOf("выбрать модель","select model","choose model")
 fun target(label:String,min:Float,max:Float,current:Float,requested:SolLevel):Float? {
  val selected=SolLevel.parse(label) ?: return null
  return requested.position.takeIf { min==0f && max==4f && current==selected.position }
 }
}
