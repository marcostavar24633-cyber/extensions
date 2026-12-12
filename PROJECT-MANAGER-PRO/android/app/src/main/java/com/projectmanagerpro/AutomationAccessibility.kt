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
 data class ChatState(val ready:Boolean,val reason:String)
 fun inspectChat():ChatState {
  val root=rootInActiveWindow ?: return ChatState(false,"Нет активного окна")
  if(root.packageName?.toString()!="com.openai.chatgpt")return ChatState(false,"Откройте ChatGPT")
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
    if(node.isEditable && node.isEnabled && !node.isPassword){
     editors++
     if(!node.isShowingHintText && !node.text.isNullOrBlank())draft=true
    }
    if(node.isClickable && node.isEnabled && label in setOf("send","send message","отправить","отправить сообщение"))sends++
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
 fun activeSupportedPackage():String? {
  val root=rootInActiveWindow ?: return null
  return root.packageName?.toString()?.takeIf{it=="com.openai.chatgpt"||it=="com.android.chrome"}
 }
}
