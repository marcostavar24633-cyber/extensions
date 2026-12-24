package com.projectmanagerpro

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo as Node

/** Read only a unique visible model label and its adjacent semantic slider. */
internal object ModelPickerControl {
 data class Snapshot(val slider:Node,val level:SolLevel,val min:Float,val max:Float,val current:Float,val bounds:ModelBounds)
 private fun visible(root:Node)=nodes(root).filter{it.isVisibleToUser && it.isEnabled && !it.isEditable && !it.isPassword && it.windowId==root.windowId}
 private fun namedOpener(node:Node)=listOfNotNull(node.text?.toString(),node.contentDescription?.toString()).any{
  ModelPickerPolicy.isOpener(it)
 }
 private fun modelButton(node:Node)=ModelPickerPolicy.isComposerModelButton(
  node.className?.toString()=="android.widget.Button",node.canClick(),
  listOfNotNull(node.text?.toString(),node.contentDescription?.toString()))
 private fun composerButtons(root:Node,visible:List<Node>):List<Node> {
  val editor=nodes(root).filter{it.isVisibleToUser && it.windowId==root.windowId && it.editor()}.singleOrNull() ?: return emptyList()
  val candidates=visible.filter(::modelButton).distinct()
  // Only a bounded, local composer subtree. An explicit button name suffices to
  // open the menu; choosing a level still requires the separate Sol/range proof.
  for(group in generateSequence(editor.parent){it.parent}.take(5)){
   if(group==root || group.windowId!=root.windowId)break
   val children=nodes(group)
   if(children.isEmpty() || children.size>64 || group.childCount !in 2..12)continue
   val local=candidates.filter{candidate->children.any{it==candidate}}
   if(local.isNotEmpty())return local
  }
  return emptyList()
 }
 fun opener(root:Node):Node? {
  val visible=visible(root)
  if(visible.any{it.className?.toString()=="android.widget.SeekBar" || it.rangeInfo!=null})return null
  return composerButtons(root,visible).singleOrNull()
 }
 fun inspect(root:Node):Snapshot? {
  val visible=visible(root)
  val opener=visible.filter{it.canClick() && namedOpener(it)}.distinct()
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
  val openers=visible.count{it.canClick() && namedOpener(it)}
  val local=composerButtons(root,visible).size
  val labels=visible.count{SolLevel.parse(it.label())!=null}
  val sliders=visible.count{it.className?.toString()=="android.widget.SeekBar"}
  val ranges=visible.count{it.rangeInfo!=null}
  return "MODEL_TREE: кнопки=$openers, в редакторе=$local, метки=$labels, ползунки=$sliders, диапазоны=$ranges"
 }
}
