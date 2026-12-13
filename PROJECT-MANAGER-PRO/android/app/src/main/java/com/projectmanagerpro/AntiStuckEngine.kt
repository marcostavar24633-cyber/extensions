package com.projectmanagerpro

/** Only the current session holds replies. Notes never contain chat text. */
class AntiStuckEngine {
 data class Decision(val command:String?=null,val stop:String?=null,val note:String="",val step:Int=0)
 private data class Sample(val text:String,val words:Set<String>,val kind:String)
 private val history=mutableListOf<Sample>()
 private val recentResults=mutableListOf<String>()
 var stalls=0
  private set
 private var lastTurn=0
 private var confirmed=false
 fun reset(){recentResults.clear();history.clear();stalls=0;lastTurn=0;confirmed=false}

 private val intervention=Regex("требуется (подтверждение пользователя|вмешательство пользователя|ваше подтверждение|доступ)|подтвердите|введите (код|пароль)|выберите вариант|предоставьте доступ|разрешите доступ|requires your confirmation|please confirm|permission required|enter (your |the )?(password|code)")
 private val taskBlock=Regex("требуется (вмешательство пользователя|доступ)|нужно (ваше участие|участие пользователя)|без вашего участия|предоставьте доступ|requires user intervention")
 private val protectedRequest=Regex("подтвердите|подтверждение|пароль|секрет|токен|введите код|разрешите|permission|password|confirm|secret|token")
 private val failure=Regex("""(?<![\p{L}\p{N}])(ошибка|failed|error)(?![\p{L}\p{N}])""")
 private fun sample(text:String):Sample {
  val kind=if(failure.containsMatchIn(text))"ошибка" else ""
  return Sample(text,Regex("""[\p{L}\p{N}]+""").findAll(text).map{it.value}.filter{it.length>2}.toSet(),kind)
 }
 private fun matches(a:Sample,b:Sample):Boolean {
  if(a.text==b.text)return true
  if(a.kind!=b.kind)return false
  if(a.kind=="ошибка")return false
  if(minOf(a.words.size,b.words.size)<12)return false
  val common=a.words.intersect(b.words).size
  return common>=0.88*(a.words.size+b.words.size-common)
 }

