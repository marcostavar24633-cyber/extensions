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
 fun isComposerModelButton(button:Boolean,clickable:Boolean,labels:List<String>):Boolean =
  button && clickable && labels.any{isOpener(it) || SolLevel.parse(it)!=null}
 fun target(label:String,min:Float,max:Float,current:Float,requested:SolLevel):Float? {
  val selected=SolLevel.parse(label) ?: return null
  return requested.position.takeIf { min==0f && max==4f && current==selected.position }
 }
}


/** Geometry derived from the confirmed live horizontal slider, never stored screen coordinates. */
internal data class ModelBounds(val left:Int,val top:Int,val right:Int,val bottom:Int) {
 val width get()=right-left
 val height get()=bottom-top
 fun contains(other:ModelBounds)=other.width>0 && other.height>0 &&
  left<=other.left && top<=other.top && right>=other.right && bottom>=other.bottom
 fun overlaps(other:ModelBounds)=left<other.right && right>other.left && top<other.bottom && bottom>other.top
}
internal data class ModelDrag(val startX:Float,val endX:Float,val y:Float)
internal object ModelDragPolicy {
 fun plan(bounds:ModelBounds,window:ModelBounds,level:SolLevel,min:Float,max:Float,current:Float,
          requested:SolLevel,obstacles:List<ModelBounds>):ModelDrag? {
  val target=ModelPickerPolicy.target("6.2 Sol "+level.title,min,max,current,requested) ?: return null
  if(target==current || !window.contains(bounds) || bounds.left<0 || bounds.top<0 ||
     bounds.width<80 || bounds.height<8 || bounds.width.toLong()<4L*bounds.height ||
     obstacles.any{it.overlaps(bounds)})return null
  // The actual thumb center is not exposed by Android. Use half the control height
  // as an endpoint inset, and accept only a wide track with separated positions.
  val inset=bounds.height/2f
  val track=bounds.width-2*inset
  if(track/4f < bounds.height/2f)return null
  fun x(value:Float)=bounds.left+inset+track*(value-min)/(max-min)
  return ModelDrag(x(current),x(target),bounds.top+bounds.height/2f)
 }
}


/** A short-lived preflight permits only one verified menu operation, not a send. */
internal object ModelMenuSafety {
 const val MAX_AGE_MS=10000L
 const val WAIT_MS=7000L
 const val POLL_MS=350L
 fun canWait(ageMs:Long,observations:Int):Boolean = ageMs in 0L until WAIT_MS && observations in 1 until 20
 fun permits(ageMs:Long,unchanged:Boolean,visibleEditors:Int,emptyEditorConfirmed:Boolean,
             generating:Boolean,keyboard:Boolean,verifiedMenu:Boolean):Boolean =
  ageMs in 0L..MAX_AGE_MS && unchanged && verifiedMenu && !generating && !keyboard &&
   (visibleEditors==0 || (visibleEditors==1 && emptyEditorConfirmed))
}
