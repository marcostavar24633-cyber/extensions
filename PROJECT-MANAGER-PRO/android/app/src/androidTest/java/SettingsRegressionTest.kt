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
   second.settings("overlay").edit().putString("command","Вторая").putBoolean("antiStuck",false).apply()
   second.settings("github_monitor").edit().putString("repository","org/two").apply()
   second.select(original.id)
   val restored=Projects(context)
   check(restored.settings("overlay").getString("command","")=="Первая")
   check(restored.settings("overlay").getInt("interval",0)==8)
   check(!restored.settings("overlay").contains("antiStuck"))
   restored.select(second.id)
   check(Projects(context).settings("github_monitor").getString("repository","")=="org/two")
   check(!Projects(context).settings("overlay").getBoolean("antiStuck",true))
   check(files.none{it.contains("credentials")})
  }finally{files.forEach{app.deleteSharedPreferences(it)}}
 }
}
