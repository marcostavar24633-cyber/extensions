package com.projectmanagerpro
class RealmeTraceTest {
 @org.junit.Test fun refreshWithoutRepeatingSend(){
  val policy=ReplyRefresh()
  check(!policy.due(5000,false))
  check(!policy.due(9000,true))
  check(policy.due(11000,true))
  check(!policy.due(12000,true))
  check(policy.due(16000,true))
  check(!policy.due(26000,true))
  check(!policy.due(31000,false))
  check(!policy.due(32000,true))
  check(policy.due(34000,true))
  policy.reset()
  check(!policy.due(50000,true))
 }
 @org.junit.Test fun summaryExcludesPrivateLabelsAndOldControls(){
  val parts=listOf(WebPart("Поделиться",button=true),WebPart("ChatGPT сказал:",heading=true),
   WebPart("Секретный ответ"),WebPart("Копировать",button=true,actionable=true),
   WebPart("Добавить файлы и другое",button=true),WebPart("Секретное название",button=true),
   WebPart("Диктовать",button=true),WebPart("Отправить",button=true))
  check(toolbarSummary(parts)=="Панель: копия › файлы › ? › диктовка › отправка")
  check(toolbarSummary(parts+WebPart("Вы сказали:",heading=true))=="Нет последнего ответа")
 }
}
