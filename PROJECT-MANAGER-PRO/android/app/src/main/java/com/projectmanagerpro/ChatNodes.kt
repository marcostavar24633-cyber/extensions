package com.projectmanagerpro

import android.view.accessibility.AccessibilityNodeInfo as Node

internal fun Node.label()=(contentDescription?.takeIf{it.isNotBlank()} ?: text ?: "").toString().trim().lowercase(java.util.Locale.ROOT)
internal fun Node.canClick()=isClickable || actionList.any{it.id==Node.ACTION_CLICK}
internal fun Node.sendControl():Boolean {
  if(!isVisibleToUser || isEditable || (!canClick() && className?.toString()!="android.widget.Button"))return false
  if(sendName(label()))return true
  if(label().isNotEmpty() || className?.toString()!="android.widget.Button")return false
  if(viewIdResourceName?.substringAfterLast('/') =="send-button")return true
  val child=if(childCount==1)getChild(0) else null
  return child!=null && child.isVisibleToUser && !child.canClick() && sendName(child.label())
 }
internal fun Node.sendButton()=sendControl() && canClick()
internal fun Node.editor()=isVisibleToUser && isEditable && isEnabled && !isPassword && viewIdResourceName!="com.android.chrome:id/url_bar"
internal fun nodes(start:Node):List<Node>{
   val q=java.util.ArrayDeque<Node>();q.add(start)
   val out=mutableListOf<Node>()
   while(q.isNotEmpty() && out.size<1500){val n=q.removeFirst();out.add(n);for(i in 0 until n.childCount)n.getChild(i)?.let{q.add(it)}}
   return if(q.isEmpty())out else emptyList()
  }

internal fun Node.enterCommand(command:String):Boolean {
 val args=android.os.Bundle().apply{putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,command)}
 return editor() && command.isNotBlank() && performAction(Node.ACTION_SET_TEXT,args)
}

internal fun Node.submitOnce(input:Node,expected:String,chrome:Boolean):Boolean {
 if(windowId!=input.windowId || !input.refresh() || !input.editor())return false
 val field=Composer(input.text?.toString().orEmpty(),null,input.isShowingHintText,chrome,
  input.textSelectionStart,input.textSelectionEnd)
 if(!field.matchesInput(expected) || !refresh() || !sendButton() || !isEnabled)return false
 return performAction(Node.ACTION_CLICK)
}
