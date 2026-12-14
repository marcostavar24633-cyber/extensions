package com.projectmanagerpro
class LiteActivity : android.app.Activity() {
 override fun onCreate(savedInstanceState: android.os.Bundle?) {
  super.onCreate(savedInstanceState)
  setContentView(android.widget.TextView(this).apply {
   text = "AutoClick Lite Test\nУстановка прошла успешно.\nДиагностическая версия без автоматизации."
   textSize = 22f
   setPadding(32,64,32,32)
  })
 }
}