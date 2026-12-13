package com.projectmanagerpro
import org.junit.Test
import android.view.inputmethod.EditorInfo

class SubmissionTest {
 @Test fun stableCenterOnly(){
  val app=TapBounds(0,0,1080,2400)
  val button=TapBounds(900,1200,1020,1320)
  check(button.x==960 && button.y==1260)
  check(safeCenter(button,button,app,listOf(TapBounds(0,1400,1080,2400)),3f))
  check(!safeCenter(null,button,app,emptyList(),3f))
  check(!safeCenter(button.copy(top=1201),button,app,emptyList(),3f))
  check(!safeCenter(button,button,app,listOf(TapBounds(900,1100,1000,1300)),3f))
  check(!safeCenter(button,button,app.copy(bottom=1300),emptyList(),3f))
  check(!safeCenter(app,app,app,emptyList(),3f))
 }
 @Test fun declaredSendOnly(){
  val pkg="com.android.chrome"
  check(explicitSend(pkg,EditorInfo.IME_ACTION_SEND,0))
  check(!explicitSend(pkg,EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION,0))
  check(!explicitSend(pkg,EditorInfo.IME_ACTION_SEND,42))
  check(!explicitSend("other",EditorInfo.IME_ACTION_SEND,0))
  for(action in listOf(EditorInfo.IME_ACTION_GO,EditorInfo.IME_ACTION_DONE,EditorInfo.IME_ACTION_NONE,EditorInfo.IME_ACTION_UNSPECIFIED))
   check(!explicitSend(pkg,action,0))
 }
 @Test fun traceIsBoundedAndReset(){
  val trace=SessionTrace()
  trace.begin(5000,"Авто")
  repeat(230){trace.record(6000,"Этап $it")}
  trace.record(7000,"Этап 229")
  check(trace.report().lines().size==200)
  check(trace.report().endsWith("1 с · Этап 229"))
  trace.begin(9000,"Вручную")
  check(trace.report()=="0 с · Старт · Вручную")
 }
 @Test fun editorWithoutArrow(){
  check(editorOnlyAllowed(2000,0,true,false,true,false))
  check(editorOnlyAllowed(2000,0,true,false,false,true))
  check(!editorOnlyAllowed(2000,0,true,false,false,false))
  check(!editorOnlyAllowed(2000,1,true,false,true,true))
  check(!editorOnlyAllowed(2000,2,true,false,true,true))
  check(!editorOnlyAllowed(2000,0,false,false,true,true))
  check(!editorOnlyAllowed(2000,0,true,true,true,true))
  check(!editorOnlyAllowed(10000,0,true,false,true,true))
 }
 @Test fun chromeInput(){
  val command="Продолжить разработку"
  val field=Composer(command+"\n",null,false,true,0,0)
  check(field.matchesInput(command))
  val afterBreak=command.length+1
  check(!field.copy(selectionStart=afterBreak,selectionEnd=afterBreak).matchesInput(command))
  check(!field.copy(chrome=false).matchesInput(command))
  for(s in listOf(" ", "!", "\n\n"," другой текст"))check(!field.copy(value=command+s).matchesInput(command))
 }
 @Test fun browserLabels(){
  check(sendName("Отправить сообщение (Enter)"))
  check(sendName("Send follow-up"))
  check(!sendName("Send feedback"))
  check(!sendName("Отправить ссылку"))
  check(!sendName("Отправить сообщение другу"))
 }
 @Test fun delayedButton(){
  check(sendReady(1000,0,false)!=null)
  check(sendReady(6000,1,false)!=null)
  check(sendReady(7000,1,true)==null)
  check(sendReady(8000,2,true)!=null)
  check(sendReady(10000,1,true)!=null)
  check(sendName("Отправить сообщение"))
  check(!sendName("Остановить"))
  check(!sendName("Отправить отзыв"))
 }
}
