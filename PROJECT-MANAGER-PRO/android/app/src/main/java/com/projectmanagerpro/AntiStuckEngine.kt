package com.projectmanagerpro

/** Only the current session holds replies. Notes never contain chat text. */
class AntiStuckEngine {
 data class Decision(val command:String?=null,val stop:String?=null,val note:String="",val step:Int=0,val newCycle:Boolean=false)
 private data class Sample(val text:String,val words:Set<String>,val kind:String)
 private val history=mutableListOf<Sample>()
 private val recentResults=mutableListOf<String>()
 var stalls=0
  private set
 private var lastTurn=0
 private var confirmed=false
 var reason=""
  private set
 private val search=Recovery.Search()
 internal fun recoveryAttempts()=search.recentAttempts()
 val level get()=if(stalls==0)0 else (stalls-1)%5+1
 val cycle get()=(stalls-1).coerceAtLeast(0)/5+1
 fun reset(newSession:Boolean=true){if(newSession)search.clear();reason="";recentResults.clear();history.clear();stalls=0;lastTurn=0;confirmed=false}

 private val intervention=Regex("требуется (подтверждение пользователя|вмешательство пользователя|ваше подтверждение|доступ)|подтвердите|введите (код|пароль)|выберите вариант|предоставьте доступ|разрешите доступ|requires your confirmation|please confirm|permission required|enter (your |the )?(password|code)")
 private val taskBlock=Regex("требуется (вмешательство пользователя|доступ)|нужно (ваше участие|участие пользователя)|без вашего участия|requires user intervention")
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

 fun evaluate(response:String?,threshold:Int,autoConfirm:Boolean=false,enabled:Boolean=true,turn:Int?=null,stallLimit:Int=5,verifiedChange:Boolean=false,github:Boolean=false,infinity:Boolean=false):Decision {
  val limit=stallLimit.coerceIn(1,20)
  if(turn!=null && turn<=lastTurn)return Decision()
  if(turn!=null)lastTurn=turn
  if(response.isNullOrBlank())return Decision(stop="Ответ недоступен для анализа")
  val text=response.lowercase().replace(Regex("""\s+""")," ").trim()
  if(Regex("предоставьте доступ|требуется доступ|дайте доступ|разрешите|нужно получить (ваше )?разрешение|нужен (ваш )?доступ|требуется (ваше )?одобрение|жду (вашего )?(подтверждения|разрешения)|необходимо (ваше )?(разрешение|подтверждение)|подтвердить действие|требуется согласие|нужн[оаы]? (ваше |ваши |ваш )?(разрешение|согласие|подтверждение|доступ)|требуется (ваше )?разрешение|не могу продолжить без (вашего )?разрешения|невозможно продолжить без (вашего )?разрешения|необходимо запросить разрешение|need your (permission|approval)|approval required").containsMatchIn(text))return Decision(stop="Нужно разрешение пользователя")
  if(Regex("не осталось безопасных|больше нет безопасных|нет безопасных (задач|вариантов|способов|действий)|безопасных (доступных )?(задач|вариантов|способов|действий) (больше )?(нет|не осталось)|все безопасные варианты исчерпаны|no safe (options|tasks) (left|remain)").containsMatchIn(text))return Decision(stop="Безопасные варианты исчерпаны")
  if(response.lineSequence().lastOrNull{it.isNotBlank()}?.trim()?.trimEnd('.','!')?.equals("ПРОГРЕСС НЕВОЗМОЖЕН",ignoreCase=true)==true)return Decision(stop="Антитупик · прогресс невозможен")
  if(autoConfirm && text in setOf("продолжить разработку?","продолжать работу?")){
   if(confirmed)return Decision(stop="Повторный запрос подтверждения: нужна проверка")
   confirmed=true
   return Decision(command="Да, продолжай",note="Автоподтверждение продолжения")
  }
  // Only ignore Kotlin safe calls and Elvis operators inside delimited code.
  val prose=Regex("`{3}[\\s\\S]*?`{3}|`[^`\\n]+`").replace(response){
   it.value.replace("?.",".").replace("?:",":")
  }
  val blocked=enabled && taskBlock.containsMatchIn(text) && !protectedRequest.containsMatchIn(text)
  if('?' in prose || (!blocked && intervention.containsMatchIn(text)))return Decision(stop="Нужен ответ пользователя")
  confirmed=false
  if(!enabled){reset(false);return Decision()}
  val current=sample(text.takeLast(32000))
  if(github && search.recentAttempts().lastOrNull()?.outcome=="suggested")search.recordOutcome(verifiedChange && !blocked)
  if(verifiedChange && !blocked){
   history.clear();history.add(current);stalls=0;reason=""
   return Decision(note="GitHub · подтверждено изменение файлов")
  }
  val report=ProgressSignals.read(response)
  if(!github && !blocked && report.reason.isEmpty() && report.evidence.any{it !in recentResults} && !Regex("нет доступа к (репозиторию|github|инструментам)|доступ к (репозиторию|github) отсутствует|repository access unavailable|no access to (github|the repository)").containsMatchIn(text)){
   val recovered=stalls>0
   recentResults.addAll(report.evidence.toList().takeLast(32))
   while(recentResults.size>32)recentResults.removeAt(0)
   history.clear();history.add(current);stalls=0;reason=""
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
  val cause=when {
   blocked->"блокировка задачи"
   accessClaim->"доступ не подтверждён"
   report.reason.isNotEmpty()->report.reason
   github->"GitHub не подтвердил изменение файлов"
   // Shared test counts and build summaries occur in unrelated reports.
   // Only a repeated bare commit identifies the same result on its own.
   report.evidence.any{it.startsWith("commit ")} &&
    Regex("""(?i)(?:commit|коммит)\s+`?[a-f0-9]{7,40}`?[.!]?""").matches(response.trim())->"уже сообщённый коммит"
   repeats(1)->if(current.kind=="ошибка")"повтор ошибки" else "повтор ответа"
   repeats(2)->"цикл из двух ответов"
   (3..5).any{repeats(it)}->"цикл из нескольких ответов"
   infinity->"нет нового результата"
   else->return Decision()
  }
  reason=cause
  stalls++
  if(!infinity && stalls>=limit)return Decision(stop="Антитупик · $limit/$limit · $reason")
  val prefix=when {
   blocked->"Не выполняй заблокированное действие. Выбери независимое полезное улучшение. "
   accessClaim && level==1->"Проверь доступ фактическим вызовом разрешённого инструмента чтения репозитория. "
   else->""
  }
  val guidance=search.guidance(level)
  return Decision(prefix+Recovery.commands[level-1]+" "+guidance,
   note="Антитупик · $reason",step=level,newCycle=level==1 && stalls>1)
 }
}
