package com.projectmanagerpro
import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

class AutomationAccessibility : AccessibilityService() {
 companion object {
  var instance: AutomationAccessibility? = null
   private set
 }
 override fun onServiceConnected(){super.onServiceConnected();instance=this}
 override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
 override fun onInterrupt() {}
 override fun onDestroy(){if(instance===this)instance=null;super.onDestroy()}
 private fun trusted(root:android.view.accessibility.AccessibilityNodeInfo):Boolean {
  val pkg=root.packageName?.toString()
  if(pkg=="com.openai.chatgpt")return true
  if(pkg!="com.android.chrome")return false
  val address=root.findAccessibilityNodeInfosByViewId("com.android.chrome:id/url_bar").singleOrNull() ?: return false
  val raw=address.text?.toString()?.trim() ?: return false
  val uri=try{android.net.Uri.parse(if(raw.contains("://"))raw else "https://"+raw)}catch(e:Exception){return false}
  return uri.scheme=="https" && uri.host=="chatgpt.com" && uri.userInfo==null
 }
 private fun targetRoot():android.view.accessibility.AccessibilityNodeInfo? {
  val active=rootInActiveWindow
  if(active!=null && trusted(active))return active
  if(active!=null && active.packageName?.toString()!=packageName && active.packageName?.toString()!="com.android.chrome")return null
  return windows.filter{it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION}.mapNotNull{it.root}.filter{trusted(it)}.singleOrNull()
 }
 data class ChatState(val ready:Boolean,val reason:String)
 fun inspectChat():ChatState {
  val root=targetRoot() ?: return ChatState(false,"Окно: "+(rootInActiveWindow?.packageName ?: "не найдено")+"; ChatGPT не подтверждён")
  if(!trusted(root))return ChatState(false,"Откройте ChatGPT")
  val queue=java.util.ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>()
  queue.add(root)
  var editors=0
  var sends=0
  var busy=false
  var draft=false
  var visited=0
  while(queue.isNotEmpty() && visited++<1500){
   val node=queue.removeFirst()
   if(node.isVisibleToUser){
    val label=(node.contentDescription?.toString() ?: node.text?.toString() ?: "").trim().lowercase(java.util.Locale.ROOT)
    if(label in setOf("stop generating","stop response","остановить генерацию","остановить ответ"))busy=true
    if(node.isEditable && node.isEnabled && !node.isPassword && node.viewIdResourceName!="com.android.chrome:id/url_bar"){
     editors++
     if(!node.isShowingHintText && !node.text.isNullOrBlank())draft=true
    }
    if(node.isClickable && label in setOf("send","send message","отправить","отправить сообщение"))sends++
   }
   for(i in 0 until node.childCount)node.getChild(i)?.let{queue.add(it)}
  }
  return when {
   queue.isNotEmpty()->ChatState(false,"Интерфейс слишком сложный")
   busy->ChatState(false,"Ответ генерируется")
   draft->ChatState(false,"Обнаружен черновик")
   editors!=1->ChatState(false,"Поле ввода не определено однозначно")
   sends!=1->ChatState(false,"Кнопка отправки не подтверждена")
   else->ChatState(true,"Элементы обнаружены")
  }
 }
 private var pendingWindow:Int?=null
 private var pendingSince=0L
 fun resetPending(){pendingWindow=null}
 fun attempt(command:String):SessionEngine.Result {
  pendingWindow?.let { window ->
   val current=targetRoot() ?: return SessionEngine.Result.UNCERTAIN
   if(current.windowId!=window || !trusted(current)){resetPending();return SessionEngine.Result.UNCERTAIN}
   if(inspectChat().reason=="Ответ генерируется"){resetPending();return SessionEngine.Result.CONFIRMED}
   if(android.os.SystemClock.elapsedRealtime()-pendingSince>=15000L){resetPending();return SessionEngine.Result.UNCERTAIN}
   return SessionEngine.Result.WAIT
  }
  val state=inspectChat()
  if(!state.ready)return if(state.reason=="Ответ генерируется") SessionEngine.Result.WAIT else SessionEngine.Result.BLOCKED
  val root=targetRoot() ?: return SessionEngine.Result.BLOCKED
  if(!trusted(root))return SessionEngine.Result.BLOCKED
  fun nodes(start:android.view.accessibility.AccessibilityNodeInfo):List<android.view.accessibility.AccessibilityNodeInfo>{
   val q=java.util.ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>();q.add(start)
   val out=mutableListOf<android.view.accessibility.AccessibilityNodeInfo>()
   while(q.isNotEmpty() && out.size<1500){val n=q.removeFirst();out.add(n);for(i in 0 until n.childCount)n.getChild(i)?.let{q.add(it)}}
   return if(q.isEmpty())out else emptyList()
  }
  val editor=nodes(root).filter{it.isVisibleToUser&&it.isEditable&&it.isEnabled&&!it.isPassword&&it.viewIdResourceName!="com.android.chrome:id/url_bar"}.singleOrNull() ?: return SessionEngine.Result.BLOCKED
  if(!editor.isShowingHintText&&!editor.text.isNullOrBlank())return SessionEngine.Result.BLOCKED
  val args=android.os.Bundle().apply{putCharSequence(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,command)}
  if(!editor.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT,args))return SessionEngine.Result.UNCERTAIN
  val updated=targetRoot() ?: return SessionEngine.Result.UNCERTAIN
  if(!trusted(updated) || updated.windowId!=root.windowId)return SessionEngine.Result.UNCERTAIN
  val current=nodes(updated)
  val composer=current.filter{it.isVisibleToUser&&it.isEditable&&it.isEnabled&&!it.isPassword&&it.viewIdResourceName!="com.android.chrome:id/url_bar"}.singleOrNull() ?: return SessionEngine.Result.UNCERTAIN
  if(composer.text?.toString()!=command)return SessionEngine.Result.UNCERTAIN
  val send=current.filter{n->
   val label=(n.contentDescription?.toString() ?: n.text?.toString() ?: "").trim().lowercase(java.util.Locale.ROOT)
   n.isVisibleToUser&&n.isEnabled&&n.isClickable&&label in setOf("send","send message","отправить","отправить сообщение")
  }.singleOrNull() ?: return SessionEngine.Result.UNCERTAIN
  if(!send.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))return SessionEngine.Result.UNCERTAIN
  pendingWindow=updated.windowId
  pendingSince=android.os.SystemClock.elapsedRealtime()
  return SessionEngine.Result.WAIT
 }
 fun completedResponse():String? {
  val root=targetRoot() ?: return null
  if(!trusted(root)||inspectChat().reason=="Ответ генерируется")return null
  val q=java.util.ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>();q.add(root)
  val answers=mutableListOf<String>();var count=0
  while(q.isNotEmpty()&&count++<1500){
   val n=q.removeFirst()
   val id=n.viewIdResourceName?.substringAfterLast('/')?.lowercase(java.util.Locale.ROOT) ?: ""
   if(n.isVisibleToUser&&!n.isEditable&&id in setOf("assistant_message","assistant_response","assistant_message_text")){
    n.text?.toString()?.takeIf{it.isNotBlank()}?.let{answers.add(it)}
   }
   for(i in 0 until n.childCount)n.getChild(i)?.let{q.add(it)}
  }
  return if(q.isEmpty())answers.lastOrNull() else null
 }
 fun detectedPackage():String? {
  val active=rootInActiveWindow?.packageName?.toString()
  if(active in setOf("com.android.chrome","com.openai.chatgpt"))return active
  if(active!=null && active!=packageName)return null
  return windows.filter{it.type==android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION}.mapNotNull{it.root?.packageName?.toString()}.filter{it in setOf("com.android.chrome","com.openai.chatgpt")}.distinct().singleOrNull()
 }
 fun activeSupportedPackage():String? {
  val root=targetRoot() ?: return null
  return root.packageName?.toString()?.takeIf{it=="com.openai.chatgpt"||it=="com.android.chrome"}
 }
}
