package com.projectmanagerpro
import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

import android.view.accessibility.AccessibilityNodeInfo as Node
import android.view.accessibility.AccessibilityWindowInfo as Win

class AutomationAccessibility : AccessibilityService() {
 companion object {
  var instance: AutomationAccessibility? = null
   private set
 }
 override fun onServiceConnected(){super.onServiceConnected();instance=this}
 private var recent:Target?=null
 var bound:Target?=null
  private set
 private fun Node.key()=Target(packageName.toString(),windowId)
 override fun onAccessibilityEvent(event: AccessibilityEvent?) {
  if(event?.eventType==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && event.packageName?.toString()!=packageName)
   recent=Target(event.packageName.toString(),event.windowId)
 }
 private fun foreground():Node? {
  val active=rootInActiveWindow
  if(active!=null && active.packageName?.toString()!=packageName)return active
  if(active==null)return windows.singleOrNull{it.type==Win.TYPE_APPLICATION && it.isActive}?.root
  val apps=windows.filter{it.type==Win.TYPE_APPLICATION}
  val focused=apps.filter{it.isActive || it.isFocused}
  return (if(focused.isEmpty())apps else focused).singleOrNull()?.root
 }
 fun discover():Target?=foreground()?.key()?.takeIf{it.supported}
 fun bind(target:Target):Boolean {
  if(discover()!=target)return false
  bound=target
  return true
 }
 fun report():String {
  val current=foreground()
  val list=windows.take(8).joinToString{"#${it.id}/${it.type}"+(if(it.isActive)" A" else "")+(if(it.isFocused)" F" else "")}
  return "Выбрано: ${bound ?: "—"}\nАктивно: ${current?.key() ?: "—"}\nСобытие: ${recent ?: "—"}\nОкна: $list\n"+inspectChat().reason
 }
 override fun onInterrupt() {}
 override fun onDestroy(){if(instance===this)instance=null;super.onDestroy()}
 private fun trusted(root:android.view.accessibility.AccessibilityNodeInfo):Boolean {
  val pkg=root.packageName?.toString()
  if(pkg=="com.openai.chatgpt")return true
  if(pkg!="com.android.chrome")return false
  val address=root.findAccessibilityNodeInfosByViewId("com.android.chrome:id/url_bar").singleOrNull() ?: return false
  return address.isVisibleToUser && !address.isFocused && chatOrigin(address.text?.toString() ?: "")
 }
 private fun targetRoot():Node? = rootInActiveWindow?.takeIf{it.key()==bound && trusted(it)}
 private fun Node.label()=(contentDescription ?: text ?: "").toString().trim().lowercase(java.util.Locale.ROOT)
 private fun Node.sendButton()=isVisibleToUser && isClickable && label() in setOf("send","send message","отправить","отправить сообщение")
 private fun Node.composerHint():Boolean {
  val id=viewIdResourceName?.substringAfterLast('/')
  val hint=(hintText ?: contentDescription ?: if(isShowingHintText)text else null)?.toString()?.lowercase(java.util.Locale.ROOT)
  return id in setOf("prompt-textarea","composer","message_input") ||
   hint in setOf("ask anything","message chatgpt","спросите что-нибудь","спросите о чём угодно","написать сообщение chatgpt")
 }
 data class ChatState(val ready:Boolean,val reason:String)
 fun inspectChat():ChatState {
  val root=foreground() ?: return ChatState(false,"Активное окно неоднозначно или недоступно")
  if(root.key()!=bound)return ChatState(false,"Вернитесь в выбранное окно или привяжите его")
  if(rootInActiveWindow?.key()!=bound)return ChatState(false,"Верните фокус выбранному окну")
  if(!trusted(root))return ChatState(false,"Адрес не подтверждён. Откройте chatgpt.com в Chrome с видимой строкой адреса")
  val queue=java.util.ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>()
  queue.add(root)
  var editors=0
  var knownComposer=false
  var sends=0
  var busy=false
  var draft=false
  var visited=0
  while(queue.isNotEmpty() && visited++<1500){
   val node=queue.removeFirst()
   if(node.isVisibleToUser){
    val label=node.label()
    if(node.isClickable && label in setOf("stop","остановить","stop generating","stop response","остановить генерацию","остановить ответ"))busy=true
    if(node.isEditable && node.isEnabled && !node.isPassword && node.viewIdResourceName!="com.android.chrome:id/url_bar"){
     editors++;knownComposer=node.composerHint()
     if(!node.isShowingHintText && !node.text.isNullOrEmpty())draft=true
    }
    if(node.sendButton())sends++
   }
   for(i in 0 until node.childCount)node.getChild(i)?.let{queue.add(it)}
  }
  return when {
   queue.isNotEmpty()->ChatState(false,"Интерфейс слишком сложный")
   busy->ChatState(false,"Ответ генерируется")
   draft->ChatState(false,"Обнаружен черновик")
   editors!=1->ChatState(false,"Поле ввода не определено однозначно")
   sends>1 || (sends==0 && !knownComposer)->ChatState(false,"Кнопка отправки не подтверждена")
   else->ChatState(true,"Элементы обнаружены")
  }
 }
 private val gate=ResponseGate()
 fun completedResponse(strict:Boolean):String? {
  val state=inspectChat()
  return gate.observe(if(state.ready)answer() else null,!state.ready,android.os.SystemClock.elapsedRealtime(),strict)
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
  gate.begin(answer())
  if(targetRoot()?.key()!=root.key() || !editor.refresh() || (!editor.isShowingHintText && !editor.text.isNullOrEmpty()))return SessionEngine.Result.BLOCKED
  if(!editor.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT,args))return SessionEngine.Result.UNCERTAIN
  val updated=targetRoot() ?: return SessionEngine.Result.UNCERTAIN
  if(!trusted(updated) || updated.windowId!=root.windowId)return SessionEngine.Result.UNCERTAIN
  val current=nodes(updated)
  val composer=current.filter{it.isVisibleToUser&&it.isEditable&&it.isEnabled&&!it.isPassword&&it.viewIdResourceName!="com.android.chrome:id/url_bar"}.singleOrNull() ?: return SessionEngine.Result.UNCERTAIN
  if(composer.text?.toString()!=command)return SessionEngine.Result.UNCERTAIN
  val send=current.filter{it.isEnabled && it.sendButton()}.singleOrNull() ?: return SessionEngine.Result.UNCERTAIN
  if(targetRoot()?.key()!=root.key() || !composer.refresh() || composer.text?.toString()!=command || !send.refresh() || !send.isEnabled || !send.sendButton())return SessionEngine.Result.UNCERTAIN
  if(!send.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))return SessionEngine.Result.UNCERTAIN
  pendingWindow=updated.windowId
  pendingSince=android.os.SystemClock.elapsedRealtime()
  return SessionEngine.Result.WAIT
 }
 private fun answer():String? {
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
}
