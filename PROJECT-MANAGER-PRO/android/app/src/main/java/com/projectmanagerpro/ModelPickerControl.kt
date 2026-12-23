package com.projectmanagerpro

import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo as Node

/** Read only a unique visible model label and its adjacent semantic slider. */
internal object ModelPickerControl {
 data class Snapshot(val slider:Node,val level:SolLevel,val min:Float,val max:Float,val current:Float)
 fun inspect(root:Node):Snapshot? {
  val visible=nodes(root).filter{it.isVisibleToUser && it.isEnabled && !it.isEditable && !it.isPassword && it.windowId==root.windowId}
  val opener=visible.filter{it.canClick() && it.label() in setOf("выбрать модель","select model","choose model")}
  if(opener.size!=1)return null
  val label=visible.filter{SolLevel.parse(it.label())!=null}.singleOrNull() ?: return null
  val level=SolLevel.parse(label.label()) ?: return null
  val slider=visible.filter{
   it.className?.toString()=="android.widget.SeekBar" && it.rangeInfo!=null &&
   it.actionList.any{a->a.id==Node.AccessibilityAction.ACTION_SET_PROGRESS.id}
  }.singleOrNull() ?: return null
  // The range and model label must share a small local container, not the whole chat.
  val group=generateSequence(label.parent){it.parent}.take(2).firstOrNull{p->
   p!=root && p.childCount in 2..6 && nodes(p).any{it==slider}
  } ?: return null
  if(group.windowId!=root.windowId)return null
  val range=slider.rangeInfo ?: return null
  if(ModelPickerPolicy.target(label.label(),range.min,range.max,range.current,level)==null)return null
  return Snapshot(slider,level,range.min,range.max,range.current)
 }
 fun change(snapshot:Snapshot,requested:SolLevel):Boolean {
  val value=ModelPickerPolicy.target("6.2 Sol "+snapshot.level.title,snapshot.min,snapshot.max,snapshot.current,requested) ?: return false
  if(requested==snapshot.level)return true
  return snapshot.slider.performAction(Node.AccessibilityAction.ACTION_SET_PROGRESS.id,Bundle().apply{
   putFloat(Node.ACTION_ARGUMENT_PROGRESS_VALUE,value)
  })
 }
}
