package com.projectmanagerpro

import android.os.SystemClock
import android.view.MotionEvent
import android.view.InputDevice
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityNodeInfo as Node
import android.webkit.WebView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test

class BrowserSubmissionTest {
 private val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
 private fun awaitNode(description:String,setup:(()->Unit)?=null,match:(Node)->Boolean):Node {
  val deadline=SystemClock.elapsedRealtime()+15000
  while(SystemClock.elapsedRealtime()<deadline){
   setup?.invoke()
   if(android.os.Build.VERSION.SDK_INT>=33)automation.clearCache()
   val root=automation.rootInActiveWindow
   if(root!=null && root.packageName.toString()=="com.projectmanagerpro.compat"){
    nodes(root).singleOrNull(match)?.let{return it}
   }
   SystemClock.sleep(200)
  }
  val root=automation.rootInActiveWindow
  val dump=if(root?.packageName?.toString()=="com.projectmanagerpro.compat")
   nodes(root).joinToString{"${it.className} ${it.label()} visible=${it.isVisibleToUser} click=${it.canClick()}"} else "lost window"
  error("Timed out waiting for $description | $dump")
 }

 @Test fun setupScreen(){
  val instrumentation=InstrumentationRegistry.getInstrumentation()
  instrumentation.runOnMainSync{WebView(instrumentation.targetContext.applicationContext).destroy()}
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   lateinit var page:WebView
   lateinit var module:String
   val loaded=java.util.concurrent.CountDownLatch(1)
   val fixtureUrl="https://chatgpt.com/c/00000000-0000-0000-0000-000000000000"
   scenario.onActivity{activity->
    val labels=mutableListOf<String>()
    fun visit(v:android.view.View){
     if(v is android.widget.Button && v.isShown)labels.add(v.text.toString())
     if(v is android.view.ViewGroup)for(i in 0 until v.childCount)visit(v.getChildAt(i))
    }
    visit(activity.window.decorView)
    check("Настроить всё" in labels && "Специальные возможности" in labels && "Поверх других приложений" in labels)
    check("Встроенный ChatGPT · тест" in labels)
    module=activity.assets.open("model-picker.js").bufferedReader().use{it.readText()}
    // Offline document at a synthetic origin. Never contact ChatGPT or an account.
    page=WebView(activity).apply{isFocusable=true;isFocusableInTouchMode=true}
    activity.setContentView(page)
    page.settings.blockNetworkLoads=true
    page.settings.javaScriptEnabled=true
    page.webViewClient=object:android.webkit.WebViewClient(){
     override fun onPageFinished(view:WebView,url:String?){loaded.countDown()}
    }
    page.loadDataWithBaseURL(fixtureUrl,"""
      <meta name="viewport" content="width=device-width, initial-scale=1">
      <div style="position:fixed;bottom:15px;left:8px">
       <textarea id="prompt-textarea" style="width:90px;height:40px"></textarea>
       <button id="model" aria-controls="menu" aria-expanded="false">6.2 Sol Instant</button>
       <button id="send" onclick="window.sends++">Send</button>
      </div>
      <div id="menu" role="menu" hidden style="position:fixed;top:15px;left:8px">
       <button role="menuitemradio" aria-checked="true">6.2 Sol Instant</button>
       <button role="menuitemradio" aria-checked="false">6.2 Sol Средний</button>
       <button role="menuitemradio" aria-checked="false">6.2 Sol High</button>
      </div>
      <script>
       window.sends=0;
       const b=document.getElementById('model'),m=document.getElementById('menu');
       b.onclick=()=>{m.hidden=false;b.setAttribute('aria-expanded','true')};
       for(const opt of m.querySelectorAll('button'))opt.onclick=()=>{
        b.textContent=opt.textContent;
        for(const o of m.querySelectorAll('button'))o.setAttribute('aria-checked',String(o===opt));
        m.hidden=true;b.setAttribute('aria-expanded','false');
       };
      </script>
    """.trimIndent(),"text/html","UTF-8",fixtureUrl)
   }
   check(loaded.await(15,java.util.concurrent.TimeUnit.SECONDS)){"Offline WebView did not load"}
   fun eval(js:String):String{
    var value:String?=null
    val done=java.util.concurrent.CountDownLatch(1)
    scenario.onActivity{
     page.evaluateJavascript(js){raw->value=raw;done.countDown()}
    }
    check(done.await(10,java.util.concurrent.TimeUnit.SECONDS)){"Offline JS callback missing"}
    return value.orEmpty()
   }
   // onPageFinished does not imply the renderer is visible or has received focus.
   val painted=java.util.concurrent.CountDownLatch(1)
   scenario.onActivity{
    page.requestFocusFromTouch()
    page.postVisualStateCallback(1L,object:WebView.VisualStateCallback(){
     override fun onComplete(requestId:Long){painted.countDown()}
    })
   }
   check(painted.await(10,java.util.concurrent.TimeUnit.SECONDS)){"Offline WebView not rendered"}
   val preflight="""JSON.stringify({
    origin:location.origin==='https://chatgpt.com',
    path:location.pathname==='/c/00000000-0000-0000-0000-000000000000',
    visible:document.visibilityState==='visible',
    focus:document.hasFocus(),
    editor:!!document.querySelector('#prompt-textarea')?.getBoundingClientRect().width,
    empty:document.querySelector('#prompt-textarea')?.value===''
   })"""
   val expected="""{"origin":true,"path":true,"visible":true,"focus":true,"editor":true,"empty":true}"""
   val readyBy=SystemClock.elapsedRealtime()+10000
   var readiness=""
   var nativeReady=false
   do{
    scenario.onActivity{activity->
     nativeReady=activity.hasWindowFocus() && page.isAttachedToWindow && page.isShown
     if(nativeReady && !page.hasFocus())page.requestFocusFromTouch()
     nativeReady=nativeReady && page.hasFocus()
    }
    readiness=org.json.JSONTokener(eval(preflight)).nextValue() as? String ?: ""
    if(nativeReady && readiness==expected)break
    SystemClock.sleep(120)
   }while(SystemClock.elapsedRealtime()<readyBy)
   check(nativeReady && readiness==expected){"Offline preflight native=$nativeReady DOM=$readiness"}
   val key="__pmp_00000000000000000000000000000001"
   fun select(command:BrowserModelPolicy.Command,expectedStatus:String){
    check(eval(BrowserModelPolicy.script(module,command,key))=="\"pending\"")
    val deadline=SystemClock.elapsedRealtime()+5000
    var result=eval(BrowserModelPolicy.pollScript(key))
    while(result=="\"pending\"" && SystemClock.elapsedRealtime()<deadline){
     SystemClock.sleep(120);result=eval(BrowserModelPolicy.pollScript(key))
    }
    check(result=="\"$expectedStatus\""){"Offline model selection: "+result}
    check(eval("window.sends")=="0")
    eval(BrowserModelPolicy.cancelScript(key))
    check(eval("typeof window.PMProModelPicker==='undefined'")=="true")
    check(eval("typeof window['$key']==='undefined'")=="true")
   }
   select(BrowserModelPolicy.Command.MEDIUM,"Подтверждено: medium")
   select(BrowserModelPolicy.Command.HIGH,"Подтверждено: high")
   select(BrowserModelPolicy.Command.INSTANT,"Подтверждено: instant")
   eval("document.querySelector('#prompt-textarea').value='keep draft'")
   select(BrowserModelPolicy.Command.MEDIUM,"Редактор содержит текст.")
   check(eval("document.querySelector('#prompt-textarea').value==='keep draft' && document.querySelector('#model').textContent==='6.2 Sol Instant'")=="true")
   // Reuse the already focused, offline WebView; no account, network or real send.
   lateinit var quickModule:String
   lateinit var scrollModule:String
   scenario.onActivity{activity->
    quickModule=activity.assets.open("webview-quick.js").bufferedReader().use{it.readText()}
    scrollModule=activity.assets.open("webview-chat-scroll.js").bufferedReader().use{it.readText()}
   }
   fun quick(command:BrowserModelPolicy.Command,expectedStatus:String){
    check(eval(BrowserModelPolicy.script(quickModule,command,key))=="\"pending\"")
    val deadline=SystemClock.elapsedRealtime()+5000
    var result=eval(BrowserModelPolicy.pollScript(key))
    while(result=="\"pending\"" && SystemClock.elapsedRealtime()<deadline){
     SystemClock.sleep(120);result=eval(BrowserModelPolicy.pollScript(key))
    }
    check(result=="\"$expectedStatus\""){"Offline quick command: "+result}
    eval(BrowserModelPolicy.cancelScript(key))
    check(eval("typeof window.PMProNativeQuick==='undefined'")=="true")
   }
   quick(BrowserModelPolicy.Command.CONTINUE,"Редактор содержит текст.")
   check(eval("window.sends===0 && document.querySelector('#prompt-textarea').value==='keep draft'")=="true")
   eval("document.querySelector('#prompt-textarea').value=''")
   quick(BrowserModelPolicy.Command.CONTINUE,"Команда передана кнопке отправки. Проверьте ответ в чате.")
   check(eval("window.sends===1 && document.querySelector('#prompt-textarea').value==='п'")=="true")
   quick(BrowserModelPolicy.Command.CONTINUE,"Редактор содержит текст.")
   check(eval("window.sends===1")=="true")
   eval("document.querySelector('#prompt-textarea').value='';document.querySelector('#send').hidden=true")
   quick(BrowserModelPolicy.Command.STATUS,"Команда оставлена в редакторе. Отправка не подтверждена; проверьте вручную.")
   check(eval("window.sends===1 && document.querySelector('#prompt-textarea').value==='с'")=="true")
   eval("""document.body.insertAdjacentHTML('afterbegin','<main><div id="chatScroll" style="height:220px;overflow:auto;width:100%"><div data-message-author-role="assistant" style="height:900px"></div></div></main>')""")
   check(eval(BrowserModelPolicy.scrollScript(scrollModule))=="\"scroll-ok\"")
   check(eval("document.querySelector('#chatScroll').scrollTop > 0 && window.sends===1")=="true")
   // An identified user turn and assistant turn with its own completion action.
   // No text from this fixture leaves the WebView: only fixed result codes.
   lateinit var nextModule:String
   scenario.onActivity{activity->
    nextModule=BrowserModelPolicy.nextSource(module,
     activity.assets.open("recommendation.js").bufferedReader().use{it.readText()},
     activity.assets.open("response-watcher.js").bufferedReader().use{it.readText()},
     activity.assets.open("webview-model-next.js").bufferedReader().use{it.readText()})
   }
   eval("""document.querySelector('#prompt-textarea').value='';document.querySelector('#chatScroll').innerHTML='<div data-message-author-role="user" data-message-id="u1">Fixture prompt</div><div data-message-author-role="assistant" data-message-id="a1"><p>Fixture reply</p><p>MODEL_NEXT: HIGH</p><button data-testid="copy-turn-action-button" aria-label="Copy response">Copy</button></div>'""")
   fun nextAction(command:BrowserModelPolicy.Command,expected:String){
    check(eval(BrowserModelPolicy.script(nextModule,command,key))=="\"pending\"")
    val deadline=SystemClock.elapsedRealtime()+5500
    var result=eval(BrowserModelPolicy.pollScript(key))
    while(result=="\"pending\""&&SystemClock.elapsedRealtime()<deadline){
     SystemClock.sleep(120);result=eval(BrowserModelPolicy.pollScript(key))
    }
    check(result=="\"$expected\""){"Offline MODEL_NEXT: "+result}
    eval(BrowserModelPolicy.cancelScript(key))
    check(eval("typeof window.PMProResponseWatcher==='undefined'")=="true")
   }
   val reportRaw=eval(BrowserModelPolicy.script(nextModule,BrowserModelPolicy.Command.REPORT,key))
   val report=org.json.JSONTokener(reportRaw).nextValue() as? String ?: error("Offline report was not a string")
   check(BrowserModelPolicy.safeReport(report)!=null){"Offline report missing fixed format"}
   check(report.contains("RESPONSE: completed")&&report.contains("source=semantic")&&report.contains("user=1; reply=1; complete=1"))
   check(!report.contains("Fixture prompt")&&!report.contains("Fixture reply")&&!report.contains("/c/")&&!report.contains("message:u1"))
   nextAction(BrowserModelPolicy.Command.READ_NEXT,"next-high")
   check(eval("document.querySelector('#model').textContent==='6.2 Sol Instant' && window.sends===1")=="true")
   nextAction(BrowserModelPolicy.Command.APPLY_NEXT,"Подтверждено: high")
   check(eval("document.querySelector('#model').textContent==='6.2 Sol High' && window.sends===1")=="true")
   eval("document.querySelector('[data-message-id=a1]').setAttribute('aria-busy','true')")
   nextAction(BrowserModelPolicy.Command.READ_NEXT,"next-generating")
   eval("""document.querySelector('[data-message-id=a1]').removeAttribute('aria-busy');document.querySelector('[data-message-id=a1]').innerHTML='<blockquote>MODEL_NEXT: INSTANT</blockquote><button data-testid="copy-turn-action-button" aria-label="Copy response">Copy</button>'""")
   nextAction(BrowserModelPolicy.Command.APPLY_NEXT,"next-unsafe")
   check(eval("document.querySelector('#model').textContent==='6.2 Sol High' && window.sends===1")=="true")

   // Assistant-only fixture: no user roles or Edit anchors. The latest
   // locally repeated rating toolbar owns the answer, not the prompt.
   eval("""document.querySelector('#chatScroll').innerHTML=
    '<div><div><div><div><p>MODEL_NEXT: STOP</p><button aria-label="UNKNOWN_PROMPT_CONTROL"></button></div><div><p>Earlier reply</p></div></div><div><div><button aria-label="Оценить ответ"></button></div></div></div></div>'+
    '<div><div><div><div><p>MODEL_NEXT: INSTANT</p><button aria-label="UNKNOWN_PROMPT_CONTROL"></button></div><div><p>MODEL_NEXT: MEDIUM</p></div></div><div><div><button aria-label="Оценить ответ"></button></div></div></div></div>'""")
   val localReportRaw=eval(BrowserModelPolicy.script(nextModule,BrowserModelPolicy.Command.REPORT,key))
   val localReport=org.json.JSONTokener(localReportRaw).nextValue() as? String ?: error("No assistant-only report")
   check(BrowserModelPolicy.safeReport(localReport)!=null)
   check(localReport.contains("RESPONSE: completed; source=assistant-only")&&localReport.contains("user=0; reply=1; complete=1")){"Assistant-only fixture: "+localReport}
   nextAction(BrowserModelPolicy.Command.READ_NEXT,"next-medium")
   check(eval("document.querySelector('#model').textContent==='6.2 Sol High' && window.sends===1")=="true")
   nextAction(BrowserModelPolicy.Command.APPLY_NEXT,"Подтверждено: medium")
   eval("""document.querySelector('#chatScroll').insertAdjacentHTML('beforeend','<div>Unknown streaming tail MODEL_NEXT: STOP</div>')""")
   nextAction(BrowserModelPolicy.Command.READ_NEXT,"next-unconfirmed")
   check(eval("document.querySelector('#model').textContent==='6.2 Sol Средний' && window.sends===1")=="true")

   scenario.onActivity{(page.parent as? android.view.ViewGroup)?.removeView(page);page.destroy()}
  }
 }

 // A cold WebView may expose only the two container nodes. Recreate the
 // local test document once before interaction, never replay a click.
 private fun scrollFixture(scenario:ActivityScenario<MainActivity>,install:(MainActivity)->Unit,
  name:String,match:(Node)->Boolean):Node {
  scenario.onActivity{install(it)}
  val deadline=SystemClock.elapsedRealtime()+8000
  var restored=false
  return awaitNode(name,{
   if(!restored && SystemClock.elapsedRealtime()>=deadline){
    restored=true
    scenario.onActivity{install(it)}
   }
  },match)
 }
 @Test fun scrollToLatest(){
  val instrumentation=InstrumentationRegistry.getInstrumentation()
  instrumentation.runOnMainSync{WebView(instrumentation.targetContext.applicationContext).destroy()}
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   fun install(activity:MainActivity){
    val page=WebView(activity)
    activity.setContentView(page)
    page.settings.blockNetworkLoads=true
    page.settings.javaScriptEnabled=true
    page.loadDataWithBaseURL(null,"""
     <meta name="viewport" content="width=device-width, initial-scale=1">
     <button onclick="window.scrollTo(0,document.body.scrollHeight)">Scroll to bottom</button>
     <button>Send message</button>
     <div style="height:500vh"></div><button>Latest reply</button>
    ""","text/html","UTF-8",null)
   }
   val arrow=scrollFixture(scenario,::install,"scroll arrow"){n->n.isVisibleToUser && n.isClickable &&
    ScrollControl.matches(listOfNotNull(n.contentDescription?.toString(),n.text?.toString()),null)}
   check(arrow.performAction(Node.ACTION_CLICK))
   awaitNode("visible reply after scroll"){it.isVisibleToUser && it.isClickable && it.label().contains("latest reply",true)}
  }
 }
 @Test fun fixedArrowFallback(){
  val instrumentation=InstrumentationRegistry.getInstrumentation()
  instrumentation.runOnMainSync{WebView(instrumentation.targetContext.applicationContext).destroy()}
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   fun install(activity:MainActivity){
    val page=WebView(activity)
    activity.setContentView(page)
    page.settings.blockNetworkLoads=true
    page.settings.javaScriptEnabled=true
    page.loadDataWithBaseURL(null,"""
     <meta name="viewport" content="width=device-width, initial-scale=1">
     <button style="position:fixed;top:10px" onclick="this.textContent='Still here'">Scroll to bottom</button>
     <div style="height:130vh"></div><button>Reached footer</button>
    ""","text/html","UTF-8",null)
   }
   val arrow=scrollFixture(scenario,::install,"stationary arrow"){it.isVisibleToUser && it.isClickable && it.label()=="scroll to bottom"}
   check(arrow.performAction(Node.ACTION_CLICK))
   awaitNode("ineffective click"){it.isVisibleToUser && it.isClickable && it.label()=="still here"}
   val area=awaitNode("web scroll area"){it.isVisibleToUser && it.isScrollable &&
    it.actionList.any{a->a.id==Node.ACTION_SCROLL_FORWARD || a.id==Node.AccessibilityAction.ACTION_SCROLL_DOWN.id}}
   check(!area.scrollConversation(arrow.windowId+1))
   check(area.scrollConversation(arrow.windowId))
   awaitNode("footer after semantic scroll"){it.isVisibleToUser && it.isClickable && it.label()=="reached footer"}
  }
 }
 @Test fun delayedWebSend()=exercise(false)
 @Test fun keepComposerFocused()=exercise(true)

 @Test fun rejectedOnBlurIsNotDelivery()=exercise(true,true)

 @Test fun ctrlEnterWithoutBlur()=exercise(true,true,true)

 @Test fun touchConfirmedArrow()=exercise(true,touch=true)

 private fun exercise(requireFocus:Boolean,rejectOnBlur:Boolean=false,shortcut:Boolean=false,touch:Boolean=false){
  // Cold WebView initialization can recreate the launcher. Initialize the
  // provider before launching and restore the fixture on every new instance.
  val instrumentation=InstrumentationRegistry.getInstrumentation()
  val app=instrumentation.targetContext.applicationContext as android.app.Application
  instrumentation.runOnMainSync{WebView(app).destroy()}
  ActivityScenario.launch(MainActivity::class.java).use{scenario->
   lateinit var page:WebView
   lateinit var connection:android.view.inputmethod.InputConnection
   fun install(activity:MainActivity){
    page=WebView(activity)
    activity.setContentView(page)
    page.settings.blockNetworkLoads=true
    page.settings.javaScriptEnabled=true
    page.loadDataWithBaseURL(null,"""
     <meta name="viewport" content="width=device-width, initial-scale=1">
     <div role="textbox" aria-label="Ask anything" contenteditable="true" id="box"
          style="padding:20px;border:1px solid black"></div>
     <button hidden id="submitBtn" aria-label="Send message">Send message</button>
     <p id="receipt"></p>
     <script>
      const editor=document.querySelector('#box'), btn=document.querySelector('#submitBtn');
      let sent=0, touches=0;
      btn.addEventListener('touchstart',()=>touches++);
      editor.oninput=()=>{document.querySelector('#receipt').innerText='Input event';setTimeout(()=>btn.hidden=false,400);};
      let enters=0;
      // Model a mobile composer that invalidates a prepared control on early blur.
      if($rejectOnBlur){
       editor.onblur=()=>{btn.disabled=true;document.querySelector('#receipt').innerText='Blur rejected';};
       btn.onmousedown=e=>e.preventDefault();
      }
      editor.onkeydown=e=>{
       if(e.key!=='Enter')return;
       if($shortcut && e.ctrlKey && !e.repeat && document.activeElement===editor){
        e.preventDefault();
        deliver();
       }else enters++;
      };
      btn.onclick=()=>{if(!$shortcut)deliver();};
      function deliver(){
       if(($touch && touches!==1) || enters || editor.innerText.trim()!=='Continue')return;
       document.querySelector('#receipt').innerText='Delivered '+(++sent);
       editor.textContent='';
       btn.disabled=true;
      }
     </script>
    """.trimIndent(),"text/html","UTF-8",null)
   }
   scenario.onActivity{install(it)}
   // Only the pre-input setup can be repeated, never a command or a click.
   // Cold WebView can expose only its two container nodes. Recover the local
   // document at most once BEFORE claiming input; never replay a send or touch.
   val retryAt=SystemClock.elapsedRealtime()+7000
   var recoveredFixture=false
   val input=awaitNode("editable",{
    scenario.onActivity{activity->
     if(!recoveredFixture&&((page.context!==activity&&!page.isAttachedToWindow)||SystemClock.elapsedRealtime()>=retryAt)){
      recoveredFixture=true
      val previous=page
      if(previous.context===activity&&previous.isAttachedToWindow){
       (previous.parent as? android.view.ViewGroup)?.removeView(previous)
       previous.destroy()
      }
      install(activity)
     }
    }
   }){it.editor()}
   if(!input.isFocused)input.performAction(Node.ACTION_FOCUS)
   SystemClock.sleep(1000)
   check(input.refresh())
   check(input.isFocused)
   scenario.onActivity{
    connection=checkNotNull(page.onCreateInputConnection(android.view.inputmethod.EditorInfo()))
    check(connection.commitText("Continue",1))
   }
   val send=awaitNode("enabled send"){it.sendButton() && it.isEnabled}
   check(!send.submitOnce(input,"Changed",true))
   if(requireFocus){
    SystemClock.sleep(1000)
    val refreshed=awaitNode("same send with editor focused"){it.sendButton() && it.isEnabled}
    check(refreshed==send && input.refresh() && input.isFocused)
    if(touch){
     val info=automation.serviceInfo
     info.flags=info.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
     automation.serviceInfo=info
     val stable=send.screenBox()
     val point=checkNotNull(verifiedCenter(refreshed,input,stable,automation.windows,null,app.resources.displayMetrics.density))
     val now=SystemClock.uptimeMillis()
     for(action in listOf(MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP)){
      val event=MotionEvent.obtain(now,SystemClock.uptimeMillis(),action,point.x.toFloat(),point.y.toFloat(),0)
      event.source=InputDevice.SOURCE_TOUCHSCREEN
      try{check(automation.injectInputEvent(event,true))}finally{event.recycle()}
      SystemClock.sleep(65)
     }
    }else if(shortcut){
     scenario.onActivity{ctrlEnter{event->check(connection.sendKeyEvent(event))}}
    }else check(refreshed.submitOnce(input,"Continue",true))
   }else check(send.submitOnce(input,"Continue",true))
   if(rejectOnBlur && !shortcut){
    awaitNode("rejected on blur"){it.text?.toString()=="Blur rejected" && it.childCount==0}
    check(input.refresh())
    val retained=input.text.toString().trimEnd('\n')=="Continue"
    check(retained && receipt(1000,retained,false)==Receipt.WAIT_TEXT)
    check(receipt(20000,retained,false)==Receipt.TIMEOUT_TEXT)
    return@use
   }
   awaitNode("DOM receipt"){it.text?.toString()=="Delivered 1" && it.childCount==0}
   check(input.refresh() && input.text.isNullOrBlank())
   check(!send.submitOnce(input,"Continue",true))
  }
 }
}

