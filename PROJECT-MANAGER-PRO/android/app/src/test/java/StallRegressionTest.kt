package com.projectmanagerpro
import org.junit.Test
import org.junit.Assert.*

class StallRegressionTest {
 private val replies=listOf("Нет изменений","Новых коммитов нет","Тесты не выполнены","Разработка не выполнена","Никаких правок не внесено")
 @Test fun fiveDistinctReports(){
  val engine=AntiStuckEngine()
  replies.forEachIndexed{i,response->
   val decision=engine.evaluate(response,5,turn=i+1)
   assertEquals(response,i+1,engine.stalls)
   assertEquals(i==4,decision.stop!=null)
   engine.evaluate(response,5,turn=i+1)
   assertEquals(i+1,engine.stalls)
  }
 }
 @Test fun realReportsAndRecovery(){
  val e=AntiStuckEngine()
  for(s in listOf("Нет доступа к репозиторию","Ошибка сети","Сборка заблокирована. CI недоступен"))e.evaluate(s,5)
  assertEquals(3,e.stalls)
  e.evaluate("На последнем коммите прошли все 98 локальных тестов, Windows и Cloud. Android №320 проверяет установку на эмуляторе.",3)
  assertEquals(0,e.stalls)
  e.evaluate("Новых коммитов нет",3)
  e.evaluate("В ветку отправлены два коммита. Прошли 93 локальных теста, включая неподвижную стрелку, повторяющийся ответ и смену сообщения во время проверки.",3)
  assertEquals(0,e.stalls)
  e.evaluate("Нет изменений",3)
  e.evaluate("Добавил тест для ошибки «40/20» со скриншота. Все 94 локальных теста прошли.",3)
  assertEquals(0,e.stalls)
 }
 @Test fun avoidFalseSignals(){
  for(s in listOf("Если нет изменений, проверь ветку","Проверил фразу «новых коммитов нет»","Тесты прошли. На Realme ещё не проверено","Ошибок нет","Пример: `нет изменений`")){
   val e=AntiStuckEngine();e.evaluate(s,3);assertEquals(s,0,e.stalls)
  }
 }
 @Test fun fiveConfirmedTurnsNoPrematureSend(){
  var now=0L
  var state=SessionEngine.State()
  val tasks=java.util.ArrayDeque<Pair<Runnable,Long>>()
  val sent=mutableListOf<String>()
  var answer:String?=null
  val session=SessionEngine(object:SessionEngine.Adapter{
   override fun attempt(command:String):SessionEngine.Result{sent.add(command);return SessionEngine.Result.CONFIRMED}
   override fun completedResponse()=answer
  },{SessionEngine.Config("Продолжай разработку",3,5)},{state=it},{now},{r,d->tasks.add(r to d)})
  fun tick(){val(r,d)=tasks.removeFirst();now+=d;r.run()}
  session.start();tick()
  replies.forEachIndexed{i,reply->
   answer=null;repeat(3){tick()}
   assertEquals(i+1,sent.size);assertEquals(i,state.stalls)
   answer=reply;tick()
   assertEquals(i+1,state.completed);assertEquals(i+1,state.stalls)
   if(i<4){repeat(2){tick()};assertEquals(i+1,sent.size);tick()}
  }
  assertEquals(5,sent.size);assertTrue(sent[1].contains("конкретную незавершённую задачу"))
  assertTrue(sent[2].contains("диагностику"))
  assertTrue(sent[3].contains("независимую"))
  assertTrue(sent[4].contains("инструменты разработки"))
  assertFalse(state.running);assertTrue(state.reason.contains("5/5"));assertTrue(tasks.isEmpty())
 }
 @Test fun previousCommitDoesNotMaskStalls(){
  val e=AntiStuckEngine()
  listOf("Новых коммитов нет. Последний коммит 66170e5","Реальных изменений в коде нет",
   "Тесты не запускались","Изменений: 0","Работа не велась").forEachIndexed{i,response->
   e.evaluate(response,3)
   assertEquals(response,i+1,e.stalls)
  }
 }
 @Test fun newCommitAndDisabledMode(){
  val e=AntiStuckEngine()
  e.evaluate("Тесты не запущены",3)
  e.evaluate("Коммит `66170e5`",3)
  assertEquals(0,e.stalls)
  e.evaluate("Commit 66170e5",3)
  assertEquals(1,e.stalls)
  repeat(6){assertNull(e.evaluate("Нет изменений",3,enabled=false).stop)}
  assertEquals(0,e.stalls)
  assertNotNull(e.evaluate("Предоставьте доступ",3,enabled=false).stop)
 }
 @Test fun quickReplyCannotConsumeCorrectionOrResetCounter(){
  val tasks=java.util.ArrayDeque<Pair<Runnable,Long>>()
  var state=SessionEngine.State()
  val sent=mutableListOf<String>()
  var now=0L
  var reply="Нет изменений"
  val session=SessionEngine(object:SessionEngine.Adapter{
   override fun attempt(command:String):SessionEngine.Result{sent.add(command);return SessionEngine.Result.CONFIRMED}
   override fun completedResponse()=reply
  },{SessionEngine.Config("Продолжай",2,4)},{state=it},{now},{r,d->tasks.add(r to d)})
  fun tick(){val (r,d)=tasks.removeFirst();now+=d;r.run()}
  session.start();repeat(5){tick()}
  assertEquals(2,state.stalls)
  assertTrue(session.enqueueQuick("Статус"))
  val obsolete=tasks.removeFirst()
  val immediate=tasks.removeFirst()
  assertEquals(0L,immediate.second)
  immediate.first.run();obsolete.first.run()
  assertEquals("Статус",sent.last());assertEquals(3,sent.size)
  reply="Исправил сборку";tick()
  assertEquals(2,state.completed);assertEquals(2,state.stalls)
  tick();tick();tick();assertTrue(sent.last().contains("диагностику"))
  tick();assertEquals(0,state.stalls)
  tick();tick();assertEquals("Продолжай",sent.last())
  assertEquals(4,state.completed)
 }
 @Test fun ordinaryRepliesDoNotEscalateOnSharedSummary(){
  val e=AntiStuckEngine()
  listOf("Счётчик не изменяется во время паузы","Кнопка не запускает новую сессию",
   "В очереди две команды","На экране открыт чат","Работает защита черновика").forEach{
   val d=e.evaluate("$it. Все 127 локальных тестов прошли.",3)
   assertNull(d.command);assertNull(d.stop);assertEquals(it,0,e.stalls)
  }
 }
 @Test fun actualOutcomeResetsEvenWithSameRevision(){
  val e=AntiStuckEngine()
  e.evaluate("Коммит d0874e7",3)
  e.evaluate("Тесты не выполнены",3)
  assertEquals(1,e.stalls)
  e.evaluate("Обновил обработчик кнопок в ветке, коммит d0874e7",3)
  assertEquals(0,e.stalls)
  e.evaluate("Кнопка не запускает новую сессию",3)
  assertEquals(0,e.stalls)
 }
 @Test fun chromeAfterSecondStallResumesOriginalGoal(){
  val sent=mutableListOf<String>()
  val pending=java.util.ArrayDeque<Pair<Runnable,Long>>()
  val replies=listOf("Нет изменений","Тесты не выполнены","Исправил обработчик","Сборка прошла","Добавил тест")
  var now=0L
  var state=SessionEngine.State()
  val engine=SessionEngine(object:SessionEngine.Adapter{
   override fun attempt(command:String):SessionEngine.Result{
    val field=Composer(command.replace('\n',' ')+"\n",null,false,true,0,0)
    if(!field.matchesInput(command))return SessionEngine.Result.BLOCKED
    sent.add(command)
    return SessionEngine.Result.CONFIRMED
   }
   override fun completedResponse()=replies[sent.size-1]
  },{SessionEngine.Config("Продолжай",5,5)},{state=it},{now},{r,d->pending.add(r to d)})
  engine.start()
  repeat(100){if(pending.isNotEmpty()){val(r,d)=pending.removeFirst();now+=d;r.run()}}
  assertEquals(5,state.completed)
  assertTrue(sent[2].contains("диагностику"))
  assertEquals(listOf("Продолжай","Продолжай"),sent.takeLast(2))
  assertEquals(0,state.stalls)
 }
 @Test fun virtualizedChromeReplyRequiresDistinctStableAnswer(){
  val gate=ResponseGate()
  gate.begin("Предыдущий ответ",4)
  assertFalse(gate.eligible("Новый ответ",4))
  assertFalse(gate.eligible("Предыдущий ответ",4,true))
  assertFalse(gate.eligible("Новый ответ",2,true))
  assertNull(gate.observe("Новый ответ",false,0,false,4,true))
  assertNull(gate.observe("Новый ответ",false,4999,false,4,true))
  assertEquals("Новый ответ",gate.observe("Новый ответ",false,5000,false,4,true))
  gate.begin(null,4)
  assertFalse(gate.eligible("Новый ответ",4,true))
  gate.begin("Предыдущий ответ",4)
  assertTrue(gate.eligible("Предыдущий ответ",5))
  assertNull(gate.observe("Новый ответ",false,0,false,4,true))
  assertNull(gate.observe("Новый ответ",true,5000,false,4,true))
  assertNull(gate.observe("Новый ответ",false,6000,false,4,true))
 }
 @Test fun gateDiagnosticsExplainRealmeSameCountWithoutLeakingText(){
  val gate=ResponseGate()
  gate.begin(null,3)
  assertTrue(gate.diagnostic("PRIVATE_NEW",3,true,0).contains("нет исходного ответа"))
  gate.begin("PRIVATE_OLD",3)
  assertTrue(gate.diagnostic("PRIVATE_OLD",3,true,0).contains("ответ совпадает"))
  assertNull(gate.observe("PRIVATE_NEW",false,100,false,3,true))
  val report=gate.diagnostic("PRIVATE_NEW",3,true,4100)
  assertTrue(report.contains("стабильность 4000 мс"))
  assertFalse(report.contains("PRIVATE"))
  assertEquals("PRIVATE_NEW",gate.observe("PRIVATE_NEW",false,5100,false,3,true))
 }
 @Test fun diagnosticHistoryIsBoundedAndClearable(){
  val trace=SessionTrace("test")
  trace.begin(0,"Авто")
  repeat(250){trace.record((it+1)*1000L,"Событие "+it)}
  assertEquals(200,trace.report().lines().size)
  assertTrue(trace.report().lines().last().endsWith("Событие 249"))
  repeat(12){trace.begin(300000L+it*1000L,"Режим "+it)}
  assertEquals(10,trace.history().split("\n\n---\n\n").size)
  assertFalse(trace.history().contains("Старт · Режим 0\n"))
  trace.clearHistory()
  trace.clear()
  assertTrue(trace.history().isEmpty())
  assertTrue(trace.report().isEmpty())
 }
 @Test fun tenConsecutiveVirtualizedRepliesRequireFreshStableContent(){
  val gate=ResponseGate()
  var previous="initial"
  repeat(10){i->
   val next="reply "+i
   gate.begin(previous,3)
   assertFalse(gate.eligible(previous,3,true))
   assertNull(gate.observe(next,false,0,false,3,true))
   assertNull(gate.observe(next,false,4999,false,3,true))
   assertEquals(next,gate.observe(next,false,5000,false,3,true))
   previous=next
  }
 }
 @Test fun taskBlockRedirectsWithoutBypassingProtectedActions(){
  val e=AntiStuckEngine()
  repeat(4){
   val d=e.evaluate("Требуется вмешательство пользователя для этой задачи",3)
   assertNull(d.stop)
   assertTrue(d.command.orEmpty().contains("независимое полезное улучшение"))
  }
  assertNotNull(e.evaluate("Требуется вмешательство пользователя",3).stop)
  e.reset()
  for(reply in listOf("Требуется доступ. Введите пароль","Подтвердите действие","Предоставьте доступ?")){
   val d=e.evaluate(reply,3)
   assertNotNull(d.stop)
   assertNull(d.command)
  }
  assertNotNull(e.evaluate("Предоставьте доступ",3,enabled=false).stop)
 }
 @Test fun realmeEvictedTurnFourToThreeRequiresDistinctStableReply(){
  val gate=ResponseGate()
  gate.begin("old",4)
  assertFalse(gate.eligible("new",3,false))
  assertFalse(gate.eligible("old",3,true))
  assertFalse(gate.eligible("new",2,true))
  assertFalse(gate.eligible("new",6,true))
  assertNull(gate.observe("new",false,100,false,3,true))
  assertNull(gate.observe("new",false,5099,false,3,true))
  assertEquals("new",gate.observe("new",false,5100,false,3,true))
  gate.begin(null,4)
  assertFalse(gate.eligible("new",3,true))
 }
 @Test fun thousandVirtualizedTurnsRemainStable(){
  val gate=ResponseGate()
  var previous="initial"
  repeat(1000){i->
   val next="reply $i"
   gate.begin(previous,4)
   val turns=if(i%2==0)3 else 4
   assertNull(gate.observe(previous,false,0,false,turns,true))
   assertNull(gate.observe(next,false,100,false,turns,true))
   assertNull(gate.observe(next,false,5099,false,turns,true))
   assertEquals(next,gate.observe(next,false,5100,false,turns,true))
   previous=next
  }
 }
 @Test fun evictedTurnRequiresFreshStabilityAfterFocusGap(){
  val gate=ResponseGate()
  gate.begin("old",4)
  assertNull(gate.observe("new",false,100,false,3,true))
  gate.interruptObservation()
  assertNull(gate.observe("new",false,10000,false,3,true))
  assertNull(gate.observe("new",false,14999,false,3,true))
  assertEquals("new",gate.observe("new",false,15000,false,3,true))
 }
 @Test fun configurableStallLimit(){
  for(limit in listOf(1,5,10,20)){
   val engine=AntiStuckEngine()
   repeat(limit){i->
    val decision=engine.evaluate("Требуется вмешательство пользователя",3,turn=i+1,stallLimit=limit)
    check((decision.stop!=null)==(i+1==limit))
    check(engine.stalls==i+1)
   }
  }
  val engine=AntiStuckEngine()
  check(engine.evaluate("Введите пароль",3,stallLimit=20).stop!=null)
 }
 @Test fun negativeReportCannotResetStalls(){
  val e=AntiStuckEngine()
  e.evaluate("Нет изменений",3)
  e.evaluate("Исправил сборку, но тесты не выполнены",3)
  assertEquals(2,e.stalls)
  e.evaluate("Коммит abcdef123",3)
  assertEquals(0,e.stalls)
 }
 @Test fun extendedEscalationAndExplicitStop(){
  val e=AntiStuckEngine()
  val decisions=(1..9).map{e.evaluate("Новых коммитов нет",3,turn=it,stallLimit=10)}
  assertTrue(decisions[4].command.orEmpty().contains("независимую"))
  assertTrue(decisions[5].command.orEmpty().contains("другой разрешённый"))
  assertTrue(decisions[8].command.orEmpty().contains("ПРОГРЕСС НЕВОЗМОЖЕН"))
  assertNotNull(e.evaluate("Нет доступа к репозиторию.\nПРОГРЕСС НЕВОЗМОЖЕН",3,turn=10,stallLimit=20).stop)
 }
 @Test fun pendingVerificationDoesNotInvalidateNewCommit(){
  val e=AntiStuckEngine()
  e.evaluate("Нет изменений",3)
  e.evaluate("Коммит abcdef123. Итоговое тестирование ещё не завершено.",3)
  assertEquals(0,e.stalls)
  assertTrue(ProgressSignals.read("Тесты пока не подтверждены.").evidence.isEmpty())
  assertEquals("нет прогресса",ProgressSignals.read("Тесты не выполнены.").reason)
 }
 @Test fun defaultEscalationIncludesFinalMarker(){
  val e=AntiStuckEngine()
  val d=(1..4).map{e.evaluate("Новых коммитов нет",3,turn=it)}
  assertTrue(d.last().command.orEmpty().contains("ПРОГРЕСС НЕВОЗМОЖЕН"))
 }
 @Test fun repeatedAccessClaimsEscalate(){
  val e=AntiStuckEngine()
  val first=e.evaluate("Нет доступа к GitHub",3,turn=1)
  val second=e.evaluate("Нет доступа к GitHub",3,turn=2)
  assertTrue(first.command.orEmpty().contains("фактическим вызовом"))
  assertTrue(second.command.orEmpty().contains("диагностику"))
  assertEquals(2,e.stalls)
 }
}
