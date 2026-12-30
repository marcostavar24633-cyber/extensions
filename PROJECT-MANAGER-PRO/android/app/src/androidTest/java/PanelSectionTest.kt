package com.projectmanagerpro

import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test

class PanelSectionTest {
 @Test fun independentSectionsPreserveEdits(){
  val instrumentation=InstrumentationRegistry.getInstrumentation()
  instrumentation.runOnMainSync{
   val page=LinearLayout(instrumentation.targetContext).apply{orientation=LinearLayout.VERTICAL}
   val session=PanelSection(page,"Сессия",true){true}
   val logs=PanelSection(page,"Диагностика",false){true}
   val field=EditText(page.context).apply{setText("Продолжай")}
   session.body.addView(field)
   check(session.body.visibility==View.VISIBLE && logs.body.visibility==View.GONE)
   logs.header.performClick()
   check(logs.body.visibility==View.VISIBLE && session.body.visibility==View.VISIBLE)
   session.header.performClick()
   check(session.body.visibility==View.GONE && logs.body.visibility==View.VISIBLE)
   session.header.performClick()
   check(session.body.visibility==View.VISIBLE && field.text.toString()=="Продолжай")
   check(session.header.contentDescription=="Свернуть Сессия")
  }
 }
}
