package com.projectmanagerpro

/** Only the current session holds replies. Notes never contain chat text. */
class AntiStuckEngine {
 data class Decision(val command:String?=null,val stop:String?=null,val note:String="",val step:Int=0)
 private data class Sample(val text:String,val words:Set<String>,val kind:String)
 private val history=mutableListOf<Sample>()
 private val recentResults=mutableListOf<String>()
 private var interventions=0
 private var confirmed=false
 fun reset(){recentResults.clear();history.clear();interventions=0;confirmed=false}

 private val intervention=Regex("требуется (подтверждение пользователя|вмешательство пользователя|ваше подтверждение|доступ)|подтвердите|введите (код|пароль)|выберите вариант|предоставьте доступ|разрешите доступ|requires your confirmation|please confirm|permission required|enter (your |the )?(password|code)")
 private val failure=Regex("""(?<![\p{L}\p{N}])(ошибка|failed|error)(?![\p{L}\p{N}])""")
 private val promise=Regex("""^(сейчас |далее |затем )?(проверю|сделаю|начну|продолжу|попробую|исправлю|реализую|собираюсь|планирую)(?![\p{L}\p{N}])""")
 private val result=Regex("""(?<![\p{L}\p{N}])(исправил[аи]?|реализовал[аи]?|добавил[аи]?|собрал[аи]?|тесты прошли|пройдено \d+ тестов|tests passed|build successful|commit [a-f0-9]{7,40})(?![\p{L}\p{N}])""")
 private fun sample(text:String):Sample {
  val kind=when {
   listOf("нет прогресса","без изменений","no progress","задача заблокирована").any{text.contains(it)} -> "нет прогресса"
   failure.containsMatchIn(text) -> "ошибка"
   result.containsMatchIn(text) && !Regex("не (исправил|реализовал|добавил|собрал)|не прошли").containsMatchIn(text) -> "результат"
   promise.containsMatchIn(text) && text.length<=240 -> "только планы"
   else -> ""
  }
  return Sample(text,Regex("""[\p{L}\p{N}]+""").findAll(text).map{it.value}.filter{it.length>2}.toSet(),kind)
 }
 private fun matches(a:Sample,b:Sample):Boolean {
  if(a.text==b.text)return true
  if(a.kind!=b.kind)return false
  if(a.kind=="только планы" || a.kind=="нет прогресса")return true
  if(a.kind=="ошибка" || a.kind=="результат")return false
  if(minOf(a.words.size,b.words.size)<12)return false
  val common=a.words.intersect(b.words).size
  return common>=0.88*(a.words.size+b.words.size-common)
 }

 fun evaluate(response:String?,threshold:Int,autoConfirm:Boolean=false,enabled:Boolean=true):Decision {
  if(response.isNullOrBlank())return Decision(stop="Ответ недоступен для анализа")
  val text=response.lowercase().replace(Regex("""\s+""")," ").trim()
  if(autoConfirm && text in setOf("продолжить разработку?","продолжать работу?")){
   if(confirmed)return Decision(stop="Повторный запрос подтверждения: нужна проверка")
   confirmed=true
   return Decision(command="Да, продолжай",note="Автоподтверждение продолжения")
  }
  // Only ignore Kotlin safe calls and Elvis operators inside delimited code.
  val prose=Regex("`{3}[\\s\\S]*?`{3}|`[^`\\n]+`").replace(response){
   it.value.replace("?.",".").replace("?:",":")
  }
  if('?' in prose || intervention.containsMatchIn(text))return Decision(stop="Нужен ответ пользователя")
  confirmed=false
  if(!enabled){reset();return Decision()}
  val current=sample(text)
  val fresh=current.kind=="результат" && text !in recentResults
  if(fresh){
   recentResults.add(text)
   if(recentResults.size>10)recentResults.removeAt(0)
  }
  if(fresh && interventions>0){
   history.clear()
   interventions=0
   history.add(current)
   return Decision(note="Новый результат · возврат к основной команде")
  }
  history.add(current)
  if(history.size>10)history.removeAt(0)
  val n=threshold.coerceIn(2,5)
  fun repeats(period:Int):Boolean {
   val start=history.size-n*period
   return start>=0 && (start+period until history.size).all{matches(history[it],history[it-period])}
  }
  val reason=when {
   repeats(1)->when(current.kind){
    "ошибка"->"повтор ошибки"
    "только планы","нет прогресса"->current.kind
    else->"повтор ответа"
   }
   repeats(2)->"цикл из двух ответов"
   else->return Decision()
  }
  history.clear()
  interventions++
  if(interventions>2)return Decision(stop="Антитупик · $reason · нужна проверка")
  val instruction=when {
   interventions==2 -> "Зафиксируй блокировку, её причину и условие возврата. Если другой безопасный подход недоступен, выбери независимую уже согласованную задачу проекта: надёжность, тесты, интерфейс или документацию. Выполни проверяемый шаг. Не обходи ограничения и не заявляй о непроверенном результате."
   reason=="повтор ошибки" -> "Выясни причину повторной ошибки. Проверь исправление вместо повторения той же попытки."
   reason=="только планы" -> "Выполни один доступный шаг и покажи проверяемый результат."
   else -> "Сверь выполненное с исходной целью. Перейди к следующему доступному шагу без повтора сделанного."
  }
  return Decision(command=instruction,step=interventions,note="Антитупик · $reason · шаг $interventions/2")
 }
}
