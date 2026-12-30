package com.projectmanagerpro
import org.junit.Test

class AntiStuckTest {
 private val engine=AntiStuckEngine()
 @Test fun alternating(){
  repeat(9){check(engine.evaluate("ответ ${it%2}",5).command==null)}
  check(engine.evaluate("ответ 1",5).step==1)
 }
 @Test fun escalation(){
  check(engine.evaluate("Ошибка сети",2).command.orEmpty().contains("конкретную незавершённую задачу"))
  for(i in 1..3)check(engine.evaluate("Ошибка сети",2).step==i+1)
  check(engine.evaluate("Ошибка сети",2).stop!=null)
 }
 @Test fun progress(){
  engine.evaluate("Сейчас проверю сборку",2)
  check(engine.evaluate("Попробую ещё раз",2).step==2)
  check(engine.evaluate("Не исправил сборку",2).step==3)
  check(engine.evaluate("Исправил сборку, тесты прошли",2).note.isNotBlank())
  engine.evaluate("Без изменений",2)
  check(engine.evaluate("Нет прогресса",2).step==2)
 }
 @Test fun codeAndConsent(){
  check(engine.evaluate("Код `value?.trim() ?: empty`",2).stop==null)
  for(text in listOf("Удалить?","Введите пароль","Код `a?.b`. Продолжать?","Подтвердите доступ","")){
   check(engine.evaluate(text,2,true,false).stop!=null)
  }
 }
 @Test fun liveCorrections(){
  for(enabled in listOf(true,false)){
   var now=0L
   val sent=mutableListOf<String>()
   val queue=java.util.ArrayDeque<Runnable>()
   var config=SessionEngine.Config("Цель",1,repeatThreshold=2)
   val session=SessionEngine(object:SessionEngine.Adapter{
    override fun attempt(command:String):SessionEngine.Result{
     sent.add(command)
     return SessionEngine.Result.CONFIRMED
    }
    override fun completedResponse()=if(sent.size<3)"Ошибка сети" else "Исправил сеть"
   },{config},{},{now},{task,_->queue.add(task)})
   fun tick(){now+=1000;queue.remove().run()}
   session.start()
   repeat(4){tick()}
   config=config.copy(first="Проверь сеть",antiStuck=enabled)
   tick()
   check(sent.size==3 && sent.last().startsWith("Цель"))
   check(("Проверь сеть" in sent.last())==enabled)
   tick();tick()
   check(sent.size==4 && sent.last()=="Цель")
  }
 }
 @Test fun longerCycles(){
  for(period in 3..5){
   val e=AntiStuckEngine()
   repeat(period*3-1){check(e.evaluate("ответ ${it%period}",3).command==null)}
   check(e.evaluate("ответ ${period-1}",3).note.contains("цикл"))
  }
 }
 @Test fun repositoryAccessClaimRequiresProbe(){
  val e=AntiStuckEngine()
  val d=e.evaluate("Нет доступа к репозиторию",3)
  check(d.command?.contains("фактическим вызовом")==true)
  check(d.step>0)
  check(e.stalls==1)
 }
 @Test fun completedWorkWithFuturePlan(){
  val e=AntiStuckEngine()
  e.evaluate("Нет изменений",3)
  val d=e.evaluate("Исправил обработку очереди. Коммит: abc1234. Далее проверю сборку.",3)
  check(e.stalls==0)
  check(d.command==null)
 }

 @Test fun infinityIgnoresSessionIterationLimit(){
  for(infinity in listOf(false,true)){
   var now=0L
   var sends=0
   val queue=java.util.ArrayDeque<Runnable>()
   var state=SessionEngine.State()
   val session=SessionEngine(object:SessionEngine.Adapter{
    override fun attempt(command:String):SessionEngine.Result{
     sends++
     return SessionEngine.Result.CONFIRMED
    }
    override fun completedResponse()="Нет изменений"
   },{SessionEngine.Config("Цель",1,maxIterations=1,infinity=infinity)},{state=it},{now},{task,_->queue.add(task)})
   session.start()
   repeat(12){if(queue.isNotEmpty()){now+=1000;queue.remove().run()}}
   check(if(infinity) sends>1 && state.running else sends==1 && !state.running)
   session.stop()
   check(!state.running)
  }
 }

 @Test fun permissionReportDoesNotStopVerifiedProgress(){
  val reports=listOf(
   "Изменения внесены без вашего разрешения на публикацию; публикация не выполнялась.",
   "Не выполняю публикацию без разрешения. Исправлен тест."
  )
  for(report in reports){
   val e=AntiStuckEngine()
   val d=e.evaluate(report,3,verifiedChange=true,github=true,infinity=true)
   check(d.stop==null)
   check(d.note.contains("подтверждено изменение файлов"))
  }
 }
 @Test fun actualPermissionRequestStopsEvenWithVerifiedProgress(){
  for(report in listOf("Не могу продолжить без вашего разрешения","Предоставьте доступ","Требуется ваше разрешение","Введите пароль","Need your approval")){
   val d=AntiStuckEngine().evaluate(report,3,autoConfirm=true,verifiedChange=true,github=true,infinity=true)
   check(d.stop!=null)
   check(d.command==null)
  }
 }
}
