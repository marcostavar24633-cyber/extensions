package com.projectmanagerpro

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test

class SettingsRegressionTest {
 @Test fun restoreButtonsWithoutChangingVisibility(){
  val context=InstrumentationRegistry.getInstrumentation().targetContext
  val prefs=context.getSharedPreferences("quick-test",0)
  prefs.edit().clear().apply()
  try{
   val editor=QuickSettings(prefs)
   editor.visible=false
   QuickCommands.presets.indices.forEach{i->
    check(editor.save(i,"Имя $i","Команда $i"))
    check(!editor.save(i,"","Нельзя сохранить"))
   }
   val reopened=QuickSettings(prefs)
   check(!reopened.visible)
   QuickCommands.presets.indices.forEach{i->check(reopened.read(i)==QuickCommands.Entry("Имя $i","Команда $i"))}
   reopened.restore()
   check(!editor.visible)
   QuickCommands.presets.forEachIndexed{i,name->check(editor.read(i)==QuickCommands.Entry(name,name))}
  } finally {prefs.edit().clear().apply()}
 }
 @Test fun projectsSurviveReopenAndSwitch(){
  val app=InstrumentationRegistry.getInstrumentation().targetContext
  val files=mutableSetOf<String>()
  val context=object:android.content.ContextWrapper(app){
   override fun getSharedPreferences(name:String,mode:Int):android.content.SharedPreferences{
    val file="projects-test-"+name
    files.add(file)
    return app.getSharedPreferences(file,mode)
   }
  }
  try{
   context.getSharedPreferences("project_index",0).edit().clear().apply()
   context.getSharedPreferences("overlay",0).edit().putString("command","Первая").putInt("interval",8).apply()
   val original=Projects(context)
   check(original.save("Второй",true))
   val second=Projects(context)
   check(!second.settings("overlay").contains("command"))
   second.settings("overlay").edit().putString("command","Вторая").putBoolean("antiStuck",false)
    .putBoolean("infinity",true).putInt("cycleSeconds",75).putInt("ciWaitSeconds",25).putString("first","Диагностика")
    .also{edit->Recovery.keys.forEach{edit.putString("recovery_$it","Команда $it")}}.apply()
   second.settings("github_monitor").edit().putString("repository","org/two").apply()
   second.select(original.id)
   val restored=Projects(context)
   check(restored.settings("overlay").getString("command","")=="Первая")
   check(restored.settings("overlay").getInt("interval",0)==8)
   check(!restored.settings("overlay").contains("antiStuck"))
   check(!restored.settings("overlay").getBoolean("infinity",false))
   check(restored.settings("overlay").getInt("cycleSeconds",60)==60)
   check(restored.settings("overlay").getInt("ciWaitSeconds",0)==0)
   restored.select(second.id)
   val reopened=Projects(context).settings("overlay")
   check(reopened.getBoolean("infinity",false))
   check(reopened.getInt("cycleSeconds",0)==75)
   check(reopened.getInt("ciWaitSeconds",0)==25)
   check(reopened.getString("first",null)=="Диагностика")
   Recovery.keys.forEach{check(reopened.getString("recovery_$it",null)=="Команда $it")}
   check(Projects(context).settings("github_monitor").getString("repository","")=="org/two")
   check(!Projects(context).settings("overlay").getBoolean("antiStuck",true))
   val before=Projects(context).entries().map{it.first}.toSet()
   val originalPrefs=context.getSharedPreferences("overlay",0)
   originalPrefs.edit().putString("lastPackage","com.android.chrome").putString("secretForTest","not transferable").putInt("size",90).apply()
   val transfer=SettingsTransferStore(context)
   val backup=SettingsTransfer.decode(SettingsTransfer.encode(transfer.snapshot()))
   check(backup.profiles.size==2 && backup.profiles[backup.active].name=="Второй")
   check(backup.panel["size"]==90 && backup.profiles.none{it.values.containsKey("secretForTest")||it.values.containsKey("lastPackage")})
   check(transfer.restore(backup)==2)
   val after=Projects(context)
   check(after.entries().size==4 && after.entries().map{it.first}.containsAll(before))
   check(after.id !in before && after.settings("overlay").getString("command","")=="Вторая")
   check(after.settings("overlay").getBoolean("manualSend",false))
   check(!after.settings("overlay").getBoolean("autoBind",true))
   check(!after.settings("overlay").getBoolean("autoConfirm",true))
   check(!after.settings("overlay").getBoolean("infinity",true))
   check(!after.settings("github_monitor").contains("repository"))
   check(originalPrefs.getString("command","")=="Первая")
   check(originalPrefs.getString("secretForTest","")=="not transferable")
   check(files.none{it.contains("credentials")})
  }finally{files.forEach{app.deleteSharedPreferences(it)}}
 }
}
