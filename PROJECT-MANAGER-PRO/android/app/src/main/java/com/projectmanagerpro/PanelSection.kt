package com.projectmanagerpro

import android.view.View
import android.widget.Button
import android.widget.LinearLayout

/** Fold in place so edits and scrollable children survive tab changes. */
internal class PanelSection(parent:LinearLayout,title:String,opened:Boolean,beforeFold:()->Boolean) {
 val header=Button(parent.context)
 val body=LinearLayout(parent.context).apply{orientation=LinearLayout.VERTICAL}
 init {
  fun display(open:Boolean){
   body.visibility=if(open)View.VISIBLE else View.GONE
   header.text=if(open)"−   $title" else "+   $title"
   header.contentDescription=(if(open)"Свернуть " else "Раскрыть ")+title
   header.isSelected=open
  }
  header.setOnClickListener{
   if(body.visibility==View.VISIBLE && body.hasFocus() && !beforeFold())return@setOnClickListener
   display(body.visibility!=View.VISIBLE)
  }
  display(opened)
  parent.addView(header)
  parent.addView(body)
 }
}
