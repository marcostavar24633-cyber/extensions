package com.projectmanagerpro

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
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
 private val actions=mutableListOf<Button>()
 private val handler=Handler(Looper.getMainLooper())
 private var foreground=false
 private var ready=false
 private var ticket:String?=null
 private var epoch=0L
 private var blocked=false
 private var script:String?=null
 private var quickScript:String?=null
 private var scrollScript:String?=null
 private var autoScroll=true
 private var scrollBusy=false
 private var lastQuickAt=-5000L
 private var scrollLabel:Button?=null
 private val prefs by lazy { getSharedPreferences("browser_model_pilot",MODE_PRIVATE) }
 private val scrollTick=object:Runnable{
  override fun run(){
   if(isDestroyed||isFinishing||!foreground)return
   if(autoScroll && !scrollBusy && ticket==null && canAct() && browser.hasFocus()) {
    scrollScript?.let { js ->
     scrollBusy=true
     browser.evaluateJavascript(js){scrollBusy=false}
    }
   }
   handler.postDelayed(this,800)
  }
 }
 private fun canAct()=foreground && hasWindowFocus() && ready && !blocked &&
  !OverlayService.panelAvailable && !OverlayService.automationRunning &&
  AutomationAccessibility.instance?.preparingSend!=true &&
  AutomationAccessibility.instance?.awaitingDelivery!=true &&
  ::browser.isInitialized && browser.isShown && BrowserModelPolicy.chat(browser.url)


 @SuppressLint("SetJavaScriptEnabled")
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  val root=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(ProTheme.bg)}
  originLabel=TextView(this).apply{setTextColor(ProTheme.text);text="ChatGPT · встроенный тест"}
  root.addView(originLabel,-1,-2)
  val bar=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
  fun action(label:String,task:()->Unit):Button=Button(this).apply{
   text=label;isAllCaps=false;ProTheme.button(this);textSize=13f
   setOnClickListener{task()}
   bar.addView(this,LinearLayout.LayoutParams(0,-2,1f))
  }
  action("Назад"){if(browser.canGoBack())browser.goBack() else finish()}
  actions+=action("Instant"){perform(BrowserModelPolicy.Command.INSTANT)}
  actions+=action("Средний"){perform(BrowserModelPolicy.Command.MEDIUM)}
  actions+=action("Проверить"){perform(BrowserModelPolicy.Command.CHECK)}
  action("Закрыть"){finish()}
  root.addView(bar,-1,-2)
  autoScroll=prefs.getBoolean("autoScroll",true)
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
  scrollLabel=smallButton(controlBar,if(autoScroll)"Прокрутка: вкл" else "Прокрутка: выкл","Переключить автопрокрутку"){
   autoScroll=!autoScroll
   prefs.edit().putBoolean("autoScroll",autoScroll).apply()
   scrollLabel?.text=if(autoScroll)"Прокрутка: вкл" else "Прокрутка: выкл"
   if(autoScroll && canAct())browser.requestFocus()
  }
  actions+=smallButton(controlBar,"Передай","Передай проект"){perform(BrowserModelPolicy.Command.HANDOFF)}
  root.addView(controlBar,-1,-2)
  status=TextView(this).apply{setTextIsSelectable(true);setTextColor(ProTheme.muted);text="Вход вручную. Старая сессия Chrome не переносится.";setPadding(8,6,8,6)}
  root.addView(status,-1,-2)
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
     invalidate("Внешний переход заблокирован. Если вход требует другой сервис, вернитесь к обычному браузеру.")
     return true
    }
    override fun onPageStarted(view:WebView,url:String?,favicon:android.graphics.Bitmap?){
     ready=false;scrollBusy=false;invalidate("Загрузка…")
     val host=BrowserModelPolicy.origin(url)
     originLabel.text=host?.let{"HTTPS · "+it} ?: "Неподдерживаемый адрес"
     if(host==null){blocked=true;view.stopLoading();view.visibility=View.INVISIBLE;status.text="Переход остановлен. Закройте тест.";return}
    }
    override fun onPageFinished(view:WebView,url:String?){
     if(blocked || url!=view.url || BrowserModelPolicy.origin(view.url)==null)return
     ready=BrowserModelPolicy.chat(view.url)
     status.text=if(ready)"Откройте существующий чат. Команды и выбор модели — вручную." else "Официальная страница входа. Модуль здесь отключён."
     refresh()
    }
    override fun doUpdateVisitedHistory(view:WebView,url:String?,isReload:Boolean){
     if(ticket!=null)invalidate("Адрес изменился. Проверьте редактор и модель вручную.")
     refresh()
    }
    override fun onReceivedSslError(view:WebView,handler:SslErrorHandler,error:SslError){
     handler.cancel();blocked=true;invalidate("Ошибка защищённого соединения. Закройте тест.");view.visibility=View.INVISIBLE
    }
    override fun onReceivedHttpError(view:WebView,request:WebResourceRequest,errorResponse:android.webkit.WebResourceResponse){
     if(request.isForMainFrame){blocked=true;invalidate("Сайт отклонил загрузку. Закройте тест.");view.visibility=View.INVISIBLE}
    }
    override fun onReceivedError(view:WebView,request:WebResourceRequest,error:WebResourceError){
     if(request.isForMainFrame){blocked=true;invalidate("Страница недоступна. Закройте тест.")}
    }
   }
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
  if(script==null || quickScript==null || scrollScript==null){status.text="Модуль отсутствует в сборке";blocked=true;refresh();return}
  // The old overlay must have finished its explicit shutdown before any browser loads.
  waitForPanel(20)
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
  val quick=command.quickIndex!=null
  val source=(if(quick)quickScript else script) ?: return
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
  invalidate(result ?: "Результат не подтверждён. Проверьте редактор и модель вручную.")
  refresh()
 }
 override fun onResume(){super.onResume();foreground=true;browser.onResume();refresh();handler.removeCallbacks(scrollTick);handler.post(scrollTick)}
 override fun onWindowFocusChanged(hasFocus:Boolean){
  super.onWindowFocusChanged(hasFocus)
  if(::browser.isInitialized && !isDestroyed){
   if(!hasFocus && ticket!=null)invalidate("Фокус изменился. Проверьте редактор и модель вручную.")
   refresh()
  }
 }
 override fun onPause(){
  foreground=false
  handler.removeCallbacks(scrollTick)
  if(ticket!=null)invalidate("Действие прервано. Проверьте редактор и модель вручную.")
  browser.onPause();refresh();super.onPause()
 }
 override fun onDestroy(){
  handler.removeCallbacksAndMessages(null)
  invalidate("Закрыто");browser.stopLoading()
  (browser.parent as? LinearLayout)?.removeView(browser)
  browser.destroy()
  super.onDestroy()
 }
}
