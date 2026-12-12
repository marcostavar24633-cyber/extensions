package com.projectmanagerpro
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button

class MainActivity : Activity() {
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState)
  setContentView(Button(this).apply {
   text = "Открыть плавающую панель"
   setOnClickListener {
    if (!Settings.canDrawOverlays(this@MainActivity)) {
     startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
    } else openPanel()
   }
  })
 }
 override fun onResume() { super.onResume(); if (Settings.canDrawOverlays(this)) openPanel() }
 private fun openPanel() { startForegroundService(Intent(this, OverlayService::class.java)); finish() }
}
