package com.projectmanagerpro

object ScrollControl {
 private val labels=setOf("scroll to bottom","scroll to latest","jump to bottom","scroll down","scroll to end","scroll to latest message","перейти в конец","прокрутить вниз","в конец диалога","к последнему сообщению","прокрутить до конца","перейти к последнему сообщению","прокрутить в конец","прокрутка вниз","scroll to bottom of conversation","jump to latest message","перейти к концу диалога")
 private val arrowIds=setOf("scroll-to-bottom","scroll-to-bottom-button","scroll-to-latest","jump-to-bottom","conversation-scroll-to-bottom")
 fun matches(names:List<String>,id:String?):Boolean =
  id?.lowercase(java.util.Locale.ROOT) in arrowIds || names.any{it.lowercase(java.util.Locale.ROOT).trim().trimEnd('.', '…').removeSuffix(", button").removeSuffix(", кнопка") in labels}
}

// Called only on throttled polls with no completed reply. A fixed arrow can
// remain in the same position throughout a long reply.
internal class ScrollPlan {
 enum class Action { NONE, ARROW, AREA }
 private var preferArea=false
 fun reset(){preferArea=false}
 fun next(arrows:Int,area:Boolean):Action {
  if(arrows!=1){
   reset()
   return if(arrows==0 && area)Action.AREA else Action.NONE
  }
  if(preferArea && area){reset();return Action.AREA}
  preferArea=true
  return Action.ARROW
 }
}

// A private, bounded cadence for the existing verified Chrome scroll follower.
// This changes only the interval between attempts, never the five-second
// idle-after-touch gate or the allowed target/action.
internal object NativeScrollCadence {
 const val MIN_MS=1000
 const val MAX_MS=10000
 const val STEP_MS=500
 const val DEFAULT_MS=2500
 const val MAX_PROGRESS=(MAX_MS-MIN_MS)/STEP_MS
 fun clamp(value:Int):Int=value.coerceIn(MIN_MS,MAX_MS)
 fun fromProgress(value:Int):Int=MIN_MS+value.coerceIn(0,MAX_PROGRESS)*STEP_MS
 fun progress(value:Int):Int=(clamp(value)-MIN_MS+STEP_MS/2)/STEP_MS
}
