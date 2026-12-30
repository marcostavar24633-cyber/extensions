package com.projectmanagerpro

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.MotionEvent
import android.view.KeyEvent
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.net.http.SslError
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONTokener
import java.util.UUID

/**
 * Opt-in browser inside the existing APK. Toolbar is native, not a system overlay.
 * No JavascriptInterface, password/cookie export, background sends or auth workaround.
 * A WebView result is advisory only and never authorizes another operation.
 */
class BrowserModelActivity:Activity(){
 private lateinit var browser:WebView
 private lateinit var status:TextView
 private lateinit var originLabel:TextView
 private lateinit var recoveryBar:LinearLayout
 private val actions=mutableListOf<Button>()
 private val handler=Handler(Looper.getMainLooper())
 private var foreground=false
 private var ready=false
 private var ticket:String?=null
 private var epoch=0L
 private var blocked=false
 private var script:String?=null
 private var quickScript:String?=null
 private var nextSource:String?=null
 private var observeKey:String?=null
 private var observeAddress:String?=null
 private var observeBusy=false
 private var autoModel=true
 private var autoLabel:Button?=null
 private lateinit var nextStatus:TextView
 private var lastReport:String?=null
 private val nextTick=object:Runnable{
  override fun run(){
   if(isDestroyed||isFinishing||!foreground)return
   if(autoModel&&canAct()&&browser.hasFocus()&&BrowserModelPolicy.conversation(browser.url)){
    if(ticket==null&&!observeBusy)observeNext()
   }else if(observeKey!=null)stopObservation()
   handler.postDelayed(this,1500)
  }
 }
 private var scrollScript:String?=null
 private var autoScroll=true
 private var scrollBusy=false
 private val scrollIdle=ScrollIdleGate()
 private var scrollReady=false
 private var scrollGeneration=0L
 private var scrollInteraction=0L
 private var lastQuickAt=-5000L
 private var scrollLabel:Button?=null
 private val prefs by lazy { getSharedPreferences("browser_model_pilot",MODE_PRIVATE) }
 private val scrollTick=object:Runnable{
  override fun run(){
   if(isDestroyed||isFinishing||!foreground)return
   val eligible=autoScroll&&ticket==null&&canAct()&&browser.hasFocus()&&BrowserModelPolicy.conversation(browser.url)
   scrollReady=scrollIdle.ready(if(eligible)browser.url else null,SystemClock.elapsedRealtime())
   updateScrollLabel()
   if(scrollReady&&!scrollBusy)scrollOnce()
   handler.postDelayed(this,800)
  }
 }
 private fun updateScrollLabel(){
  val label=if(!autoScroll)"Прокрутка: выкл" else if(scrollReady)"Прокрутка: вкл" else "Прокрутка: пауза"
  if(scrollLabel?.text!=label)scrollLabel?.text=label
 }
 private fun resetScroll(){
  scrollIdle.reset(SystemClock.elapsedRealtime());scrollReady=false;scrollGeneration++;scrollInteraction++;scrollBusy=false;updateScrollLabel()
 }
 private fun manualScrollActivity(held:Boolean?=null){
  val now=SystemClock.elapsedRealtime()
  if(held==null)scrollIdle.activity(now) else scrollIdle.touch(now,held)
  scrollInteraction++;scrollReady=false;updateScrollLabel()
 }
 private fun scrollOnce(){
  if(scrollBusy||ticket!=null||!canAct()||!browser.hasFocus()||!BrowserModelPolicy.conversation(browser.url))return
  scrollScript?.let{js->
   val generation=++scrollGeneration
   scrollBusy=true
   browser.evaluateJavascript(js){if(generation==scrollGeneration)scrollBusy=false}
  }
 }
 private fun jumpToEnd(){
  if(ticket!=null||!canAct()||!BrowserModelPolicy.conversation(browser.url))return
  val address=browser.url
  val stamp=epoch
  manualScrollActivity()
  val interaction=scrollInteraction
  if(!browser.requestFocus())return
  handler.postDelayed({
   if(stamp==epoch&&interaction==scrollInteraction&&address==browser.url&&canAct())scrollOnce()
  },150)
 }
 private fun canAct()=foreground && hasWindowFocus() && ready && !blocked &&
  !OverlayService.panelAvailable && !OverlayService.automationRunning &&
  AutomationAccessibility.instance?.preparingSend!=true &&
  AutomationAccessibility.instance?.awaitingDelivery!=true &&
  ::browser.isInitialized && browser.isShown && BrowserModelPolicy.chat(browser.url)


