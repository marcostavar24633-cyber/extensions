package com.projectmanagerpro

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo as Node

/** Read only a unique visible model label and its adjacent semantic slider. */
internal object ModelPickerControl {
 data class Snapshot(val slider:Node,val level:SolLevel,val min:Float,val max:Float,val current:Float,val bounds:ModelBounds)
 private fun visible(root:Node)=nodes(root).filter{it.isVisibleToUser && it.isEnabled && !it.isEditable && !it.isPassword && it.windowId==root.windowId}
 // Only an explicitly labelled semantic button, plus a unique known Sol label.
 // If a slider already exists, never click the opener to toggle an ambiguous menu.
 fun opener(root:Node):Node? {
  val visible=visible(root)
  if(visible.any{it.className?.toString()=="android.widget.SeekBar" || it.rangeInfo!=null})return null
  val label=visible.filter{SolLevel.parse(it.label())!=null}.singleOrNull() ?: return null
  val explicit=visible.filter{
   it.className?.toString()=="android.widget.Button" && it.canClick() && ModelPickerPolicy.isOpener(it.label())
  }
  if(explicit.size>1)return null
  val button=explicit.singleOrNull() ?: label.takeIf{
   it.className?.toString()=="android.widget.Button" && it.canClick()
  } ?: return null
  // Anchor the model control to the confirmed composer, never to message content.
  val editor=nodes(root).filter{it.isVisibleToUser && it.windowId==root.windowId && it.editor()}.singleOrNull() ?: return null
  val group=generateSequence(button.parent){it.parent}.take(3).firstOrNull{p->
   p!=root && p.windowId==root.windowId && p.childCount in 2..8 &&
    nodes(p).let{children->children.any{it==label} && children.any{it==editor}}
  } ?: return null
  return button.takeIf{group.windowId==root.windowId}
 }
 fun inspect(root:Node):Snapshot? {
  val visible=visible(root)
  val opener=visible.filter{it.canClick() && ModelPickerPolicy.isOpener(it.label())}
  if(opener.size!=1)return null
  val label=visible.filter{SolLevel.parse(it.label())!=null}.singleOrNull() ?: return null
  val level=SolLevel.parse(label.label()) ?: return null
  val slider=visible.filter{
   it.className?.toString()=="android.widget.SeekBar" && it.rangeInfo!=null
  }.singleOrNull() ?: return null
  // The range and model label must share a small local container, not the whole chat.
  val group=generateSequence(label.parent){it.parent}.take(2).firstOrNull{p->
   p!=root && p.childCount in 2..6 && nodes(p).any{it==slider}
  } ?: return null
  if(group.windowId!=root.windowId)return null
  val range=slider.rangeInfo ?: return null
  if(ModelPickerPolicy.target(label.label(),range.min,range.max,range.current,level)==null)return null
  val box=Rect().also{slider.getBoundsInScreen(it)}
  return Snapshot(slider,level,range.min,range.max,range.current,ModelBounds(box.left,box.top,box.right,box.bottom))
 }
 /** Only structural counters; never record labels, addresses or chat contents. */
 fun diagnostic(root:Node):String {
  val visible=visible(root)
  val openers=visible.count{it.canClick() && ModelPickerPolicy.isOpener(it.label())}
  val labels=visible.count{SolLevel.parse(it.label())!=null}
  val sliders=visible.count{it.className?.toString()=="android.widget.SeekBar"}
  val ranges=visible.count{it.className?.toString()=="android.widget.SeekBar" && it.rangeInfo!=null}
  return "MODEL_TREE: кнопки=$openers, метки=$labels, ползунки=$sliders, диапазоны=$ranges"
 }
}
