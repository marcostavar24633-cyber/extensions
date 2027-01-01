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
  internal val accessibilityLease=AccessibilityBindingRecovery()
  internal var manualBindingRequired=false
 }
 override fun onServiceConnected(){super.onServiceConnected();instance=this;OverlayService.panelTrace.record("accessibility connected")}
 private var recent:Target?=null
 private var binding:ChatBinding?=null
 private val panelLease=PanelBindingLease()
 private var bindingEvent="нет"
 val bound:Target? get()=binding?.target
 private fun Node.key()=Target(packageName.toString(),windowId)
 override fun onAccessibilityEvent(event: AccessibilityEvent?) {
  if(event!=null && bound!=null){
   val type=event.eventType
   val fromChat=event.packageName?.toString()==bound?.pkg && event.windowId==bound?.id
   val now=android.os.SystemClock.elapsedRealtime()
   if(type==AccessibilityEvent.TYPE_TOUCH_INTERACTION_END)nativeScrollIdle.touch(now,false)
   else if(type==AccessibilityEvent.TYPE_TOUCH_INTERACTION_START && (fromChat||targetRoot()!=null))nativeScrollIdle.touch(now,true)
   else if(fromChat && (type==AccessibilityEvent.TYPE_VIEW_SCROLLED ||
     type==AccessibilityEvent.TYPE_VIEW_CLICKED || type==AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED ||
     ((type==AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED||type==AccessibilityEvent.TYPE_VIEW_FOCUSED)&&event.source?.isEditable==true)))
    nativeScrollIdle.activity(now)
  }
  if(modelSwitchPending && event!=null){
   val type=event.eventType
   val fromTarget=event.packageName?.toString()==bound?.pkg && event.windowId==bound?.id
   if(type==AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED && fromTarget &&
      event.source?.let{it.isEditable || it.editor() || it.viewIdResourceName=="com.android.chrome:id/url_bar"}!=false)
    modelContextInvalidated=true
   if(type==AccessibilityEvent.TYPE_VIEW_FOCUSED && fromTarget &&
      event.source?.let{it.isEditable || it.editor()}==true)
    modelContextInvalidated=true
   if(type==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || type==AccessibilityEvent.TYPE_WINDOWS_CHANGED){
    val active=targetRoot()
    if(active==null || modelAddress!=modelOrigin(active) ||
       windows.any{it.type==Win.TYPE_INPUT_METHOD})modelContextInvalidated=true
   }
  }
  if(bound!=null && !modelSwitchPending && !modelGestureInFlight && !OverlayService.automationRunning &&
     !preparingSend && !awaitingDelivery &&
     (event?.eventType==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || event?.eventType==AccessibilityEvent.TYPE_WINDOWS_CHANGED))
   ensureBoundForAction(false)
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
 internal fun observedBrowserPackage():String? = rootInActiveWindow?.packageName?.toString()?.takeIf(AccountSwitchPolicy::browserPackage)
 internal fun browserSwitchInFlight()=modelGestureInFlight || sendGestureInFlight || preparingSend || awaitingDelivery
 /** A manual, bounded, read-only snapshot. Never mutates the selected ChatBinding or enables input. */
 internal fun calibrateAccount(slot:AccountSwitchPolicy.Slot,pwa:String?):AccountCalibration{
  fun reject(value:AccountCalibration.Result)=AccountCalibration.rejected(value)
  val expected=AccountSwitchPolicy.target(slot,pwa) ?: return reject(AccountCalibration.Result.UNCONFIGURED)
  if(OverlayService.automationRunning || browserSwitchInFlight() || modelSwitchPending)
   return reject(AccountCalibration.Result.BUSY)
  val root=rootInActiveWindow ?: return reject(AccountCalibration.Result.NO_WINDOW)
  if(root.packageName?.toString()!=expected)return reject(AccountCalibration.Result.WRONG_WINDOW)
  val identity=root.key()
  val tree=nodes(root)
  if(tree.isEmpty())return reject(AccountCalibration.Result.TREE_UNAVAILABLE)
  val verified=slot==AccountSwitchPolicy.Slot.CHROME && trusted(root)
  val address=if(verified)modelOrigin(root) else null
  val matched=verified && address!=null && binding?.matches(identity,address)==true
  val editors=tree.count{it.editor()}
  val buttons=tree.count{it.isVisibleToUser && !it.isEditable && !it.isPassword && it.canClick()}
  // Only fixed classifications leave this probe; no text or URL is saved or exported.
  fun originEvidence(items:List<Node>):Pair<Int,AccountOriginEvidence>{
   val candidates=items.filter{it.packageName?.toString()==expected &&
    AccountOriginEvidence.control(slot,expected,it.viewIdResourceName)}
   val item=candidates.singleOrNull()
   val visible=item?.isVisibleToUser==true
   val focused=item?.isFocused==true
   val raw=if(visible && !focused && item?.isPassword==false)item?.text?.toString() else null
   return candidates.size to AccountOriginEvidence.classify(candidates.size,visible,focused,raw)
  }
  val evidence=originEvidence(tree)
  val hints=evidence.first
  val sends=if(verified)tree.count{it.sendButton()} else 0
  val finalRoot=rootInActiveWindow ?: return reject(AccountCalibration.Result.WINDOW_CHANGED)
  if(finalRoot.key()!=identity || (verified && (!trusted(finalRoot) || address!=modelOrigin(finalRoot))))
   return reject(AccountCalibration.Result.WINDOW_CHANGED)
  val finalTree=nodes(finalRoot)
  if(finalTree.isEmpty() || originEvidence(finalTree)!=evidence)
   return reject(AccountCalibration.Result.WINDOW_CHANGED)
  return AccountCalibration.observe(slot,verified,matched,editors,buttons,hints,sends)
   .withOriginEvidence(evidence.second)
 }
 internal fun cancelForBrowserSwitch(){
  unbind()
  clearSession()
 }
 /** On first explicit action only; an existing selection is never silently replaced. */
 fun bindForegroundForAction():Boolean=ensureBoundForAction(true)
 fun ensureBoundForAction(autoBind:Boolean):Boolean {
  val root=foreground() ?: return false
  if(!trusted(root))return false
  val target=root.key()
  val previous=binding ?: return autoBind && !manualBindingRequired && bind(target)
  if(previous.matches(target,modelOrigin(root)))return true
  // Rebind a recreated window only while idle, never during a staged/uncertain send.
  val restored=previous.restore(target,modelOrigin(root),
   !OverlayService.automationRunning && !preparingSend && !awaitingDelivery &&
    !modelSwitchPending && !modelGestureInFlight) ?: return false
  if(foreground()?.let{it.key()==target && trusted(it) && restored.matches(target,modelOrigin(it))}!=true)return false
  binding=restored
  bindingEvent="восстановлено прежнее окно"
  return true
 }
 fun bind(target:Target):Boolean {
  if(OverlayService.automationRunning || preparingSend || awaitingDelivery || modelGestureInFlight || sendGestureInFlight)return false
  val root=foreground() ?: return false
  if(root.key()!=target || !trusted(root))return false
  val selected=ChatBinding.capture(target,modelOrigin(root)) ?: return false
  if(foreground()?.let{it.key()==target && trusted(it) && selected.matches(target,modelOrigin(it))}!=true)return false
  cancelModelSelection()
  panelLease.clear()
  accessibilityLease.clear()
  binding=selected
  manualBindingRequired=false
  nativeScrollIdle.reset(android.os.SystemClock.elapsedRealtime())
  bindingEvent="явная привязка"
  return true
 }
 fun unbind(){
  cancelModelSelection()
  panelLease.clear()
  accessibilityLease.clear()
  binding=null
  nativeScrollIdle.reset(android.os.SystemClock.elapsedRealtime())
  bindingEvent="снята"
 }
 /** Never retain a staged send or a dispatched gesture. A pending menu request
  * is cancelled, retaining only an idle conversation identity. The candidate is not active
  * until the same service receives a sticky panel restart. */
 internal fun suspendPanelBinding(){
  val idle=!OverlayService.automationRunning && !preparingSend && !awaitingDelivery &&
   !modelGestureInFlight
  panelLease.suspend(binding,idle)
  cancelModelSelection()
  binding=null
  bindingEvent=if(panelLease.pending)"ожидает штатного восстановления панели" else "снята при остановке панели"
 }
 internal fun panelStarted(sticky:Boolean){
  val candidate=panelLease.take(sticky) ?: return
  // Still only a saved selection. No input until foreground/origin is verified
  // by the ordinary binding and send guards; no replay of a session.
  if(binding==null){
   binding=candidate
   bindingEvent="восстановлена после перезапуска панели"
   ensureBoundForAction(false)
  }
 }
 fun bindingActive():Boolean = foreground()?.let{
  trusted(it) && binding?.matches(it.key(),modelOrigin(it))==true
 }==true
 fun bindingStatus():String = when {
  binding==null && accessibilityLease.pending->"Ожидание подтверждения прежнего чата"
  binding==null->"Окно не привязано"
  bindingActive()->"Привязка активна"
  else->"Привязка сохранена · вернитесь к выбранному чату"
 }
 /** One explicit request. Opening and selecting never depend on the overlay staying visible. */
 private var modelSwitchPending=false
 private var modelEpoch=0L
 private var modelContextInvalidated=false
 private var modelAddress:String?=null
 private var modelGestureInFlight=false
 private var modelDiagnostic="Модель ещё не проверена"
 internal fun cancelModelSelection():Boolean {
  val pending=modelSwitchPending
  modelEpoch++
  modelSwitchPending=false
  modelAddress=null
  if(pending)modelDiagnostic="Модель: запрос отменён"
  return pending
 }
 internal fun selectSolLevel(requested:SolLevel,onResult:(String)->Unit,openMenu:Boolean=true,panelBounds:()->ModelBounds?={null},requestAllowed:()->Boolean={true}) {
  fun reject(message:String){modelDiagnostic=message;onResult(message)}
  if(modelSwitchPending || modelGestureInFlight || sendGestureInFlight || preparingSend || awaitingDelivery || OverlayService.automationRunning){
   reject("Модель: остановите сессию или отмените ожидающий выбор");return
  }
  val state=inspectChat()
  if(!state.ready || !state.inputClear || state.generating){
   reject("MODEL_PREFLIGHT: откройте чат с пустым редактором и завершённым ответом");return
  }
  val root=targetRoot() ?: run{reject("MODEL_ORIGIN: привяжите доверенное окно ChatGPT");return}
  val binding=bound
  // Chrome navigation in the same window also invalidates a request.
  val origin=modelOrigin(root) ?: run{reject("MODEL_ORIGIN: адрес не подтверждён");return}
  if(ModelPickerControl.inspect(root)!=null){
   reject("MODEL_PREFLIGHT: закройте меню перед началом выбора");return
  }
  if(windows.any{it.type==Win.TYPE_INPUT_METHOD}){
   reject("MODEL_PREFLIGHT: закройте клавиатуру");return
  }
  val started=android.os.SystemClock.elapsedRealtime()
  val epoch=++modelEpoch
  modelContextInvalidated=false
  modelAddress=origin
  modelSwitchPending=true
  val handler=android.os.Handler(mainLooper)
  fun valid()=modelSwitchPending && modelEpoch==epoch && instance===this && bound==binding &&
   !preparingSend && !awaitingDelivery && !OverlayService.automationRunning && requestAllowed()
  fun current():Node?=if(valid() && !modelContextInvalidated &&
   android.os.SystemClock.elapsedRealtime()-started<=ModelMenuSafety.MAX_AGE_MS)
   targetRoot()?.takeIf{modelOrigin(it)==origin} else null
  // Only for an explicit model request. The normal send path still requires a
  // freshly visible and empty composer; this check never authorizes sending.
  fun menuSafe(node:Node):Boolean {
   val tree=nodes(node)
   if(tree.isEmpty())return false
   val visible=tree.filter{it.isVisibleToUser}
   val editors=visible.count{it.editor() || (it.isEditable &&
    it.viewIdResourceName!="com.android.chrome:id/url_bar")}
   // Native navigation has no stable URL anchor: keep its original editor requirement.
   if(editors==0 && binding?.pkg!="com.android.chrome")return false
   val busy=visible.any{it.generationControl()}
   val ready=if(editors>0)inspectChatInternal().let{it.ready && it.inputClear && !it.generating} else false
   return ModelMenuSafety.permits(android.os.SystemClock.elapsedRealtime()-started,
    !modelContextInvalidated,editors,ready,busy,windows.any{it.type==Win.TYPE_INPUT_METHOD},
    ModelPickerControl.inspect(node)!=null)
  }
  fun finish(message:String){
   if(modelEpoch!=epoch)return
   modelSwitchPending=false
   modelAddress=null
   modelDiagnostic=message
   onResult(message)
  }
  fun applyChoice(){
   val active=current() ?: run{finish("MODEL_CONTEXT: окно, адрес или редактор изменились либо истекло время");return}
   val initial=ModelPickerControl.inspect(active) ?: run{finish("Модель: "+ModelPickerControl.diagnostic(active)+"; выберите вручную");return}
   if(!menuSafe(active)){
    finish("MODEL_EDITOR: изменился редактор, открыта клавиатура или обнаружена генерация");return
   }
   val freshRoot=current() ?: run{finish("Модель: окно изменилось");return}
   val fresh=ModelPickerControl.inspect(freshRoot) ?: run{finish("Модель: меню изменилось");return}
   if(fresh!=initial){
    finish("Модель: меню изменилось");return
   }
   if(fresh.level==requested){finish("Модель уже выбрана: "+requested.title);return}
   // Only the active trusted app window; reject overlays, IME or other windows
   // intersecting the full slider (including any unreported own panel).
   val allWindows=windows
   val app=allWindows.singleOrNull{it.id==freshRoot.windowId && it.type==Win.TYPE_APPLICATION && it.isActive}
    ?: run{finish("Модель: активное окно не подтверждено");return}
   if(android.os.Build.VERSION.SDK_INT>=30 && app.displayId!=android.view.Display.DEFAULT_DISPLAY){
    finish("Модель: другой экран");return
   }
   if(getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked ||
      !getSystemService(android.os.PowerManager::class.java).isInteractive){
    finish("Модель: экран заблокирован");return
   }
   fun box(w:Win):ModelBounds {
    val r=android.graphics.Rect().also{w.getBoundsInScreen(it)}
    return ModelBounds(r.left,r.top,r.right,r.bottom)
   }
   val obstacles=allWindows.filter{it.id!=app.id && it.layer>=app.layer}.map{box(it)}+listOfNotNull(panelBounds())
   val drag=ModelDragPolicy.plan(fresh.bounds,box(app),fresh.level,fresh.min,fresh.max,fresh.current,requested,obstacles)
    ?: run{finish("Модель: геометрия ползунка не подтверждена или он перекрыт (MODEL_BOUNDS)");return}
   if(!fresh.slider.refresh() || current()?.let{ModelPickerControl.inspect(it)}!=fresh ||
      current()?.let{menuSafe(it)}!=true){
    finish("Модель: окно, редактор или ползунок изменились перед жестом");return
   }
   val finalWindows=windows
   val finalApp=finalWindows.singleOrNull{it.id==app.id && it.isActive && it.type==Win.TYPE_APPLICATION}
   if(finalApp==null || box(finalApp)!=box(app) ||
      ModelDragPolicy.plan(fresh.bounds,box(finalApp),fresh.level,fresh.min,fresh.max,fresh.current,requested,
       finalWindows.filter{it.id!=finalApp.id && it.layer>=finalApp.layer}.map{box(it)}+listOfNotNull(panelBounds()))!=drag ||
      current()?.let{ModelPickerControl.inspect(it)==fresh && menuSafe(it)}!=true){
    finish("Модель: окно или перекрытие изменилось перед жестом");return
   }
   val path=android.graphics.Path().apply{moveTo(drag.startX,drag.y);lineTo(drag.endX,drag.y)}
   val gesture=GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path,0,450)).build()
   modelGestureInFlight=true
   modelDiagnostic="Модель: выполняется один жест"
   val accepted=runCatching{dispatchGesture(gesture,object:GestureResultCallback(){
    override fun onCompleted(gestureDescription:GestureDescription){
     modelGestureInFlight=false
     if(!valid()){finish("MODEL_CONTEXT: подтверждение отменено");return}
     handler.postDelayed({
      if(!valid()){finish("MODEL_CONTEXT: подтверждение отменено");return@postDelayed}
      if(android.os.Build.VERSION.SDK_INT>=33)clearCache()
      val confirmed=runCatching{current()?.let{ModelPickerControl.inspect(it)}?.level==requested}.getOrDefault(false)
      finish(if(confirmed)"Модель подтверждена: "+requested.title else "Модель не подтверждена после жеста: проверьте вручную")
     },700L)
    }
    override fun onCancelled(gestureDescription:GestureDescription){
     modelGestureInFlight=false
     finish("Модель: Android отменил жест; повтор отключён")
    }
   },handler)}.getOrDefault(false)
   if(!accepted){
    modelGestureInFlight=false
    finish("Модель: Android отклонил жест; повтор отключён")
   }else handler.postDelayed({
    if(modelEpoch==epoch && modelSwitchPending && modelGestureInFlight)finish("Модель: нет подтверждения жеста; повтор отключён")
   },3000L)
  }
  // Observe the menu while it animates or the user opens it. No repeated clicks.
  // Reserve the remaining preflight lifetime for the one drag and confirmation.
  var observations=0
  val seenTrees=linkedSetOf<String>()
  fun awaitMenu(){
   if(modelEpoch!=epoch || !modelSwitchPending)return
   val active=current() ?: run{finish("MODEL_CONTEXT: окно, адрес или редактор изменились либо истекло время");return}
   observations++
   val age=android.os.SystemClock.elapsedRealtime()-started
   if(age in 0L..ModelMenuSafety.WAIT_MS && ModelPickerControl.inspect(active)!=null){applyChoice();return}
   val summary=ModelPickerControl.diagnostic(active)
   if(seenTrees.size<6)seenTrees.add(summary)
   if(!ModelMenuSafety.canWait(age,observations)){
    finish("Модель: меню не подтверждено ($observations проверок); $summary; наблюдалось: "+seenTrees.joinToString(" | ")+"; выберите вручную");return
   }
   modelDiagnostic="Модель: ожидание меню ($observations); $summary"
   handler.postDelayed({awaitMenu()},ModelMenuSafety.POLL_MS)
  }
  if(!openMenu){
   modelDiagnostic="Модель: откройте меню 6.2 Sol в течение 7 с"
   onResult(modelDiagnostic)
   handler.postDelayed({awaitMenu()},ModelMenuSafety.POLL_MS)
   return
  }
  val opener=ModelPickerControl.opener(root) ?: run{
   finish("Модель: кнопка меню не подтверждена; "+ModelPickerControl.diagnostic(root)+"; используйте задержку или ручной выбор");return
  }
  val freshRoot=current() ?: run{finish("Модель: окно изменилось");return}
  val fresh=ModelPickerControl.opener(freshRoot)
  if(fresh==null || fresh!=opener){finish("Модель: кнопка меню изменилась");return}
  if(!runCatching{fresh.performAction(Node.ACTION_CLICK)}.getOrDefault(false)){
   finish("Модель: открытие меню не подтверждено; "+ModelPickerControl.diagnostic(freshRoot));return
  }
  handler.postDelayed({awaitMenu()},ModelMenuSafety.POLL_MS)
 }
 /** Explicit read-only native Chrome diagnostic; never supplies the sending gate. */
 internal fun readLatestChromeReply(onResult:(String)->Unit){
  fun sample():AxReplyResult{
   if(OverlayService.automationRunning||preparingSend||awaitingDelivery||modelSwitchPending||modelGestureInFlight)
    return AxReplyResult("busy")
   val live=targetRoot() ?: return AxReplyResult("origin")
   if(live.packageName?.toString()!="com.android.chrome")return AxReplyResult("origin")
   val state=inspectChat()
   if(state.generating)return AxReplyResult("generating")
   if(!state.ready||!state.inputClear)return AxReplyResult("composer")
   val tree=nodes(live)
   if(tree.isEmpty()||tree.any{it.windowId!=live.windowId})return AxReplyResult("tree-budget")
   if(tree.any{it.isVisibleToUser&&it.generationControl()})return AxReplyResult("generating")
   val web=tree.filter{it.isVisibleToUser&&it.className?.toString()=="android.webkit.WebView"}.singleOrNull()
    ?: return AxReplyResult("webview")
   val seen=hashSetOf<Node>()
   fun project(n:Node,depth:Int):AxReplyNode?{
    if(depth>40||seen.size>=2500||!seen.add(n)||n.windowId!=live.windowId)return null
    val visible=n.isVisibleToUser
    val rect=android.graphics.Rect().also{n.getBoundsInScreen(it)}
    val editable=n.editor()||n.isEditable
    val kind=n.className?.toString().orEmpty()
    val id=n.viewIdResourceName?.substringAfterLast('/')
    val names=listOfNotNull(n.contentDescription?.toString(),n.text?.toString(),
     if(android.os.Build.VERSION.SDK_INT>=28)n.tooltipText?.toString() else null,
     n.actionList.firstOrNull{it.id==Node.ACTION_CLICK}?.label?.toString())
    val icon=if(n.canClick()&&n.childCount==1)n.getChild(0)?.takeIf{it.childCount==0&&it.isVisibleToUser} else null
    val label=NativeReplyReader.control(names+listOfNotNull(icon?.contentDescription?.toString(),icon?.text?.toString()),id)
    val control=if(visible&&!editable&&(kind in setOf("android.widget.Button","android.widget.ImageButton")||
      n.canClick()&&(label!="other"||n.childCount==0)))if(n.isEnabled)label else "other" else null
    val unsafe=n.isPassword||kind.contains("code",true)||kind.contains("blockquote",true)
    if(unsafe||editable||control!=null)return AxReplyNode(control=control,editor=editable,forbidden=unsafe,
     left=rect.left,top=rect.top,right=rect.right,bottom=rect.bottom)
    val kids=mutableListOf<AxReplyNode>()
    for(i in 0 until n.childCount){
     val child=n.getChild(i) ?: return null
     kids.add(project(child,depth+1) ?: return null)
    }
    val text=if(visible&&kids.isEmpty())n.text?.toString().orEmpty() else ""
    return AxReplyNode(text=text,left=rect.left,top=rect.top,right=rect.right,bottom=rect.bottom,children=kids)
   }
   val projected=project(web,0) ?: return AxReplyResult("tree-budget")
   val geometric=NativeReplyReader.inspect(projected)
   if(geometric.state !in setOf("panel-count","single-panel-weak"))return geometric
   // Realme may expose semantics outside the visible WebView subtree.
   // Preserve the geometric refusal; return only a manual advisory candidate.
   // inspectChat already accepted the empty field; recheck it in this same
   // live tree. On Chrome a contenteditable U+000A may have no hint or ID.
   // Preserve the actual node identity, not text, guessed location or labels.
   val editors=tree.filter{it.editor()}
   val sends=tree.filter{it.sendControl()}
   val webBounds=android.graphics.Rect().also{web.getBoundsInScreen(it)}
   val verifiedEditor=editors.singleOrNull()?.takeIf{editor->
    val bounds=android.graphics.Rect().also{editor.getBoundsInScreen(it)}
    editor.snapshot().manualReplyWitness(editors.size,sends.size,
     sends.singleOrNull()?.isEnabled==false,editor.composerHint(),
     !bounds.isEmpty&&!webBounds.isEmpty&&webBounds.contains(bounds))
   }
   val parts=semanticReplyParts(live,verifiedEditor) ?: return geometric.copy(state="semantic-tree")
   return semanticReplyCandidate(parts,geometric)
  }
  val expected=bound
  val address=targetRoot()?.let{modelOrigin(it)}
  val first=sample()
  fun deliver(value:String){nativeReplyDiagnostic=value;onResult(value)}
  fun report(result:AxReplyResult)= "Chrome: "+when(result.state){
   "completed"->"ответ распознан · панелей: "+result.panels+" · рекомендация: "+(result.target ?: "нет")
   "single-candidate"->"одна локальная панель · кандидат (только чтение) · рекомендация: "+(result.target ?: "нет")
   "semantic-candidate"->"ответ найден по ролям · кандидат (только чтение) · рекомендация: "+(result.target ?: "нет")
   "semantic-fragment"->"текст до панели найден · граница не подтверждена · MODEL_NEXT во фрагменте: "+(result.fragment ?: "нет")
   "generating"->"генерация продолжается"
   "origin"->"откройте привязанный chatgpt.com в Chrome с видимой строкой адреса"
   "composer","busy"->"редактор занят или сессия активна"
   else->"границы ответа не подтверждены · "+result.state+" · панелей: "+result.panels
  }+result.controls.takeIf{it.isNotBlank()}?.let{" · "+it}.orEmpty()
  if(first.state !in setOf("completed","single-candidate","semantic-candidate","semantic-fragment")){deliver(report(first));return}
  android.os.Handler(mainLooper).postDelayed({
   if(instance!==this||bound!=expected||targetRoot()?.let{modelOrigin(it)}!=address){deliver("Chrome: контекст изменился");return@postDelayed}
   val second=sample()
   if(first!=second)deliver("Chrome: ответ изменился · повторите проверку")
   else deliver(report(second))
  },1100)
 }
 fun inspectReplyOnly():String {
  if(preparingSend || awaitingDelivery)return "Проверка недоступна во время отправки"
  val state=inspectChat()
  if(!state.ready || state.generating)return "Проверка: "+state.reason
  val found=answer(state.inputClear,baselineOnly=true)!=null
  return "Проверка без отправки · завершённый ответ="+found+" · "+replyDiagnostic
 }
 fun report():String {
  val current=foreground()
  val list=windows.take(8).joinToString{"#${it.id}/${it.type}"+(if(it.isActive)" A" else "")+(if(it.isFocused)" F" else "")}
  return "Выбрано: ${bound ?: "—"}\nПривязка: ${bindingStatus()}\nСостояние привязки: $bindingEvent\nПанель: ${OverlayService.panelTrace.report()}\nАктивно: ${current?.key() ?: "—"}\nСобытие: ${recent ?: "—"}\nОкна: $list\n"+inspectChat().reason+"\n"+modelDiagnostic+"\n"+scrollDiagnostic+"\n"+nativeReplyDiagnostic+"\nПервая блокировка: "+firstReplyBlock.ifEmpty{"—"}+"\nПоследняя блокировка: "+lastReplyBlock.ifEmpty{"—"}+"\n"+replyHistory.report()
 }
 override fun onInterrupt() {cancelModelSelection()}
 override fun onDestroy(){
  OverlayService.panelTrace.record("accessibility destroyed")
  val previous=binding
  val idle=instance===this && OverlayService.panelServiceActive && !OverlayService.automationRunning &&
   !preparingSend && !awaitingDelivery && !modelGestureInFlight && !modelSwitchPending &&
   runCatching{accessEnabled() && android.provider.Settings.canDrawOverlays(this)}.getOrDefault(false)
  unbind()
  // Only process-local, idle, previously selected stable Chrome conversation.
  if(idle)accessibilityLease.save(previous,android.os.SystemClock.elapsedRealtime())
  if(instance===this)instance=null
  super.onDestroy()
 }
 private fun trusted(root:android.view.accessibility.AccessibilityNodeInfo):Boolean {
  val pkg=root.packageName?.toString()
  if(pkg=="com.openai.chatgpt")return true
  if(pkg!="com.android.chrome")return false
  val address=root.findAccessibilityNodeInfosByViewId("com.android.chrome:id/url_bar").singleOrNull() ?: return false
  return address.isVisibleToUser && !address.isFocused && chatOrigin(address.text?.toString() ?: "")
 }
 private fun modelOrigin(node:Node):String? =
  if(node.packageName?.toString()=="com.android.chrome")
   node.findAccessibilityNodeInfosByViewId("com.android.chrome:id/url_bar").singleOrNull()
    ?.takeIf{it.isVisibleToUser && !it.isFocused}?.text?.toString()
  else ""
 private fun targetRoot():Node? = rootInActiveWindow?.takeIf{trusted(it) && binding?.matches(it.key(),modelOrigin(it))==true}
 private fun Node.generationControl():Boolean {
  val label=label()
  return canClick() && (label in setOf("stop generating response","остановить создание ответа","остановить генерацию ответа","stop","остановить","stop generating","stop response","остановить генерацию","остановить ответ","остановить потоковую передачу","stop streaming","stop streaming response") || viewIdResourceName?.substringAfterLast('/')=="stop-button")
 }
 private fun Node.snapshot(chrome:Boolean=bound?.pkg=="com.android.chrome")=Composer(text?.toString().orEmpty(),hintText?.toString(),isShowingHintText,
  chrome,textSelectionStart,textSelectionEnd)
 private fun Node.composerHint():Boolean {
  val id=viewIdResourceName?.substringAfterLast('/')
  val hint=(hintText ?: contentDescription ?: if(isShowingHintText)text else null)?.toString()?.lowercase(java.util.Locale.ROOT)
  return id in setOf("prompt-textarea","composer","message_input") ||
   knownHint(hint)
 }
 data class ChatState(val ready:Boolean,val reason:String,val transientFocus:Boolean=false,val commandPresent:Boolean=false,val generating:Boolean=false,val inputClear:Boolean=false)
 private var refreshAfterAction=false
 fun inspectChat():ChatState {
  if(modelSwitchPending || modelGestureInFlight)return ChatState(false,"Проверяется смена модели")
  return inspectChatInternal()
 }
 private fun inspectChatInternal():ChatState {
  if(refreshAfterAction){
   refreshAfterAction=false
   if(android.os.Build.VERSION.SDK_INT>=33)clearCache()
  }
  val root=rootInActiveWindow
  if(root==null || root.packageName?.toString()==packageName ||
    windows.any{it.type==Win.TYPE_INPUT_METHOD && it.id==root.windowId}){
   val otherApp=windows.any{it.type==Win.TYPE_APPLICATION && (it.isActive || it.isFocused) && it.id!=bound?.id}
   return ChatState(false,"Ждём возврата фокуса в выбранное окно",
    bound!=null && (!otherApp || !preparingSend && !awaitingDelivery))
  }
  if(root.key()!=bound){
   val snapshot=windows
   val overlay=snapshot.singleOrNull{it.id==root.windowId}
   val app=snapshot.singleOrNull{it.type==Win.TYPE_APPLICATION && (it.isActive || it.isFocused)}
   if(bound!=null && app?.id==bound?.id && app?.root?.key()==bound &&
     (overlay?.type==Win.TYPE_SYSTEM || overlay?.type==Win.TYPE_ACCESSIBILITY_OVERLAY))
    return ChatState(false,"Системная панель поверх чата · ждём возврата фокуса",transientFocus=true)
   // A focus gap never clears the selection. An in-flight send cannot be resumed
   // across a different window; a safe idle wait can use the existing bounded pause.
   val paused=bound!=null && !preparingSend && !awaitingDelivery &&
    root.packageName?.toString()!=bound?.pkg
   return ChatState(false,"Вернитесь в привязанный чат",transientFocus=paused)
  }
  if(!trusted(root))return ChatState(false,"Адрес не подтверждён. Откройте chatgpt.com в Chrome с видимой строкой адреса")
  if(binding?.matches(root.key(),modelOrigin(root))!=true)
   return ChatState(false,"Открыта другая вкладка или чат · привязка сохранена")
  val tree=nodes(root)
  if(tree.isEmpty())return ChatState(false,"Дерево окна неполное или слишком большое",transientFocus=true)
  var editors=0
  var knownComposer=false
  var editorStructure=""
  var sends=0
  var busy=false
  var field:Composer?=null
  var disabled=false
  for(node in tree){
   if(node.isVisibleToUser){
    if(node.generationControl())busy=true
    if(node.editor()){
     editors++;knownComposer=node.composerHint()
     field=node.snapshot()
     editorStructure="класс=${node.className} · фокус=${node.isFocused} · редактируемый=${node.isEditable} · известный редактор=$knownComposer"
    }
    if(node.sendControl()){sends++;disabled=!node.isEnabled}
   }

  }
  return when {
   busy && staged!=null->ChatState(false,"Генерация началась до отправки")
   pendingWindow!=null && editors==1 && field?.matchesInput(clickedText.orEmpty())==true->
    ChatState(true,"Команда ещё в поле · повтор отключён",commandPresent=true)
   pendingWindow!=null && editors==0->ChatState(true,"Ждём обновления поля")
   busy && (pendingWindow==null || (editors==1 && field?.empty(true)==true))->ChatState(false,"Ответ генерируется",generating=true)
   staged!=null && editors==0 && age()<10000->ChatState(true,"Ожидание поля")
   editors==0 && bound?.pkg=="com.android.chrome" && staged==null && pendingWindow==null->{
    refreshAfterAction=true
    recordReplySnapshot("Редактор Chrome временно отсутствует · запрошено свежее дерево")
    ChatState(false,"Редактор Chrome временно отсутствует · ждём восстановления",transientFocus=true)
   }
   editors!=1->ChatState(false,"Найдено полей: $editors · требуется одно")
   sends>1->ChatState(false,"Несколько кнопок отправки")
   staged!=null && field?.matchesInput(staged.orEmpty())==true->ChatState(true,"Ожидание кнопки отправки")
   staged!=null->ChatState(false,"После ввода текст изменился · "+field?.diagnostic())
   field?.canPrepare(sends,disabled,knownComposer)==true->ChatState(true,
    (if(sends==0)"Поле готово · ждём кнопку после ввода" else "Поле готово")+" · "+field.diagnostic(),inputClear=true)
   field?.empty(sends==1 && disabled)!=true->{
    recordReplySnapshot("Редактор: $editorStructure · ${field?.diagnostic()} · отправка=$sends · отключена=$disabled")
    ChatState(false,"Возможный черновик · ${field?.diagnostic()} · отправка: $sends, отключена: $disabled")
   }
   else->ChatState(false,"Поле чата не подтверждено")
  }
 }
 private val gate=ResponseGate()
 private val replyRefresh=ReplyRefresh()
 fun interruptObservation()=gate.interruptObservation()
 private val fastReply=FastReply()
 private var observedGeneration=false
 private var compactReply=false
 private var webTurns:Int?=null
 fun clearSession(){
  resetPending()
  sentCommand=null;acceptedAnswer=null;acceptedTurns=null;gate.begin(null);fastReply.begin(null)
 }
 private var sentCommand:String?=null
 private var acceptedAnswer:String?=null
 private var acceptedTurns:Int?=null
 fun intervalProblem():String? {
  val accepted=acceptedAnswer ?: return "Нет подтверждённого ответа"
  val current=answer(inspectChat().inputClear)
  return when { current==null -> "Ответ временно недоступен"; webTurns!=acceptedTurns -> "Изменилось число сообщений. Проверьте чат"; current==accepted -> null; else -> "Последний ответ изменился. Проверьте чат" }
 }
 private val nativeScrollIdle=ScrollIdleGate(5_000L)
 private var nativeScrollEnabled=true
 private var nativeScrollIntervalMs=NativeScrollCadence.DEFAULT_MS.toLong()
 internal fun configureNativeScrollInterval(intervalMs:Int){
  nativeScrollIntervalMs=NativeScrollCadence.clamp(intervalMs).toLong()
 }
 internal fun configureNativeScroll(enabled:Boolean){
  if(nativeScrollEnabled!=enabled){
   nativeScrollEnabled=enabled
   nativeScrollIdle.reset(android.os.SystemClock.elapsedRealtime())
  }
 }
 /** Verify the former selection after an in-process Accessibility recreation.
  * This never starts a session or acquires a new conversation. */
 internal fun recoverAccessibilityBinding(){
  if(!accessibilityLease.pending)return
  val now=android.os.SystemClock.elapsedRealtime()
  if(binding!=null || !OverlayService.panelServiceActive || OverlayService.automationRunning ||
   preparingSend || awaitingDelivery || modelSwitchPending || modelGestureInFlight ||
   !runCatching{accessEnabled() && android.provider.Settings.canDrawOverlays(this)}.getOrDefault(false)){
   accessibilityLease.clear();return
  }
  val root=rootInActiveWindow
  val address=root?.let{modelOrigin(it)}
  val normal=root!=null && root.packageName?.toString()=="com.android.chrome" && trusted(root) &&
   !getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked &&
   getSystemService(android.os.PowerManager::class.java).isInteractive &&
   ordinaryRecoveryForeground(root) && clearRecoveryComposer(root)
  val stillSame=normal && rootInActiveWindow?.let{root!=null && it.key()==root.key() && trusted(it) && modelOrigin(it)==address}==true
  val restored=accessibilityLease.observe(now,root?.key(),address,stillSame) ?: return
  binding=restored
  nativeScrollIdle.reset(now)
  bindingEvent="восстановлена прежняя привязка после Accessibility"
  OverlayService.panelTrace.record("previous idle selection restored")
 }
 private fun ordinaryRecoveryForeground(root:Node):Boolean {
  val all=windows
  val app=all.singleOrNull{it.type==Win.TYPE_APPLICATION && it.isActive && it.id==root.windowId} ?: return false
  if(all.any{it.id!=app.id && (it.isActive || it.isFocused) && (it.type==Win.TYPE_SYSTEM || it.type==Win.TYPE_INPUT_METHOD || it.type==Win.TYPE_ACCESSIBILITY_OVERLAY)})return false
  return ModelPickerControl.inspect(root)==null
 }
 private fun clearRecoveryComposer(root:Node):Boolean {
  val tree=nodes(root)
  if(tree.any{it.isVisibleToUser && it.generationControl()})return false
  val editor=tree.filter{it.editor()}.singleOrNull() ?: return false
  val sends=tree.filter{it.isVisibleToUser && it.sendControl()}
  return sends.size<=1 && editor.snapshot(chrome=true).canPrepare(sends.size,sends.singleOrNull()?.isEnabled==false,editor.composerHint())
 }
 /** Read-only gate for restoring a genuinely detached ordinary panel. No binding,
  * menu interaction, or message action is performed here. */
 internal fun normalChatForPanelRecovery():Boolean {
  if(OverlayService.automationRunning || preparingSend || awaitingDelivery || modelSwitchPending || modelGestureInFlight)return false
  if(getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked ||
     !getSystemService(android.os.PowerManager::class.java).isInteractive)return false
  val root=targetRoot() ?: return false
  if(!ordinaryRecoveryForeground(root))return false
  val state=inspectChat()
  return state.ready && !state.generating && targetRoot()?.key()==root.key()
 }
 /** Only the explicitly attached panel may follow the bound foreground chat.
  * Idle following is separate from the sending session; no gesture guesses. */
 internal fun followIdleChat(enabled:Boolean){
  configureNativeScroll(enabled)
  if(!OverlayService.panelAvailable || OverlayService.automationRunning ||
   preparingSend || awaitingDelivery || modelSwitchPending || modelGestureInFlight)return
  val state=inspectChat()
  if(state.ready&&state.inputClear||state.generating)followResponse()
  else nativeScrollIdle.reset(android.os.SystemClock.elapsedRealtime())
 }
 private var lastFollowScroll=-3000L
 private var scrollDiagnostic="Прокрутка ещё не проверена"
 private val scrollPlan=ScrollPlan()
 private fun Node.scrollArrow():Node? {
  if(!isVisibleToUser || isEditable || isPassword)return null
  val names=listOfNotNull(contentDescription?.toString(),text?.toString())
  if(!ScrollControl.matches(names,viewIdResourceName?.substringAfterLast('/')))return null
  var node=this
  repeat(5){
   if(node.windowId!=windowId || !node.isEnabled || !node.isVisibleToUser || node.isEditable || node.isPassword)return null
   if(node.isClickable){
    if(node!=this && node.className?.toString() !in setOf("android.widget.Button","android.widget.ImageButton"))return null
    return node.takeUnless{it.sendControl()}
   }
   node=node.parent ?: return null
  }
  return null
 }
 private fun followResponse():Boolean {
  if(preparingSend||awaitingDelivery||modelSwitchPending||modelGestureInFlight)return false
  val now=android.os.SystemClock.elapsedRealtime()
  if(!nativeScrollEnabled){
   scrollDiagnostic="Прокрутка выключена"
   return false
  }
  val root=targetRoot() ?: run{nativeScrollIdle.reset(now);return false}
  if(root.packageName?.toString()!="com.android.chrome")return false
  if(!nativeScrollIdle.ready(root.key().toString()+"|"+modelOrigin(root),now)){
   scrollDiagnostic="Прокрутка: ожидание 5 с простоя"
   return false
  }
  if(now-lastFollowScroll<nativeScrollIntervalMs)return false
  val tree=nodes(root)
  if(tree.isEmpty()){scrollDiagnostic="Прокрутка: дерево недоступно";lastFollowScroll=now;return false}
  val buttons=linkedMapOf<Node,Node>()
  val scrolls=mutableListOf<Node>()
  val webScrolls=mutableListOf<Node>()
  for(n in tree){
   if(n.isEditable || n.isPassword)continue
   if(n.isVisibleToUser){
    n.scrollArrow()?.let{buttons[it]=n}
    if(n.isScrollable && n.actionList.any{it.id==Node.ACTION_SCROLL_FORWARD || it.id==Node.AccessibilityAction.ACTION_SCROLL_DOWN.id}){
     scrolls.add(n)
     if(n.className?.toString()=="android.webkit.WebView")webScrolls.add(n)
    }
   }

  }
  lastFollowScroll=now
  scrollDiagnostic="Прокрутка: стрелок ${buttons.size}, областей ${scrolls.size}, WebView ${webScrolls.size}"
  val scroller=webScrolls.singleOrNull() ?: scrolls.singleOrNull()
  val action=scrollPlan.next(buttons.size,scroller!=null)
  if(action==ScrollPlan.Action.NONE){
   scrollDiagnostic+=" · нет однозначной цели"
   return false
  }
  if(action==ScrollPlan.Action.ARROW){
   val (button,label)=buttons.entries.single()
   if(!label.refresh() || !button.refresh() || label.scrollArrow()!=button ||
      button.windowId!=root.windowId || targetRoot()?.key()!=root.key())return false
   if(button.performAction(Node.ACTION_CLICK)){
    scrollDiagnostic+=" · нажатие принято"
    refreshAfterAction=true
    return true
   }
   scrollDiagnostic+=" · нажатие отклонено"
  }
  if(scroller==null || !scroller.refresh() || targetRoot()?.key()!=root.key())return false
  val moved=scroller.scrollConversation(root.windowId)
  if(moved)refreshAfterAction=true
  scrollDiagnostic+=if(moved)" · прокрутка принята" else " · прокрутка отклонена"
  return moved
 }
 fun completedResponse(strict:Boolean):String? {
  val state=inspectChat()
  if(state.generating){observedGeneration=true;recordReplySnapshot("Этап: генерация ответа")}
  val candidate=if(state.ready)answer(state.inputClear) else null
  val virtualized=bound?.pkg=="com.android.chrome" && observedGeneration && state.ready && state.inputClear
  val eligible=gate.eligible(candidate,webTurns,virtualized)
  recordReplySnapshot(gate.diagnostic(candidate,webTurns,virtualized,android.os.SystemClock.elapsedRealtime())+" · готовность="+state.ready+" · пустое поле="+state.inputClear+" · генерация="+observedGeneration)
  if(!eligible && state.ready && state.inputClear && observedGeneration){
   val snapshot=gate.diagnostic(candidate,webTurns,virtualized,android.os.SystemClock.elapsedRealtime())+" · "+replyDiagnostic
   if(firstReplyBlock.isEmpty())firstReplyBlock=snapshot
   lastReplyBlock=snapshot
  }
  val refresh=android.os.Build.VERSION.SDK_INT>=33 && replyRefresh.due(
   android.os.SystemClock.elapsedRealtime(),
   !eligible && state.ready && state.inputClear && bound?.pkg=="com.android.chrome")
  // The next poll starts with a fresh root and revalidates the origin and editor.
  if(refresh)refreshAfterAction=true
  val following=!refresh && !eligible && (state.ready || state.generating) && followResponse()
  progress=when {
   refresh->"Обновляем дерево Chrome · "+replyDiagnostic
   following->"Прокручиваем к последнему ответу"
   state.generating->"Ответ генерируется"
   candidate==null->"Ожидаем конец ответа · "+replyDiagnostic+" · "+scrollDiagnostic
   !eligible->"Ждём новый ответ · сообщений: "+(webTurns ?: "—")+" · "+scrollDiagnostic
   compactReply->"Проверяем ответ · компактная панель · 5 с"
   else->"Проверяем стабильность ответа"
  }
  return gate.observe(candidate,!state.ready,android.os.SystemClock.elapsedRealtime(),strict || compactReply,webTurns,virtualized)?.also{acceptedAnswer=it;acceptedTurns=webTurns}
 }
 val preparingSend get()=staged!=null
 val awaitingDelivery get()=pendingWindow!=null
 private var manual=false
 private var route="Кнопка"
 private var requestedFocus:Node?=null
 private var preparedButton:Node?=null
 private var preparedBounds:TapBounds?=null
 private var gestureToken=0L
 private var sendGestureInFlight=false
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
 fun resetPending(){replyRefresh.reset();scrollPlan.reset();gestureToken++;cancelled=false;preparedBounds=null;route="Кнопка";requestedFocus=null;manual=false;preparedButton=null;dispatchTime=Long.MAX_VALUE;clickObserved=false;progress=null;clickedText=null;pendingWindow=null;staged=null;stagedEditor=null}
 internal fun attempt(command:String,manualSend:Boolean=false,shortcut:Boolean=false,panel:TapBounds?=null):SessionEngine.Result {
  progress=null
  if(sendGestureInFlight && pendingWindow==null)return SessionEngine.Result.BLOCKED
  pendingWindow?.let { window ->
   if(cancelled)return fail("Android отменил касание. Повтор отключён")
   val current=targetRoot() ?: return SessionEngine.Result.UNCERTAIN
   if(current.windowId!=window || !trusted(current)){resetPending();return SessionEngine.Result.UNCERTAIN}
   val snapshot=inspectChat()
   if(!snapshot.ready && !snapshot.generating && !snapshot.transientFocus)return fail(snapshot.reason)
   if(current.packageName?.toString()=="com.android.chrome" && !snapshot.generating){
    val empty=snapshot.inputClear
    val candidate=if(empty)answer(true) else null
    if(fastReply.observe(webTurns,candidate,empty)){
     // Keep the original turn baseline through the stability check.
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
    Receipt.CONFIRMED->{observedGeneration=snapshot.generating;resetPending();return SessionEngine.Result.CONFIRMED}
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
  if(current.isEmpty())return fail("Неполное дерево перед вводом · отправка отменена")
  val editor=current.singleOrNull{it.editor()} ?: run {
   if(staged!=null && current.isNotEmpty() && current.none{it.editor()} && age()<10000){
    progress="Ожидание поля после ввода";return SessionEngine.Result.WAIT
   }
   return fail("Поле ввода потеряно или неоднозначно")
  }
  val expected=staged
  if(expected==null){
   recordReplySnapshot("Этап: подготовка отправки · длина команды "+command.length)
   observedGeneration=false
   val previousAnswer=answer(baselineOnly=true)
   sentCommand=command;acceptedAnswer=null;acceptedTurns=null
   firstReplyBlock="";lastReplyBlock=""
   gate.begin(previousAnswer,webTurns)
   promptEvidence="";completionEvidence=""
   fastReply.begin(webTurns)
   recordReplySnapshot("Этап: до ввода · сообщений "+webTurns)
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
  sendGestureInFlight=true
  val accepted=dispatchGesture(gesture,object:GestureResultCallback(){
   override fun onCompleted(gestureDescription:GestureDescription){
    sendGestureInFlight=false
    if(gestureToken==token){route="Касание выполнено";refreshAfterAction=true}
   }
   override fun onCancelled(gestureDescription:GestureDescription){
    sendGestureInFlight=false
    if(gestureToken==token)cancelled=true
   }
  },null)
  if(!accepted){sendGestureInFlight=false;return fail("Android отклонил касание. Проверьте службу специальных возможностей")}
  progress="Одно касание · ждём подтверждение"
  return SessionEngine.Result.WAIT
 }
 private var nativeReplyDiagnostic="Chrome: ещё не проверено"
 private var replyDiagnostic="Ответ ещё не проверен"
 private var replyStructure=""
 private val replyHistory=ReplyDiagnosticTimeline()
 fun clearDiagnosticHistory(){
  replyHistory.clear();firstReplyBlock="";lastReplyBlock="";replyStructure="";promptEvidence="";completionEvidence=""
  replyDiagnostic="Ответ ещё не проверен"
  nativeReplyDiagnostic="Chrome: ещё не проверено"
  scrollDiagnostic="Прокрутка ещё не проверена"
 }
 private fun recordReplySnapshot(value:String){
  replyHistory.record(android.os.SystemClock.elapsedRealtime(),value)
 }
 private var firstReplyBlock=""
 private var lastReplyBlock=""
 private var promptEvidence=""
 private var completionEvidence=""
 var capturePromptEvidence=true
  set(value){field=value;if(!value){promptEvidence="";completionEvidence=""}}
 fun diagnosticEvidence()=if(capturePromptEvidence)listOf(completionEvidence,promptEvidence).filter{it.isNotBlank()}.joinToString("\n---\n") else ""
 private data class ReplyAxPart(val button:Boolean,val part:WebPart?)
 private fun classifyReplyNode(n:Node,root:Node,id:String):ReplyAxPart {
    val names=listOfNotNull(n.contentDescription?.toString(),n.text?.toString(),
     if(android.os.Build.VERSION.SDK_INT>=28)n.tooltipText?.toString() else null,
     n.actionList.firstOrNull{it.id==Node.ACTION_CLICK}?.label?.toString())
    val actionable=n.canClick()
    // Chrome sometimes exposes the accessible label only on the sole
    // unclickable icon child of an otherwise unnamed clickable control.
    val composerLabel=if(actionable || n.childCount==0 || n.className=="android.widget.Button")names.firstOrNull{it.length<100 && composerAction(it)} else null
    val iconAction=!actionable && n.childCount==0 && (isPromptControl(names,true,null) || composerLabel!=null) &&
     n.parent?.let{it.windowId==root.windowId && it.childCount==1 && it.canClick() &&
      !it.isEditable && it.label().isBlank()}==true
    val button=n.className?.toString() in setOf("android.widget.Button","android.widget.ImageButton") ||
     isPromptControl(names,actionable || iconAction,id) || (actionable && names.any(::isReplyAction)) ||
     ((actionable || iconAction) && composerLabel!=null)
    val heading=(android.os.Build.VERSION.SDK_INT>=28 && n.isHeading) || n.className?.toString()=="android.widget.Heading"
    val content=if(button)names.firstOrNull(::isReplyAction) ?: composerLabel ?: names.firstOrNull{it.isNotBlank()} else if(heading)n.contentDescription?.takeIf{it.isNotBlank()} ?: n.text else n.text
   if(content!=null&&content.isNotBlank()&&(heading||button||n.childCount==0)){
   return ReplyAxPart(button,WebPart(content.toString(),heading,button,actionable || iconAction,
      when{
       id=="copy-turn-action-button"->"кнопка ответа"
       id=="edit-turn-action-button"->"управление"
       n.parent?.canClick()==true->"дочерний узел действия"
       n.parent?.childCount==1->"единственный дочерний"
       n.parent!=null->"соседний текст"
       else->"без родителя"
      }))
   }
   return ReplyAxPart(button,null)
 }
 /** Same semantic projection used by the legacy reader; no state mutation. */
 private fun semanticReplyParts(root:Node,verifiedEditor:Node?):List<WebPart>? {
  val q=java.util.ArrayDeque<Pair<Node,List<Int>>>();q.add(root to emptyList())
  val seen=hashSetOf<Node>();val parts=mutableListOf<ManualReplyPart>()
  while(q.isNotEmpty()){
   val (n,path)=q.removeFirst()
   if(!seen.add(n))continue
   if(seen.size>TREE_LIMIT||n.windowId!=root.windowId||path.size>64)return null
   if(n.isPassword)continue
   if(n.editor()||n.isEditable){
    if(n==verifiedEditor&&n.editor())parts.add(ManualReplyPart(WebPart("",structuralRole="semantic-composer"),path,n.isVisibleToUser))
    continue
   }
   val id=n.viewIdResourceName?.substringAfterLast('/')?.lowercase(java.util.Locale.ROOT) ?: ""
   val classified=classifyReplyNode(n,root,id)
   classified.part?.let{part->
    val parentAction=n.parent?.let{it.windowId==root.windowId&&it.isVisibleToUser&&it.isEnabled&&
     it.canClick()&&!it.isEditable&&!it.isPassword}==true
    val actionVerified=n.isVisibleToUser&&((n.canClick()&&n.isEnabled)||
     (part.structuralRole=="дочерний узел действия"&&parentAction))
    parts.add(ManualReplyPart(part,path,n.isVisibleToUser,actionVerified))
   }
   if(classified.button)continue
   for(i in n.childCount-1 downTo 0)q.addFirst((n.getChild(i) ?: return null) to (path+i))
  }
  return markManualComposerPrefix(parts)
 }
 private fun answer(clearComposer:Boolean=false,baselineOnly:Boolean=false):String? {
  compactReply=false
  replyDiagnostic="Дерево ответа недоступно"
  webTurns=null
  val root=targetRoot() ?: return null
  if(!trusted(root)||inspectChat().reason=="Ответ генерируется")return null
  val q=java.util.ArrayDeque<android.view.accessibility.AccessibilityNodeInfo>();q.add(root)
  val web=root.packageName?.toString()=="com.android.chrome"
  val parts=mutableListOf<WebPart>()
  val structure=mutableListOf<String>()
  val answers=mutableListOf<String>();val visited=hashSetOf<Node>()
  while(q.isNotEmpty()){
   val n=q.removeFirst()
   if(!visited.add(n))continue
   if(visited.size>TREE_LIMIT){replyDiagnostic="Превышен предел дерева";return null}
   val id=n.viewIdResourceName?.substringAfterLast('/')?.lowercase(java.util.Locale.ROOT) ?: ""
   if(n.isEditable || n.isPassword)continue
   if(web){
    val classified=classifyReplyNode(n,root,id)
    classified.part?.let{part->
     val rect=android.graphics.Rect();n.getBoundsInScreen(rect)
     val parent=n.parent
     structure.add("#"+parts.size+" class="+n.className+" parent="+parent?.className+" siblings="+parent?.childCount+" visible="+n.isVisibleToUser+" bounds="+rect.toShortString()+" length="+part.text.length+" heading="+part.heading+" button="+part.button+" click="+n.canClick())
     parts.add(part)
    }
    if(classified.button)continue
   }
   if(n.isVisibleToUser&&id in setOf("assistant_message","assistant_response","assistant_message_text")){
    n.text?.toString()?.takeIf{it.isNotBlank()}?.let{answers.add(it)}
   }
   for(i in n.childCount-1 downTo 0)q.addFirst(n.getChild(i) ?: return null)
  }
  if(web){
   webTurns=userTurns(parts)
   val fresh=gate.newUserTurn(webTurns)
   val parsed=parseWebReply(parts,sentCommand.orEmpty(),clearComposer && fresh,observedGeneration,baselineOnly)
   if(!baselineOnly){
    // Shadow inspection never supplies a candidate to the sending gate.
    val shadow=parseWebReply(parts,sentCommand.orEmpty(),clearComposer && observedGeneration,observedGeneration,false)
    val comparison=when {
     parsed.answer==null && shadow.answer!=null->"только наблюдатель"
     parsed.answer!=null && shadow.answer==null->"только основной"
     parsed.answer==null->"оба не распознали"
     parsed.answer==shadow.answer->"совпадение"
     else->"различие"
    }
    recordReplySnapshot("Наблюдатель: "+comparison+" · основной="+(parsed.answer!=null)+" · альтернативный="+(shadow.answer!=null)+" · компактный="+shadow.compact)
   }
   compactReply=parsed.compact
   // Never combine old prompt text with controls from a later poll.
   promptEvidence="";completionEvidence=""
   replyDiagnostic=parsed.reason+" · ход "+gate.turnDiagnostic(webTurns)+
    " · поле "+(if(clearComposer)"пустое" else "не подтверждено")+" · генерация "+(if(observedGeneration)"была" else "не замечена")+
    " · элементов управления: "+parts.count{it.button}
   if(parsed.answer==null){
    if(parsed.reason.startsWith("не найдены действия"))replyDiagnostic+=" · "+toolbarSummary(parts)
    val last=parts.indexOfLast{it.heading && it.text.trim().trimEnd(':').lowercase(java.util.Locale.ROOT) in setOf("you said","вы сказали","вы написали","вы")}
    if(capturePromptEvidence && fresh && last>=0 && parsed.reason.startsWith("команда не совпадает")){
     val candidates=parts.drop(last+1).takeWhile{!it.heading}.filterNot{it.button}
     promptEvidence=candidates.take(8).mapIndexed{i,part->"Узел "+(i+1)+": "+part.text.take(256)}.joinToString("\n")
    }
    if(capturePromptEvidence && fresh && last>=0 && parsed.reason.startsWith("не найдены действия завершённого ответа")){
     completionEvidence=parts.drop(last+1).dropWhile{!it.heading}.filter{it.button}
      .take(16).mapIndexed{i,part->"Кнопка "+(i+1)+": "+part.text.take(120)}.joinToString("\n")
    }
    replyStructure="Версия "+runCatching{packageManager.getPackageInfo(packageName,0).versionName}.getOrNull()+" · сообщений "+webTurns+"\n"+replyDiagnostic+"\n"+structure.drop(last.coerceAtLeast(0)).take(40).joinToString("\n")
   }
   recordReplySnapshot(if(parsed.answer==null)replyStructure else "Ответ найден · сообщений "+webTurns+" · элементов управления "+parts.count{it.button})
   return parsed.answer
  }
  return answers.lastOrNull()
 }
}