 fun evaluate(response:String?,threshold:Int,autoConfirm:Boolean=false,enabled:Boolean=true,turn:Int?=null,stallLimit:Int=5,verifiedChange:Boolean=false):Decision {
  val limit=stallLimit.coerceIn(1,20)
  if(turn!=null && turn<=lastTurn)return Decision()
  if(turn!=null)lastTurn=turn
  if(response.isNullOrBlank())return Decision(stop="Ответ недоступен для анализа")
  val text=response.lowercase().replace(Regex("""\s+""")," ").trim()
  if(enabled && response.lineSequence().lastOrNull{it.isNotBlank()}?.trim()?.trimEnd('.','!')?.equals("ПРОГРЕСС НЕВОЗМОЖЕН",ignoreCase=true)==true)return Decision(stop="Антитупик · прогресс невозможен")
  if(autoConfirm && text in setOf("продолжить разработку?","продолжать работу?")){
   if(confirmed)return Decision(stop="Повторный запрос подтверждения: нужна проверка")
   confirmed=true
   return Decision(command="Да, продолжай",note="Автоподтверждение продолжения")
  }
  // Only ignore Kotlin safe calls and Elvis operators inside delimited code.
  val prose=Regex("`{3}[\\s\\S]*?`{3}|`[^`\\n]+`").replace(response){
   it.value.replace("?.",".").replace("?:",":")
  }
  if(enabled && taskBlock.containsMatchIn(text) && !protectedRequest.containsMatchIn(text) && '?' !in prose){
   stalls=(stalls+1).coerceAtMost(limit)
   if(stalls>=limit)return Decision(stop="Антитупик · $limit/$limit · независимые задачи не найдены")
   return Decision(command="Зафиксируй блокировку исходной задачи. Не выполняй действие, требующее участия пользователя. Не повторяй уже заблокированные задачи этого сеанса. Выбери независимое полезное улучшение в рамках согласованного проекта, реализуй его доступными инструментами и проверь тестами. После проверяемого результата вернись к основной цели, если блокировка устранена; иначе продолжай независимые задачи. Не обходи ограничения.",note="Антитупик · блокировка задачи · независимое улучшение",step=2)
  }
  if('?' in prose || intervention.containsMatchIn(text))return Decision(stop="Нужен ответ пользователя")
  confirmed=false
  if(!enabled){reset();return Decision()}
  val current=sample(text.takeLast(32000))
  if(verifiedChange){
   history.clear();history.add(current);stalls=0
   return Decision(note="GitHub · подтверждено изменение файлов")
  }
  val report=ProgressSignals.read(response)
  if(report.reason.isEmpty() && report.evidence.any{it !in recentResults} && !Regex("нет доступа к (репозиторию|github|инструментам)|доступ к (репозиторию|github) отсутствует|repository access unavailable|no access to (github|the repository)").containsMatchIn(text)){
   val recovered=stalls>0
   recentResults.addAll(report.evidence.toList().takeLast(32))
   while(recentResults.size>32)recentResults.removeAt(0)
   history.clear();history.add(current);stalls=0
   return Decision(note=if(recovered)"Новый результат · возврат к основной команде" else "")
  }
  history.add(current)
  if(history.size>25)history.removeAt(0)
  val n=threshold.coerceIn(2,5)
  fun repeats(period:Int):Boolean {
   val start=history.size-n*period
   return start>=0 && (start+period until history.size).all{matches(history[it],history[it-period])}
  }
  val accessClaim=Regex("нет доступа к (репозиторию|github|инструментам)|доступ к (репозиторию|github) отсутствует|repository access unavailable|no access to (github|the repository)").containsMatchIn(text)
  val reason=when {
   accessClaim->"доступ не подтверждён"
   report.reason.isNotEmpty()->report.reason
   // Shared test counts and build summaries occur in unrelated reports.
   // Only a repeated bare commit identifies the same result on its own.
   report.evidence.any{it.startsWith("commit ")} &&
    Regex("""(?i)(?:commit|коммит)\s+`?[a-f0-9]{7,40}`?[.!]?""").matches(response.trim())->"уже сообщённый коммит"
   repeats(1)->if(current.kind=="ошибка")"повтор ошибки" else "повтор ответа"
   repeats(2)->"цикл из двух ответов"
   (3..5).any{repeats(it)}->"цикл из нескольких ответов"
   else->return Decision()
  }
  // The configurable similarity threshold applies only to ambiguous repeats.
  if(stalls==0 && report.reason.isEmpty() && report.evidence.isEmpty())stalls=1
  stalls=(stalls+1).coerceAtMost(limit)
  val note="Антитупик · $reason"
  if(stalls>=limit)return Decision(stop="Антитупик · $limit/$limit · работа остановлена. Проверьте блокировку.")
  if(accessClaim && stalls==1)return Decision("Проверь доступ фактическим вызовом разрешённого инструмента чтения репозитория. Сообщи результат вызова или точную ошибку без секретов. Если чтение доступно, продолжи работу; иначе выбери разрешённую независимую задачу.",note=note,step=4)
  return when(stalls){
   1->Decision("Выполни конкретную незавершённую задачу доступными инструментами. Внеси реальные изменения и проверь результат. Не ограничивайся планами. Не заявляй об отсутствии доступа без фактической попытки вызова инструмента.",note=note,step=4)
   2->Decision("Проведи диагностику причины отсутствия прогресса. Проверь конкретную блокировку и попробуй другой безопасный подход.",note=note+" · диагностика",step=1)
   3->Decision("Если исходная задача заблокирована или требует участия пользователя, зафиксируй блокировку и переключись на независимую полезную задачу в рамках согласованной цели проекта. Сам выбери улучшение, внеси реальные изменения, проверь их тестами и сообщи результат. Не ограничивайся планами и не обходи разрешения.",note=note+" · независимая задача",step=2)
   4->Decision("Фактически используй доступные инструменты разработки. Проверь git status и diff, внеси нужные изменения, запусти тесты и сообщи их фактический результат. Если конкретный инструмент или задача недоступны, используй другой разрешённый инструмент либо реализуй независимое улучшение проекта. Остановись только если безопасных доступных задач не осталось. Не обходи ограничения."+(if(limit==5)" Если безопасных задач действительно нет, укажи конкретную блокировку и заверши ответ отдельной строкой ПРОГРЕСС НЕВОЗМОЖЕН." else ""),note=note+" · инструменты",step=3)
   else->if(stalls==limit-1)Decision("Найди безопасную выполнимую задачу, которую ещё не пытался выполнить. Если таких задач нет, укажи конкретную блокировку и необходимые действия пользователя, заверши ответ отдельной строкой ПРОГРЕСС НЕВОЗМОЖЕН. Не имитируй работу.",note=note+" · последняя попытка",step=3) else if(stalls%2==0)Decision("Используй другой разрешённый инструмент или подход, не повторяй уже испробованные действия. Подтверди результат тестами или артефактом.",note=note+" · альтернативный подход",step=3) else Decision("Выбери другую независимую полезную задачу, не повторяй заблокированные действия. Выполни проверяемое изменение доступными инструментами. Не обходи ограничения.",note=note+" · $stalls/$limit · независимая задача",step=2)
  }
 }
}
