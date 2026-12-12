package com.projectmanagerpro
import org.junit.Test
import android.view.inputmethod.EditorInfo

class SubmissionTest {
 @Test fun declaredSendOnly(){
  val pkg="com.android.chrome"
  check(explicitSend(pkg,EditorInfo.IME_ACTION_SEND,0))
  check(!explicitSend(pkg,EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION,0))
  check(!explicitSend(pkg,EditorInfo.IME_ACTION_SEND,42))
  check(!explicitSend("other",EditorInfo.IME_ACTION_SEND,0))
  for(action in listOf(EditorInfo.IME_ACTION_GO,EditorInfo.IME_ACTION_DONE,EditorInfo.IME_ACTION_NONE,EditorInfo.IME_ACTION_UNSPECIFIED))
   check(!explicitSend(pkg,action,0))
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
