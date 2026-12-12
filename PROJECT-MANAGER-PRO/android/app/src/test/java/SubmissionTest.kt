package com.projectmanagerpro
import org.junit.Test

class SubmissionTest {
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