 @SuppressLint("SetJavaScriptEnabled","ClickableViewAccessibility")
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(ProTheme.bg)}
  val navigation=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
  originLabel=TextView(this).apply{setTextColor(ProTheme.text);text="ChatGPT · встроенный тест"}
  navigation.addView(originLabel,LinearLayout.LayoutParams(0,-2,1f))
  fun navigationButton(label:String,task:()->Unit){navigation.addView(Button(this).apply{text=label;isAllCaps=false;ProTheme.button(this);textSize=12f;setOnClickListener{task()}},LinearLayout.LayoutParams(-2,-2))}
  navigationButton("Назад"){if(browser.canGoBack())browser.goBack() else finish()}
  navigationButton("Закрыть"){finish()}
  root.addView(navigation,-1,-2)
  val bar=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
  fun action(label:String,task:()->Unit):Button=Button(this).apply{
   text=label;isAllCaps=false;ProTheme.button(this);textSize=13f
   setOnClickListener{task()}
   bar.addView(this,LinearLayout.LayoutParams(0,-2,1f))
  }
  actions+=action("Instant"){perform(BrowserModelPolicy.Command.INSTANT)}
  actions+=action("Средний"){perform(BrowserModelPolicy.Command.MEDIUM)}
  actions+=action("High"){perform(BrowserModelPolicy.Command.HIGH)}
  actions+=action("Диагн."){perform(BrowserModelPolicy.Command.REPORT)}
  root.addView(bar,-1,-2)
  autoScroll=prefs.getBoolean("autoScroll",true)
  autoModel=prefs.getBoolean("autoModel",true)
  val quickBar=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
  fun smallButton(row:LinearLayout,label:String,description:String,task:()->Unit):Button=Button(this).apply{
   text=label;contentDescription=description;isAllCaps=false;ProTheme.button(this);textSize=12f
   minWidth=0;minimumWidth=0;setPadding(2,0,2,0)
   setOnClickListener{task()}
   row.addView(this,LinearLayout.LayoutParams(0,-2,1f))
  }
  actions+=smallButton(quickBar,"П","Продолжай"){perform(BrowserModelPolicy.Command.CONTINUE)}
  actions+=smallButton(quickBar,"Д","Действуй"){perform(BrowserModelPolicy.Command.ACT)}
  actions+=smallButton(quickBar,"С","Статус"){perform(BrowserModelPolicy.Command.STATUS)}
  actions+=smallButton(quickBar,"Проверка","Проверить результат"){perform(BrowserModelPolicy.Command.VERIFY)}
  actions+=smallButton(quickBar,"План","План следующих действий"){perform(BrowserModelPolicy.Command.PLAN)}
  root.addView(quickBar,-1,-2)
  val controlBar=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
  scrollLabel=smallButton(controlBar,if(autoScroll)"Прокрутка: пауза" else "Прокрутка: выкл","Переключить автопрокрутку"){
   autoScroll=!autoScroll
   prefs.edit().putBoolean("autoScroll",autoScroll).apply()
   resetScroll()
   if(autoScroll && canAct())browser.requestFocus()
  }
  autoLabel=smallButton(controlBar,autoModelText(),"Переключить наблюдение MODEL_NEXT"){
   autoModel=!autoModel
   prefs.edit().putBoolean("autoModel",autoModel).apply()
   autoLabel?.text=autoModelText()
   if(!autoModel){stopObservation();nextStatus.text="Автовыбор выключен"}
   else if(canAct())browser.requestFocus()
  }
  actions+=smallButton(controlBar,"Передай","Передай проект"){perform(BrowserModelPolicy.Command.HANDOFF)}
  root.addView(controlBar,-1,-2)
  val nextBar=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
  actions+=smallButton(nextBar,"Читать MODEL_NEXT","Прочитать завершённый ответ"){perform(BrowserModelPolicy.Command.READ_NEXT)}
  actions+=smallButton(nextBar,"Применить","Применить подтверждённый MODEL_NEXT"){perform(BrowserModelPolicy.Command.APPLY_NEXT)}
  smallButton(nextBar,"Копировать","Копировать обезличенную диагностику"){copyReport()}
  actions+=smallButton(nextBar,"В конец","Перейти в конец чата"){jumpToEnd()}
  root.addView(nextBar,-1,-2)
  nextStatus=TextView(this).apply{setTextColor(ProTheme.muted);text=if(autoModel)"Автовыбор: наблюдение (пилот)" else "Автовыбор выключен";setPadding(8,2,8,2)}
  root.addView(nextStatus,-1,-2)
  status=TextView(this).apply{setTextIsSelectable(true);setTextColor(ProTheme.muted);text="Вход вручную. Старая сессия Chrome не переносится.";setPadding(8,6,8,6)}
  root.addView(status,-1,-2)
  recoveryBar=LinearLayout(this).apply{
   orientation=LinearLayout.HORIZONTAL
   visibility=View.GONE
  }
  smallButton(recoveryBar,"В обычный браузер","Открыть ChatGPT в обычном браузере"){
   // Only the fixed public home address, not the blocked OAuth URL or cookies.
   val opened=runCatching{
    startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(BrowserModelPolicy.home)).addCategory(Intent.CATEGORY_BROWSABLE))
   }.isSuccess
   if(opened)finish() else status.text="Браузер не найден. Закройте тест и откройте ChatGPT вручную."
  }
  smallButton(recoveryBar,"Начать заново","Перезагрузить официальный ChatGPT"){
   if(blocked){
    stopObservation();lastReport=null;ready=false;resetScroll();blocked=false
    recoveryBar.visibility=View.GONE
    browser.visibility=View.VISIBLE
    invalidate("Загрузка ChatGPT…")
    waitForPanel(20)
   }
  }
  root.addView(recoveryBar,-1,-2)
  browser=WebView(this).apply{
   isFocusable=true
   isFocusableInTouchMode=true
   settings.apply{
    javaScriptEnabled=true
    domStorageEnabled=true
    allowFileAccess=false
    allowContentAccess=false
    mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
    safeBrowsingEnabled=true
    setSupportMultipleWindows(false)
    javaScriptCanOpenWindowsAutomatically=false
   }
   CookieManager.getInstance().setAcceptThirdPartyCookies(this,false)
   webViewClient=object:WebViewClient(){
    override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest):Boolean{
     if(!request.isForMainFrame)return false
     if(BrowserModelPolicy.origin(request.url.toString())!=null)return false
     blockPage(view,"Вход во встроенном браузере требует внешнего сервиса. Откройте ChatGPT в обычном браузере или начните заново.")
     return true
    }
    override fun onPageStarted(view:WebView,url:String?,favicon:android.graphics.Bitmap?){
     stopObservation();lastReport=null;ready=false;resetScroll();invalidate("Загрузка…")
     val host=BrowserModelPolicy.origin(url)
     originLabel.text=host?.let{"HTTPS · "+it} ?: "Неподдерживаемый адрес"
     if(host==null){blockPage(view,"Неподдерживаемый адрес. Откройте обычный браузер или начните заново.");return}
    }
    override fun onPageFinished(view:WebView,url:String?){
     if(blocked || url!=view.url || BrowserModelPolicy.origin(view.url)==null)return
     ready=BrowserModelPolicy.chat(view.url)
     status.text=if(ready)"Откройте существующий чат. Автовыбор: наблюдение и явное применение." else "Официальная страница входа. Модуль здесь отключён."
     refresh()
    }
    override fun doUpdateVisitedHistory(view:WebView,url:String?,isReload:Boolean){
     if(observeAddress!=url){stopObservation();lastReport=null}
     if(ticket!=null)invalidate("Адрес изменился. Проверьте редактор и модель вручную.")
     refresh()
    }
    override fun onReceivedSslError(view:WebView,handler:SslErrorHandler,error:SslError){
     handler.cancel();blockPage(view,"Ошибка защищённого соединения. Переход остановлен.")
    }
    override fun onReceivedHttpError(view:WebView,request:WebResourceRequest,errorResponse:android.webkit.WebResourceResponse){
     if(request.isForMainFrame)blockPage(view,"Сайт отклонил загрузку встроенного браузера.")
    }
    override fun onReceivedError(view:WebView,request:WebResourceRequest,error:WebResourceError){
     if(request.isForMainFrame)blockPage(view,"Страница недоступна во встроенном браузере.")
    }
   }
  }
  // Observe only actual native user input, never consume it or synthesize gestures.
  browser.setOnTouchListener{_,event->
   when(event.actionMasked){
    MotionEvent.ACTION_DOWN,MotionEvent.ACTION_POINTER_DOWN,MotionEvent.ACTION_MOVE->manualScrollActivity(true)
    MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->manualScrollActivity(false)
   }
   false
  }
  browser.setOnGenericMotionListener{_,event->
   if(event.actionMasked==MotionEvent.ACTION_SCROLL)manualScrollActivity()
   false
  }
  browser.setOnKeyListener{_,_,event->
   if(event.action==KeyEvent.ACTION_DOWN||event.action==KeyEvent.ACTION_UP)manualScrollActivity()
   false
  }
  root.addView(browser,LinearLayout.LayoutParams(-1,0,1f))
  androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root){v,insets->
   val bars=insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars() or androidx.core.view.WindowInsetsCompat.Type.displayCutout())
   v.setPadding(bars.left,bars.top,bars.right,bars.bottom)
   insets
  }
  setContentView(root)
  refresh()
  script=runCatching{assets.open("model-picker.js").bufferedReader().use{it.readText()}}.getOrNull()
  quickScript=runCatching{assets.open("webview-quick.js").bufferedReader().use{it.readText()}}.getOrNull()
  scrollScript=runCatching{BrowserModelPolicy.scrollScript(assets.open("webview-chat-scroll.js").bufferedReader().use{it.readText()})}.getOrNull()
  nextSource=runCatching{BrowserModelPolicy.nextSource(requireNotNull(script),
   assets.open("recommendation.js").bufferedReader().use{it.readText()},
   assets.open("response-watcher.js").bufferedReader().use{it.readText()},
   assets.open("webview-model-next.js").bufferedReader().use{it.readText()})}.getOrNull()
  if(script==null || quickScript==null || scrollScript==null || nextSource==null){status.text="Модуль отсутствует в сборке";blocked=true;refresh();return}
  // The old overlay must have finished its explicit shutdown before any browser loads.
  waitForPanel(20)
 }
 private fun blockPage(view:WebView,message:String){
  if(blocked)return
  blocked=true;ready=false;lastReport=null
  stopObservation();resetScroll();invalidate(message)
  view.stopLoading();view.visibility=View.INVISIBLE
  recoveryBar.visibility=View.VISIBLE
 }
 private fun waitForPanel(attempts:Int){
  if(isFinishing||isDestroyed)return
  if(!OverlayService.panelAvailable && !OverlayService.automationRunning &&
     AutomationAccessibility.instance?.preparingSend!=true &&
     AutomationAccessibility.instance?.awaitingDelivery!=true){
   browser.loadUrl(BrowserModelPolicy.home);return
  }
  if(attempts<=0){blocked=true;invalidate("Старая панель не остановлена. Закройте тест.");return}
  handler.postDelayed({waitForPanel(attempts-1)},100)
 }
 @Suppress("DEPRECATION")
 private fun copyReport(){
  val report=BrowserModelPolicy.safeReport(lastReport)
  if(report==null){status.text="Сначала нажмите «Диагн.» в активном чате.";return}
  val info=packageManager.getPackageInfo(packageName,0)
  val version=info.versionName?.takeIf{it.matches(Regex("[0-9.]+(?:-[a-zA-Z0-9.-]+)?"))} ?: "unknown"
  val header="Версия: $version; код=${info.versionCode}; автоScroll=$autoScroll; автоModel=$autoModel; autoApplyVerified=${BrowserModelPolicy.AUTO_APPLY_VERIFIED}"
  (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("AutoClick Pro · диагностика","$header\n$report"))
  status.text="Обезличенная диагностика скопирована."
 }
 private fun autoModelText()=if(autoModel)if(BrowserModelPolicy.AUTO_APPLY_VERIFIED)"Автовыбор: вкл" else "Автовыбор: тест" else "Автовыбор: выкл"
 private fun stopObservation(){
  val old=observeKey
  observeKey=null;observeAddress=null;observeBusy=false
  if(old!=null&&::browser.isInitialized&&BrowserModelPolicy.chat(browser.url)){
   browser.evaluateJavascript(BrowserModelPolicy.cancelScript(old),null)
  }
  if(::nextStatus.isInitialized&&autoModel)nextStatus.text="Автовыбор: наблюдение приостановлено"
 }
 private fun observeNext(){
  if(!canAct()||!browser.hasFocus()||ticket!=null||!autoModel||observeBusy||!BrowserModelPolicy.conversation(browser.url))return
  val address=browser.url
  if(observeKey!=null&&observeAddress!=address)stopObservation()
  val previous=observeKey
  val key=previous?:"__pmp_"+UUID.randomUUID().toString().replace("-","")
  val js=if(previous==null)BrowserModelPolicy.installObservation(nextSource?:return,key) else BrowserModelPolicy.observationScript(key)
  observeKey=key;observeAddress=address;observeBusy=true
  browser.evaluateJavascript(js){raw->
   if(observeKey!=key)return@evaluateJavascript
   observeBusy=false
   if(!autoModel||!canAct()||browser.url!=address){stopObservation();return@evaluateJavascript}
   val result=decode(raw)
   if(result=="next-missing"||result==null){stopObservation();return@evaluateJavascript}
   nextStatus.text=BrowserModelPolicy.safeStatus(result)?: "MODEL_NEXT: результат не подтверждён"
  }
 }
 private fun refresh(){
  val enabled=canAct() && ticket==null
  actions.forEach{it.isEnabled=enabled}
 }
 private fun decode(raw:String?):String?=raw?.let{runCatching{JSONTokener(it).nextValue() as? String}.getOrNull()}
 private fun invalidate(message:String){
  val old=ticket
  ticket=null;epoch++
  if(old!=null && ::browser.isInitialized && BrowserModelPolicy.chat(browser.url)){
   browser.evaluateJavascript(BrowserModelPolicy.cancelScript(old),null)
  }
  if(::status.isInitialized)status.text=message
  if(::browser.isInitialized)refresh()
 }
 private fun perform(command:BrowserModelPolicy.Command){
  if(isFinishing || isDestroyed || !canAct() || ticket!=null)return
  if(command==BrowserModelPolicy.Command.REPORT)lastReport=null
  val quick=command.quickIndex!=null
  val source=(when{
   quick -> quickScript
   command==BrowserModelPolicy.Command.READ_NEXT||command==BrowserModelPolicy.Command.APPLY_NEXT||command==BrowserModelPolicy.Command.REPORT -> nextSource
   else -> script
  }) ?: return
  // Future auto-apply cannot overlap an explicit action. Observation-only keeps the baseline for quick commands.
  if(BrowserModelPolicy.AUTO_APPLY_VERIFIED)stopObservation()
  if(quick){
   val now=SystemClock.elapsedRealtime()
   if(now-lastQuickAt<1800L){status.text="Повторное нажатие заблокировано. Дождитесь ответа.";return}
   lastQuickAt=now
  }
  val key="__pmp_"+UUID.randomUUID().toString().replace("-","")
  ticket=key
  val stamp=++epoch
  val address=browser.url
  refresh()
  // Return focus after the native button's click. Chromium observes it asynchronously.
  if(!browser.requestFocus()){invalidate("Чат не в фокусе.");return}
  // The module exports into a lexical object, NOT the page's global scope.
  // Only an ephemeral, allowlisted status slot is exposed; no native callable bridge.
  val js=BrowserModelPolicy.script(source,command,key)
  handler.postDelayed({
   if(stamp==epoch && ticket==key)invalidate("Действие прервано. Проверьте редактор и модель вручную.")
  },5500)
  status.text=if(quick)"Команда…" else "Проверка…"
  handler.postDelayed({
   if(stamp!=epoch || ticket!=key)return@postDelayed
   if(!canAct() || !browser.hasFocus() || browser.url!=address){
    invalidate("Проверка прервана. Проверьте модель вручную.");return@postDelayed
   }
   browser.evaluateJavascript(js){raw->
    if(stamp!=epoch || ticket!=key)return@evaluateJavascript
    val result=decode(raw)
    if(result=="pending")poll(key,stamp,address,30)
    else complete(key,stamp,BrowserModelPolicy.safeStatus(result))
   }
  },150)
 }
 private fun poll(key:String,stamp:Long,address:String?,attempts:Int){
  if(stamp!=epoch || ticket!=key)return
  if(!canAct() || !browser.hasFocus() || browser.url!=address || attempts<=0){
   invalidate("Проверка прервана. Проверьте модель вручную.");refresh();return
  }
  handler.postDelayed({
   if(stamp!=epoch || ticket!=key)return@postDelayed
   browser.evaluateJavascript(BrowserModelPolicy.pollScript(key)){raw->
    if(stamp!=epoch || ticket!=key)return@evaluateJavascript
    val result=decode(raw)
    if(result=="pending")poll(key,stamp,address,attempts-1)
    else complete(key,stamp,BrowserModelPolicy.safeStatus(result))
   }
  },150)
 }
 private fun complete(key:String,stamp:Long,result:String?){
  if(stamp!=epoch || ticket!=key)return
  BrowserModelPolicy.safeReport(result)?.let{lastReport=it}
  invalidate(result ?: "Результат не подтверждён. Проверьте редактор и модель вручную.")
  refresh()
 }
 override fun onResume(){super.onResume();foreground=true;browser.onResume();resetScroll();refresh();handler.removeCallbacks(scrollTick);handler.post(scrollTick);handler.removeCallbacks(nextTick);handler.post(nextTick)}
 override fun onWindowFocusChanged(hasFocus:Boolean){
  super.onWindowFocusChanged(hasFocus)
  if(::browser.isInitialized && !isDestroyed){
   if(!hasFocus){stopObservation();resetScroll()}
   if(!hasFocus && ticket!=null)invalidate("Фокус изменился. Проверьте редактор и модель вручную.")
   refresh()
  }
 }
 override fun onPause(){
  foreground=false
  resetScroll()
  handler.removeCallbacks(scrollTick)
  handler.removeCallbacks(nextTick);stopObservation()
  if(ticket!=null)invalidate("Действие прервано. Проверьте редактор и модель вручную.")
  browser.onPause();refresh();super.onPause()
 }
 override fun onDestroy(){
  handler.removeCallbacksAndMessages(null)
  stopObservation();invalidate("Закрыто");browser.stopLoading()
  (browser.parent as? LinearLayout)?.removeView(browser)
  browser.destroy()
  super.onDestroy()
 }
}
