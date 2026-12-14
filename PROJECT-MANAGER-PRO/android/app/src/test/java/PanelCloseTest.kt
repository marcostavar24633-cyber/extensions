package com.projectmanagerpro

import org.junit.Test

class PanelCloseTest {
 @Test fun closingDuringPreparationDiscardsQuickQueueAndScheduledRetry(){
  val callbacks=java.util.ArrayDeque<Runnable>()
  var attempts=0
  var state=SessionEngine.State()
  val session=SessionEngine(object:SessionEngine.Adapter{
   override fun attempt(command:String):SessionEngine.Result{
    attempts++
    return SessionEngine.Result.WAIT
   }
  },{SessionEngine.Config("Цель",1,infinity=true)},{state=it},{0L},{task,_->callbacks.add(task)})
  session.start()
  callbacks.remove().run()
  check(session.enqueueQuick("Статус"))
  session.stop()
  check(!state.running && session.quickLabels().isEmpty())
  callbacks.remove().run()
  check(attempts==1 && callbacks.isEmpty())
 }
}
