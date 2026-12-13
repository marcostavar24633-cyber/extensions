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
}
