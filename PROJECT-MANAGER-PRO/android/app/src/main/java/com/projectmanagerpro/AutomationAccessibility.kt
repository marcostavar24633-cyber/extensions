package com.projectmanagerpro
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.view.inputmethod.EditorInfo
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
  if(event?.eventType==AccessibilityEvent.TYPE_VIEW_CLICKED && !manual && pendingWindow==event.windowId &&
    event.packageName?.toString()==bound?.pkg && event.eventTime>=dispatchTime && event.source==preparedButton)
   clickObserved=true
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
  return "Выбрано: ${bound ?: "—"}\nАктивно: ${current?.key() ?: "—"}\nСобытие: ${recent ?: "—"}\nОкна: $list\n"+inspectChat().reason+"\n"+scrollDiagnostic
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
 private fun Node.snapshot()=Composer(text?.toString().orEmpty(),hintText?.toString(),isShowingHintText,
  bound?.pkg=="com.android.chrome",textSelectionStart,textSelectionEnd)
 private fun Node.composerHint():Boolean {
  val id=viewIdResourceName?.substringAfterLast('/')
  val hint=(hintText ?: contentDescription ?: if(isShowingHintText)text else null)?.toString()?.lowercase(java.util.Locale.ROOT)
  return id in setOf("prompt-textarea","composer","message_input") ||
   knownHint(hint)
 }
 data class ChatState(val ready:Boolean,val reason:String,val transientFocus:Boolean=false,val commandPresent:Boolean=false,val generating:Boolean=false,val inputClear:Boolean=false)
 private var refreshAfterAction=false
 fun inspectChat():ChatState {
  if(refreshAfterAction){
   refreshAfterAction=false
   if(android.os.Build.VERSION.SDK_INT>=33)clearCache()
  }
  val root=rootInActiveWindow
  if(root==null || root.packageName?.toString()==packageName ||
    windows.any{it.type==Win.TYPE_INPUT_METHOD && it.id==root.windowId}){
   val otherApp=windows.any{it.type==Win.TYPE_APPLICATION && (it.isActive || it.isFocused) && it.id!=bound?.id}
   return ChatState(false,"Ждём возврата фокуса в выбранное окно",!otherApp && bound!=null)
  }
  if(root.key()!=bound)return ChatState(false,"Вернитесь в выбранное окно или привяжите его")
  if(!trusted(root))return ChatState(false,"Адрес не подтверждён. Откройте chatgpt.com в Chrome с видимой строкой адреса")
  val queue=java.util.ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>()
  queue.add(root)
  var editors=0
  var knownComposer=false
  var sends=0
  var busy=false
  var field:Composer?=null
  var disabled=false
  var visited=0
  while(queue.isNotEmpty() && visited++<5000){
   val node=queue.removeFirst()
   if(node.isVisibleToUser){
    val label=node.label()
    if(node.canClick() && label in setOf("stop generating response","остановить создание ответа","остановить генерацию ответа","stop","остановить","stop generating","stop response","остановить генерацию","остановить ответ"))busy=true
    if(node.editor()){
     editors++;knownComposer=node.composerHint()
     field=node.snapshot()
    }
    if(node.sendControl()){sends++;disabled=!node.isEnabled}
   }
   for(i in 0 until node.childCount)node.getChild(i)?.let{queue.add(it)}
  }
  return when {
   queue.isNotEmpty()->ChatState(false,"Интерфейс слишком сложный")
   busy && staged!=null->ChatState(false,"Генерация началась до отправки")
   pendingWindow!=null && editors==1 && field?.matchesInput(clickedText.orEmpty())==true->
    ChatState(true,"Команда ещё в поле · повтор отключён",commandPresent=true)
   pendingWindow!=null && editors==0->ChatState(true,"Ждём обновления поля")
   busy && (pendingWindow==null || (editors==1 && field?.empty(true)==true))->ChatState(false,"Ответ генерируется",generating=true)
   staged!=null && editors==0 && age()<10000->ChatState(true,"Ожидание поля")
   editors!=1->ChatState(false,"Найдено полей: $editors · требуется одно")
   sends>1->ChatState(false,"Несколько кнопок отправки")
   staged!=null && field?.matchesInput(staged.orEmpty())==true->ChatState(true,"Ожидание кнопки отправки")
   staged!=null->ChatState(false,"После ввода текст изменился · "+field?.diagnostic())
   field?.canPrepare(sends,disabled,knownComposer)==true->ChatState(true,
    (if(sends==0)"Поле готово · ждём кнопку после ввода" else "Поле готово")+" · "+field.diagnostic(),inputClear=true)
   field?.empty(sends==1 && disabled)!=true->ChatState(false,"Возможный черновик · ${field?.diagnostic()} · отправка: $sends, отключена: $disabled")
   else->ChatState(false,"Поле чата не подтверждено")
  }
 }
 private val gate=ResponseGate()
 private val fastReply=FastReply()
 private var webTurns:Int?=null
 fun clearSession(){
  resetPending()
  sentCommand=null;acceptedAnswer=null;gate.begin(null);fastReply.begin(null)
 }
 private var sentCommand:String?=null
 private var acceptedAnswer:String?=null
 fun intervalProblem():String? {
  val accepted=acceptedAnswer ?: return "Нет подтверждённого ответа"
  val current=answer()
  return when { current==null -> "Ответ временно недоступен"; current==accepted -> null; else -> "Последний ответ изменился. Проверьте чат" }
 }
 private var lastFollowScroll=-3000L
 private var scrollDiagnostic="Прокрутка ещё не проверена"
 private var lastSemanticArrow:android.graphics.Rect?=null
 private fun followResponse(allowScroll:Boolean):Boolean {
  val now=android.os.SystemClock.elapsedRealtime()
  if(now-lastFollowScroll<2500)return false
  val root=targetRoot() ?: return false
  if(root.packageName?.toString()!="com.android.chrome")return false
  val queue=java.util.ArrayDeque<Node>();queue.add(root)
  val editors=mutableListOf<android.graphics.Rect>()
  val buttons=mutableListOf<Node>()
  val scrolls=mutableListOf<Node>()
  val webScrolls=mutableListOf<Node>()
  val labels=setOf("scroll to bottom","scroll to latest","jump to bottom","scroll down","scroll to end","scroll to latest message","перейти в конец","прокрутить вниз","в конец диалога","к последнему сообщению","прокрутить до конца","перейти к последнему сообщению","прокрутить в конец","прокрутка вниз","scroll to bottom of conversation","jump to latest message","перейти к концу диалога")
  val arrowIds=setOf("scroll-to-bottom","scroll-to-bottom-button","scroll-to-latest","jump-to-bottom","conversation-scroll-to-bottom")
  var count=0
  while(queue.isNotEmpty() && count++<5000){
   val n=queue.removeFirst()
   if(n.isEditable || n.isPassword){
    if(n.isEditable && !n.isPassword && n.isVisibleToUser && n.composerHint())editors.add(android.graphics.Rect().also{n.getBoundsInScreen(it)})
    continue
   }
   if(n.isVisibleToUser){
    val names=listOf(n.contentDescription,n.text).mapNotNull{it?.toString()?.trim()?.lowercase(java.util.Locale.ROOT)?.trimEnd('.', '…')}
    val id=n.viewIdResourceName?.substringAfterLast('/')?.lowercase(java.util.Locale.ROOT)
    if(names.any{it in labels} || id in arrowIds){
     var control:Node?=n
     repeat(4){if(control?.isClickable==false)control=control?.parent}
     control?.takeIf{it.isClickable && it.isEnabled && it.isVisibleToUser && it.windowId==root.windowId}?.let{if(it !in buttons)buttons.add(it)}
    }
    if(n.isScrollable && n.actionList.any{it.id==Node.ACTION_SCROLL_FORWARD || it.id==Node.AccessibilityAction.ACTION_SCROLL_DOWN.id}){
     scrolls.add(n)
     if(n.className?.toString()=="android.webkit.WebView")webScrolls.add(n)
    }
   }
   for(i in 0 until n.childCount)n.getChild(i)?.let{queue.add(it)}
  }
  if(queue.isNotEmpty()){scrollDiagnostic="Прокрутка: дерево слишком большое";lastFollowScroll=now;return false}
  lastFollowScroll=now
  scrollDiagnostic="Прокрутка: стрелок ${buttons.size}, областей ${scrolls.size}, WebView ${webScrolls.size}"
  if(buttons.size==1){
   val button=buttons.single()
   if(targetRoot()?.key()!=root.key() || !button.refresh() || !button.isEnabled)return false
   val rect=android.graphics.Rect();button.getBoundsInScreen(rect)
   if(lastSemanticArrow==rect){
    scrollDiagnostic+=" · ждём перемещения после нажатия"
    return false
   }
   if(button.performAction(Node.ACTION_CLICK)){
    lastSemanticArrow=rect;scrollDiagnostic+=" · нажатие принято";refreshAfterAction=true;return true
   }
   scrollDiagnostic+=" · нажатие отклонено"
   if(tapScrollArrow(button,root)){lastSemanticArrow=rect;scrollDiagnostic+=" · касание стрелки";return true}
  }
  if(buttons.isEmpty()){
   lastSemanticArrow=null
   if(allowScroll && editors.size==1 && android.os.Build.VERSION.SDK_INT>=30 && OverlayService.automationRunning){
    if(visionPending)return true
    if(now>=visionFallbackUntil && captureArrow(root,editors.single()))return true
   }
  }
  if(!allowScroll || buttons.size>1)return false
  val scroller=webScrolls.singleOrNull() ?: scrolls.singleOrNull() ?: return false
  if(targetRoot()?.key()!=root.key() || !scroller.refresh())return false
  val moved=scroller.performAction(Node.AccessibilityAction.ACTION_SCROLL_DOWN.id) || scroller.performAction(Node.ACTION_SCROLL_FORWARD)
  scrollDiagnostic+=if(moved)" · прокрутка принята" else " · прокрутка отклонена"
  return moved
 }
 private var visionPending=false
 private var visionFallbackUntil=0L
 private var visionEpoch=0L
 private var visionTime=0L
 private var visionCandidate:android.graphics.Point?=null
 private var visionTarget:Target?=null
 @android.annotation.TargetApi(30)
 private fun captureArrow(root:Node,editor:android.graphics.Rect):Boolean {
  if(visionPending || editor.isEmpty || pendingWindow!=null || staged!=null)return false
  // Local screenshot analysis only; never persist or transmit the bitmap.
  val target=root.key()
  val epoch=visionEpoch
  val captureStarted=android.os.SystemClock.elapsedRealtime()
  val density=resources.displayMetrics.density
  val area=android.graphics.Rect();root.getBoundsInScreen(area)
  val cx=area.centerX()
  val crop=android.graphics.Rect(cx-(40*density).toInt(),editor.top-(100*density).toInt(),cx+(40*density).toInt(),editor.top)
  if(!area.contains(crop))return false
  visionPending=true
  try {
   takeScreenshot(android.view.Display.DEFAULT_DISPLAY,mainExecutor,object:TakeScreenshotCallback {
    override fun onFailure(errorCode:Int){visionPending=false;if(epoch!=visionEpoch)return;visionCandidate=null;visionTarget=null;visionFallbackUntil=android.os.SystemClock.elapsedRealtime()+5000;scrollDiagnostic="Снимок недоступен: "+errorCode}
    override fun onSuccess(result:ScreenshotResult){
     try {
      val hardware=android.graphics.Bitmap.wrapHardwareBuffer(result.hardwareBuffer,result.colorSpace) ?: return
      val bitmap=try{hardware.copy(android.graphics.Bitmap.Config.ARGB_8888,false)}finally{hardware.recycle()} ?: return
      try {
       if(crop.left<0 || crop.top<0 || crop.right>bitmap.width || crop.bottom>bitmap.height)return
       val point=ScrollArrowVision.find(crop.width(),crop.height(),density){x,y->bitmap.getPixel(crop.left+x,crop.top+y)}
       scrollDiagnostic=if(point==null)"Визуально: стрелка не подтверждена" else "Визуально: найден кандидат стрелки"
       if(epoch!=visionEpoch || targetRoot()?.key()!=target)return
       if(point==null){visionCandidate=null;visionTarget=null;visionFallbackUntil=android.os.SystemClock.elapsedRealtime()+5000;return}
       val absolute=android.graphics.Point(crop.left+point.x,crop.top+point.y)
       val previous=visionCandidate
       val now=android.os.SystemClock.elapsedRealtime()
       val stable=now-visionTime in 0..6000 && visionTarget==target && previous!=null && kotlin.math.abs(previous.x-absolute.x)<=density*2 && kotlin.math.abs(previous.y-absolute.y)<=density*2
       visionCandidate=absolute;visionTarget=target;visionTime=now
       if(stable && OverlayService.automationRunning && pendingWindow==null && staged==null){
        if(android.os.SystemClock.elapsedRealtime()-captureStarted>1500)return
        val current=targetRoot() ?: return
        val ws=windows
        val layer=ws.firstOrNull{it.id==current.windowId}?.layer ?: return
        if(ws.any{it.id!=current.windowId && it.layer>layer && android.graphics.Rect().also{r->it.getBoundsInScreen(r)}.contains(absolute.x,absolute.y)})return
        val path=android.graphics.Path().apply{moveTo(absolute.x.toFloat(),absolute.y.toFloat())}
        val gesture=GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path,0,65)).build()
        visionCandidate=null;visionTarget=null
        if(dispatchGesture(gesture,object:GestureResultCallback(){
         override fun onCompleted(gestureDescription:GestureDescription){refreshAfterAction=true}
         override fun onCancelled(gestureDescription:GestureDescription){scrollDiagnostic="Визуальное касание отменено"}
        },null))scrollDiagnostic="Визуально: касание стрелки запрошено"
       }
      }finally{bitmap.recycle()}
     }catch(e:Exception){if(epoch==visionEpoch){visionCandidate=null;visionTarget=null;visionFallbackUntil=android.os.SystemClock.elapsedRealtime()+5000;scrollDiagnostic="Ошибка анализа снимка"}}finally{result.hardwareBuffer.close();visionPending=false}
    }
   })
  }catch(e:Exception){visionPending=false;return false}
  return true
 }
 private fun tapScrollArrow(button:Node,root:Node):Boolean {
  if(targetRoot()?.key()!=root.key() || !button.refresh() || !button.isVisibleToUser || !button.isEnabled)return false
  val bounds=android.graphics.Rect();button.getBoundsInScreen(bounds)
  val area=android.graphics.Rect();root.getBoundsInScreen(area)
  if(bounds.isEmpty || !area.contains(bounds))return false
  val x=bounds.centerX();val y=bounds.centerY()
  val density=resources.displayMetrics.density
  if(bounds.width()>96*density || bounds.height()>96*density)return false
  if(windows.any{w->w.id!=root.windowId && w.layer>(windows.firstOrNull{it.id==root.windowId}?.layer ?: Int.MIN_VALUE) && android.graphics.Rect().also{w.getBoundsInScreen(it)}.contains(x,y)})return false
  val path=android.graphics.Path().apply{moveTo(x.toFloat(),y.toFloat())}
  val gesture=GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path,0,65)).build()
  return dispatchGesture(gesture,object:GestureResultCallback(){
   override fun onCompleted(gestureDescription:GestureDescription){refreshAfterAction=true}
   override fun onCancelled(gestureDescription:GestureDescription){scrollDiagnostic="Касание стрелки отменено Android"}
  },null)
 }
 fun completedResponse(strict:Boolean):String? {
  val state=inspectChat()
  val candidate=if(state.ready)answer() else null
  val following=candidate==null && (state.ready || state.generating) && followResponse(true)
  progress=when {
   following->"Прокручиваем к последнему ответу"
   state.generating->"Ответ генерируется"
   candidate==null->"Ожидаем конец ответа · "+replyDiagnostic+" · "+scrollDiagnostic
   else->"Проверяем стабильность ответа"
  }
  return gate.observe(candidate,!state.ready,android.os.SystemClock.elapsedRealtime(),strict,webTurns)?.also{acceptedAnswer=it}
 }
 val preparingSend get()=staged!=null
 val awaitingDelivery get()=pendingWindow!=null
 private var manual=false
 private var route="Кнопка"
 private var requestedFocus:Node?=null
 private var preparedButton:Node?=null
 private var preparedBounds:TapBounds?=null
 private var gestureToken=0L
 private var cancelled=false
 private var clickObserved=false
 private var dispatchTime=Long.MAX_VALUE
 private fun actionStatus()=when {
  route!="Стрелка"->route
  clickObserved->"Стрелка · событие получено"
  else->"Стрелка · нет события нажатия"
 }
 private var pendingWindow:Int?=null
 private var pendingSince=0L
 private var staged:String?=null
 private var stagedEditor:Node?=null
 private var clickedText:String?=null
 var progress:String?=null
  private set
 private fun age()=android.os.SystemClock.elapsedRealtime()-pendingSince
 private fun fail(reason:String):SessionEngine.Result {
  progress=reason
  return SessionEngine.Result.UNCERTAIN
 }
 fun resetPending(){visionFallbackUntil=0L;visionEpoch++;visionCandidate=null;visionTarget=null;lastSemanticArrow=null;gestureToken++;cancelled=false;preparedBounds=null;route="Кнопка";requestedFocus=null;manual=false;preparedButton=null;dispatchTime=Long.MAX_VALUE;clickObserved=false;progress=null;clickedText=null;pendingWindow=null;staged=null;stagedEditor=null}
 internal fun attempt(command:String,manualSend:Boolean=false,shortcut:Boolean=false,panel:TapBounds?=null):SessionEngine.Result {
  progress=null
  pendingWindow?.let { window ->
   if(cancelled)return fail("Android отменил касание. Повтор отключён")
   val current=targetRoot() ?: return SessionEngine.Result.UNCERTAIN
   if(current.windowId!=window || !trusted(current)){resetPending();return SessionEngine.Result.UNCERTAIN}
   val snapshot=inspectChat()
   if(!snapshot.ready && !snapshot.generating && !snapshot.transientFocus)return fail(snapshot.reason)
   if(current.packageName?.toString()=="com.android.chrome" && !snapshot.generating){
    val empty=snapshot.inputClear
    val candidate=if(empty)answer() else null
    if(fastReply.observe(webTurns,candidate,empty)){
     gate.begin(null)
     resetPending()
     return SessionEngine.Result.CONFIRMED
    }
   }
   if(manual && !snapshot.generating){
    if(age()>=60000L)return fail("Ручная отправка не подтверждена за минуту")
    progress=if(snapshot.commandPresent)"Нажмите стрелку отправки в чате" else "Ждём ответ после ручной отправки"
    return SessionEngine.Result.WAIT
   }
   progress=when(receipt(if(manual)0L else age(),snapshot.commandPresent,snapshot.generating)){
    Receipt.CONFIRMED->{resetPending();return SessionEngine.Result.CONFIRMED}
    Receipt.TIMEOUT_TEXT->return fail("${actionStatus()} · текст остался в поле. Проверьте историю. Повтор отменён")
    Receipt.TIMEOUT_RESPONSE->return fail("${actionStatus()} · ответ не подтверждён за 20 с. Проверьте историю. Повтор отменён")
    Receipt.WAIT_TEXT->"${actionStatus()} · текст ещё в поле"
    Receipt.WAIT_RESPONSE->"$route · ждём подтверждение ответа"
   }
   return SessionEngine.Result.WAIT
  }
  val state=inspectChat()
  if(!state.ready)return if(state.reason=="Ответ генерируется") SessionEngine.Result.WAIT else SessionEngine.Result.BLOCKED
  val root=targetRoot() ?: return SessionEngine.Result.BLOCKED
  if(!trusted(root))return SessionEngine.Result.BLOCKED
  val current=nodes(root)
  val editor=current.singleOrNull{it.editor()} ?: run {
   if(staged!=null && current.isNotEmpty() && current.none{it.editor()} && age()<10000){
    progress="Ожидание поля после ввода";return SessionEngine.Result.WAIT
   }
   return fail("Поле ввода потеряно или неоднозначно")
  }
  val expected=staged
  if(expected==null){
   sentCommand=command;acceptedAnswer=null
   gate.begin(answer(),webTurns)
   fastReply.begin(webTurns)
   val controls=current.filter{it.sendControl()}
   val control=controls.singleOrNull()
   val disabled=control!=null && control.refresh() && control.sendControl() && !control.isEnabled
   if(targetRoot()?.key()!=root.key() || !editor.refresh() || !editor.editor() ||
     !editor.snapshot().canPrepare(controls.size,disabled,editor.composerHint()))return SessionEngine.Result.BLOCKED
   if(bound?.pkg=="com.android.chrome" && !editor.isFocused && requestedFocus==null &&
     editor.actionList.any{it.id==Node.ACTION_FOCUS}){
    requestedFocus=editor
    editor.performAction(Node.ACTION_FOCUS)
    progress="Фокусируем поле Chrome · проверяем повторно"
    return SessionEngine.Result.WAIT
   }
   if(requestedFocus!=null && editor!=requestedFocus && !editor.composerHint())return fail("После фокусировки изменилось поле")
   // Select exactly one insertion method before writing. Never fall back after commitText.
   val connection=if(android.os.Build.VERSION.SDK_INT>=33 && bound?.pkg=="com.android.chrome" &&
     editor.isFocused && editor.textSelectionStart==0 && editor.textSelectionEnd==0 &&
     inputMethod?.currentInputStarted==true && inputMethod?.currentInputEditorInfo?.packageName==bound?.pkg &&
     root.findFocus(Node.FOCUS_INPUT)==editor)inputMethod?.currentInputConnection else null
   if(shortcut && (android.os.Build.VERSION.SDK_INT<33 || connection==null))
    return fail("Ctrl+Enter недоступен. Откройте клавиатуру в пустом поле Chrome")
   if(android.os.Build.VERSION.SDK_INT>=33 && connection!=null){
    if(targetRoot()?.key()!=root.key() || !editor.refresh() || !editor.isFocused ||
      !editor.snapshot().canPrepare(controls.size,disabled,editor.composerHint()))return fail("Поле изменилось перед вводом")
    connection.commitText(command,1,null)
    progress="Ввод через редактор Chrome · ждём кнопку"
   }else{
    if(!editor.enterCommand(command))return fail("Android не подтвердил ввод текста")
    progress="Ввод через Android · ждём кнопку"
   }
   refreshAfterAction=true
   manual=manualSend
   staged=command;stagedEditor=editor;pendingSince=android.os.SystemClock.elapsedRealtime()
   return SessionEngine.Result.WAIT
  }
  // Wait for Chrome to render the enabled control without repeating SET_TEXT.
  if(command!=expected)return fail("Команда изменена до отправки")
  if(editor!=stagedEditor && !editor.composerHint())return fail("После ввода изменилось поле чата")
  if(!editor.snapshot().matchesInput(expected))return fail("Текст изменился до отправки")
  if(manual){
   clickedText=expected
   staged=null;stagedEditor=null
   pendingWindow=root.windowId
   pendingSince=android.os.SystemClock.elapsedRealtime()
   progress="Нажмите стрелку отправки в чате"
   return SessionEngine.Result.WAIT
  }
  // Chrome can reflow its virtual controls while the IME is opening.
  // Never send Back or press a second time. Re-read everything on the next tick.
  val chrome=bound?.pkg=="com.android.chrome"
  val controls=current.filter{it.sendControl()}
  val send=controls.singleOrNull()
  val elapsed=age()
  val imeSend=android.os.Build.VERSION.SDK_INT>=33 && inputMethod?.currentInputEditorInfo?.let{
   explicitSend(it.packageName,it.imeOptions,it.actionId)
  }==true
  val editorOnly=chrome && editorOnlyAllowed(elapsed,controls.size,editor.isFocused,shortcut,imeSend,editor.hasSendAction())
  if(!editorOnly){
   val status=sendReady(elapsed,controls.size,send!=null && send.isEnabled && send.sendButton())
   if(status!=null){
    preparedButton=null
    if(elapsed>=10000 || controls.size>1)return fail(status+" · "+current.buttonReport())
    progress="$status · ${elapsed/1000}/10 с"
    return SessionEngine.Result.WAIT
   }
   if(send==null || targetRoot()?.key()!=root.key() || !editor.refresh() || !editor.editor() ||
     !editor.snapshot().matchesInput(expected) || !send.refresh() || !send.isEnabled || !send.sendButton())
    return fail("Перед нажатием изменились окно, поле или кнопка")
   if(preparedButton!=send){
    preparedButton=send
    preparedBounds=send.screenBox()
    // Do not move focus off the editor: blur can hide the IME and replace the button.
    refreshAfterAction=true
    progress="Проверяем стрелку без смены фокуса"
    return SessionEngine.Result.WAIT
   }
  }
  val active=targetRoot() ?: return fail("Фокус изменился до отправки")
  if(active.key()!=root.key())return fail("Окно изменилось до отправки")
  if(chrome && !shortcut && !editorOnly){
   val button=send ?: return fail("Стрелка исчезла")
   val livePanel=panel ?: return fail("Не определены границы панели")
   if(preparedBounds!=button.screenBox())return fail("Стрелка сместилась. Касание отменено")
   if(!inspectChat().ready || targetRoot()?.key()!=active.key() || !editor.refresh() ||
     !editor.editor() || !editor.snapshot().matchesInput(expected))
    return fail("Перед касанием изменились чат или текст")
   val point=verifiedCenter(button,editor,preparedBounds,windows,livePanel,resources.displayMetrics.density)
    ?: return fail("Стрелка перекрыта или вышла за границы окна. Касание отменено")
   if(targetRoot()?.key()!=active.key())return fail("Перед касанием изменилось окно")
   return tapOnce(point,expected,root.windowId)
  }
  // Pin the attempt before dispatch. A late response cannot trigger a second path.
  staged=null;stagedEditor=null
  clickedText=expected
  pendingWindow=root.windowId
  pendingSince=android.os.SystemClock.elapsedRealtime()
  dispatchTime=android.os.SystemClock.uptimeMillis()
  if(android.os.Build.VERSION.SDK_INT>=33 && chrome && editor.isFocused &&
    active.findFocus(Node.FOCUS_INPUT)==editor && inputMethod?.currentInputStarted==true){
   val ime=inputMethod
   val info=ime?.currentInputEditorInfo
   val connection=ime?.currentInputConnection
   if(info!=null && connection!=null && info.packageName==bound?.pkg &&
     (shortcut || explicitSend(info.packageName,info.imeOptions,info.actionId))){
    if(!editor.refresh() || !editor.editor() || !editor.isFocused || !editor.snapshot().matchesInput(expected) ||
      (!editorOnly && (send==null || !send.refresh() || !send.isEnabled || !send.sendButton())) || targetRoot()?.findFocus(Node.FOCUS_INPUT)!=editor)
     return fail("Изменился редактор перед отправкой")
    if(shortcut){
     route="Ctrl+Enter"
     ctrlEnter{connection.sendKeyEvent(it)}
    }else{
     route="Действие «Отправить»"
     connection.performEditorAction(EditorInfo.IME_ACTION_SEND)
    }
    refreshAfterAction=true
    progress="$route · ждём подтверждение"
    return SessionEngine.Result.WAIT
   }
  }
  if(!shortcut && chrome && android.os.Build.VERSION.SDK_INT>=30 && editor.hasSendAction()){
   if(!editor.refresh() || !editor.hasSendAction() || !editor.snapshot().matchesInput(expected) ||
     targetRoot()?.findFocus(Node.FOCUS_INPUT)!=editor)return fail("Изменилось действие редактора")
   route="Редактор · Отправить"
   if(!editor.performAction(Node.AccessibilityAction.ACTION_IME_ENTER.id))return fail("Редактор отклонил отправку. Повтор отменён")
   refreshAfterAction=true
   progress="$route · ждём подтверждение"
   return SessionEngine.Result.WAIT
  }
  if(send==null)return fail("Редактор не подтвердил действие отправки")
  if(shortcut)return fail("Фокус Chrome потерян. Ctrl+Enter отменён")
  route="Стрелка"
  if(targetRoot()?.key()!=root.key() || !send.submitOnce(editor,expected,chrome))
   return fail("Android не подтвердил нажатие. Повтор отменён")
  refreshAfterAction=true
  progress="$route · отправка не подтверждена"
  return SessionEngine.Result.WAIT
 }
 private fun tapOnce(point:TapBounds,expected:String,window:Int):SessionEngine.Result {
  val path=android.graphics.Path().apply{moveTo(point.x.toFloat(),point.y.toFloat())}
  val gesture=GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path,0,65)).build()
  val token=++gestureToken
  // Mark in flight before dispatch. Neither callback is a delivery receipt.
  staged=null;stagedEditor=null;clickedText=expected
  pendingWindow=window;pendingSince=android.os.SystemClock.elapsedRealtime()
  dispatchTime=android.os.SystemClock.uptimeMillis()
  route="Касание запрошено"
  val accepted=dispatchGesture(gesture,object:GestureResultCallback(){
   override fun onCompleted(gestureDescription:GestureDescription){
    if(gestureToken==token){route="Касание выполнено";refreshAfterAction=true}
   }
   override fun onCancelled(gestureDescription:GestureDescription){
    if(gestureToken==token)cancelled=true
   }
  },null)
  if(!accepted)return fail("Android отклонил касание. Проверьте службу специальных возможностей")
  progress="Одно касание · ждём подтверждение"
  return SessionEngine.Result.WAIT
 }
 private var replyDiagnostic="Ответ ещё не проверен"
 fun answer():String? {
  replyDiagnostic="Дерево ответа недоступно"
  webTurns=null
  val root=targetRoot() ?: return null
  if(!trusted(root)||inspectChat().reason=="Ответ генерируется")return null
  val q=java.util.ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>();q.add(root)
  val web=root.packageName?.toString()=="com.android.chrome"
  val parts=mutableListOf<WebPart>()
  val answers=mutableListOf<String>();var count=0
  while(q.isNotEmpty()&&count++<5000){
   val n=q.removeFirst()
   val id=n.viewIdResourceName?.substringAfterLast('/')?.lowercase(java.util.Locale.ROOT) ?: ""
   if(n.isEditable || n.isPassword)continue
   if(web){
    val button=n.className?.toString()=="android.widget.Button" || (n.isClickable && listOfNotNull(n.contentDescription,n.text).any{isReplyAction(it.toString())})
    val heading=(android.os.Build.VERSION.SDK_INT>=28 && n.isHeading) || n.className?.toString()=="android.widget.Heading"
    val content=if(button || heading)n.contentDescription?.takeIf{it.isNotBlank()} ?: n.text else n.text
    if(content!=null && content.isNotBlank() && (heading || button || n.childCount==0))
     parts.add(WebPart(content.toString(),heading,button))
    if(button)continue
   }
   if(n.isVisibleToUser&&id in setOf("assistant_message","assistant_response","assistant_message_text")){
    n.text?.toString()?.takeIf{it.isNotBlank()}?.let{answers.add(it)}
   }
   for(i in n.childCount-1 downTo 0)q.addFirst(n.getChild(i) ?: return null)
  }
  if(q.isNotEmpty())return null
  if(web){
   webTurns=userTurns(parts)
   val parsed=parseWebReply(parts,sentCommand.orEmpty())
   replyDiagnostic=parsed.reason+" · элементов управления: "+parts.count{it.button}
   return parsed.answer
  }
  return answers.lastOrNull()
 }
}
