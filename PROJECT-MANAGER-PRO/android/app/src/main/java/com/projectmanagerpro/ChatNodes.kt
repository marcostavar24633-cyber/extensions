package com.projectmanagerpro

import android.view.accessibility.AccessibilityNodeInfo as Node

internal fun Node.label()=(contentDescription?.takeIf{it.isNotBlank()} ?: text ?: "").toString().trim().lowercase(java.util.Locale.ROOT)
internal fun Node.canClick()=isClickable || actionList.any{it.id==Node.ACTION_CLICK}
private fun Node.namedSend():Boolean {
 val name=label()
 if(name.isNotEmpty())return sendName(name)
 val tooltip=if(android.os.Build.VERSION.SDK_INT>=28)tooltipText else null
 if(!tooltip.isNullOrBlank())return sendName(tooltip.toString())
 return actionList.any{it.id==Node.ACTION_CLICK && sendName(it.label?.toString().orEmpty())}
}

internal fun Node.sendControl():Boolean {
 if(!isVisibleToUser || isEditable || isPassword)return false
 val button=className?.toString() in setOf("android.widget.Button","android.widget.ImageButton")
 if(!canClick() && !button)return false
 if(namedSend())return true
 if(label().isNotEmpty())return false
 if(button && viewIdResourceName?.substringAfterLast('/')=="send-button")return true
 // Some Chromium builds expose the accessible name on a nested icon.
 var node=this
 repeat(3){
  if(node.childCount!=1)return false
  node=node.getChild(0) ?: return false
  if(!node.isVisibleToUser || node.isEditable || node.canClick())return false
  if(node.namedSend())return true
  if(node.label().isNotEmpty())return false
 }
 return false
}

internal fun List<Node>.buttonReport():String {
 val buttons=filter{it.isVisibleToUser && it.canClick() && !it.isEditable}
 val named=buttons.count{it.label().isNotBlank()}
 val candidates=buttons.map{it.label()}.filter{
  it.startsWith("отправить ") || it.startsWith("send ")
 }.distinct().map{it.length}
 return "Активных элементов ${buttons.size}, с названием $named, длины меток отправки $candidates"
}
internal fun Node.sendButton()=sendControl() && canClick()
internal fun Node.editor()=isVisibleToUser && isEditable && isEnabled && !isPassword && viewIdResourceName!="com.android.chrome:id/url_bar"
internal fun nodes(start:Node):List<Node> = uniqueTree(start){parent->
 val count=parent.childCount
 if(count>TREE_LIMIT)return@uniqueTree null
 List(count){parent.getChild(it) ?: return@uniqueTree null}
}.orEmpty()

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

// An opt-in shortcut, never a retry. Carry Ctrl in both events so no separate
// modifier key can remain pressed when the Android input connection changes.
internal fun ctrlEnter(dispatch:(android.view.KeyEvent)->Unit) {
 val time=android.os.SystemClock.uptimeMillis()
 val ctrl=android.view.KeyEvent.META_CTRL_ON or android.view.KeyEvent.META_CTRL_LEFT_ON
 fun key(action:Int)=android.view.KeyEvent(time,time,action,android.view.KeyEvent.KEYCODE_ENTER,
  0,ctrl,android.view.KeyCharacterMap.VIRTUAL_KEYBOARD,0,0,android.view.InputDevice.SOURCE_KEYBOARD)
 dispatch(key(android.view.KeyEvent.ACTION_DOWN))
 dispatch(key(android.view.KeyEvent.ACTION_UP))
}

internal fun Node.hasSendAction():Boolean =
 android.os.Build.VERSION.SDK_INT>=30 && isFocused && editor() &&
 actionList.any{it.id==Node.AccessibilityAction.ACTION_IME_ENTER.id && sendName(it.label?.toString().orEmpty())}

internal fun Node.scrollConversation(expectedWindow:Int):Boolean {
 if(windowId!=expectedWindow || !isVisibleToUser || !isScrollable || isEditable || isPassword)return false
 val supported=actionList.map{it.id}
 return listOf(Node.AccessibilityAction.ACTION_SCROLL_DOWN.id,Node.ACTION_SCROLL_FORWARD)
  .any{it in supported && performAction(it)}
}
