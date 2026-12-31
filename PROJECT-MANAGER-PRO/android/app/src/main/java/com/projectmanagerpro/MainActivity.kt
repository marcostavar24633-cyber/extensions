package com.projectmanagerpro

import android.app.Activity
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.widget.*

class MainActivity:Activity(){
 private val prefs by lazy{getSharedPreferences("overlay",MODE_PRIVATE)}
 private val packageUri by lazy{Uri.fromParts("package",packageName,null)}
 private val serviceId by lazy{ComponentName(this,AutomationAccessibility::class.java).flattenToString()}
 private lateinit var status:TextView
 private lateinit var health:TextView
 private lateinit var primary:Button
 private lateinit var infoHint:TextView
 private lateinit var infoButton:Button
 private val realme get()=listOf(Build.BRAND,Build.MANUFACTURER).any{it.lowercase() in setOf("realme","oppo","oneplus")}
 private var fromInfo=false
 private var requested:SetupStep?=null
 private val handler=Handler(Looper.getMainLooper())
 private var polls=0
 private var waiting=false
 private val retry=Runnable{advance(true)}

 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  requested=savedInstanceState?.getString("requested")?.let{SetupStep.valueOf(it)}
  fromInfo=savedInstanceState?.getBoolean("fromInfo") ?: false
  waiting=savedInstanceState?.getBoolean("waiting") ?: false
  fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
  val column=LinearLayout(this).apply{
   orientation=LinearLayout.VERTICAL
   setPadding(dp(20),dp(28),dp(20),dp(30))
   setBackgroundColor(ProTheme.bg)
  }
  fun label(value:String,size:Float=15f)=TextView(this).apply{
   text=value;textSize=size;setTextColor(if(size>=17f)ProTheme.text else ProTheme.muted)
   setPadding(0,dp(8),0,dp(8));column.addView(this)
  }
  fun button(value:String,action:()->Unit)=Button(this).apply{
   text=value;isAllCaps=false;setOnClickListener{action()};ProTheme.button(this);column.addView(this)
  }
  ProTheme.header(column,"AutoClick Pro")
  status=label("",17f)
  label("Панель отображается поверх чата. Служба специальных возможностей читает интерфейс и вводит команды после нажатия «ПУСК». Разрешения подтверждаете вы. После каждого шага вернитесь назад.")
  primary=button("Настроить всё"){
   polls=0
   if(needsInfo(step())){appInfo(true);return@button}
   when(step()){
    SetupStep.OVERLAY->overlayMenu()
    SetupStep.ACCESS,SetupStep.CONNECTING->accessMenu()
    SetupStep.READY->openPanel()
   }
  }
  ProTheme.button(primary,true)
  infoHint=label("Если Android блокирует включение службы, откройте сведения о приложении → ⋮. Проверьте пункт «Разрешить ограниченные настройки». Подтверждайте только для доверенного APK. Если меню отсутствует, вернитесь к разрешениям.")
  infoButton=button("Открыть сведения о приложении · ⋮"){appInfo(step()!=SetupStep.READY)}
  button("Встроенный ChatGPT · тест"){ 
   if(OverlayService.automationRunning || OverlayService.panelAvailable){
    Toast.makeText(this,"Откройте встроенный чат из раздела выбора модели на панели",Toast.LENGTH_LONG).show()
   }else startActivity(Intent(this,BrowserModelActivity::class.java))
  }
  button("Поверх других приложений"){overlayMenu()}
  button("Специальные возможности"){accessMenu()}
  column.addView(Switch(this).apply{
   ProTheme.tint(this)
   text="Показывать панель после перезагрузки и обновления"
   setPadding(0,dp(14),0,dp(14))
   isChecked=prefs.getBoolean("restorePanel",false)
   setOnCheckedChangeListener{_,on->prefs.edit().putBoolean("restorePanel",on).apply()}
  })
  label("Восстанавливается только панель. Для отправки нужно выбрать окно и нажать «ПУСК».")
  button("Резервная копия настроек"){startActivity(Intent(this,SettingsTransferActivity::class.java))}
  label("Работа в фоне",19f)
  health=label("")
  button("Экономия заряда"){launchMenu(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))}
  setContentView(ScrollView(this).apply{setBackgroundColor(ProTheme.bg);addView(column)})
 }
 private fun step()=setupStep(Settings.canDrawOverlays(this),accessEnabled(),AutomationAccessibility.instance!=null)
 private fun launchMenu(vararg choices:Intent){
  for(choice in choices){
   try{startActivity(choice);return}catch(_:RuntimeException){}
  }
  requested=null;fromInfo=false
  Toast.makeText(this,"Откройте настройки Android вручную",Toast.LENGTH_LONG).show()
 }
 private fun needsInfo(actual:SetupStep)=showAppInfoStep(realme,
  prefs.getBoolean("permissionAttempt",false),prefs.getBoolean("infoVisited",false),actual)
 private fun appInfo(resumeSetup:Boolean){
  waiting=false;handler.removeCallbacks(retry)
  fromInfo=resumeSetup
  if(prefs.getBoolean("permissionAttempt",false))prefs.edit().putBoolean("infoVisited",true).apply()
  launchMenu(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,packageUri))
 }
 private fun overlayMenu(){
  prefs.edit().putBoolean("permissionAttempt",true).apply()
  waiting=false;handler.removeCallbacks(retry)
  requested=SetupStep.OVERLAY
  launchMenu(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,packageUri),Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
 }
 private fun accessMenu(){
  waiting=false;handler.removeCallbacks(retry)
  prefs.edit().putBoolean("permissionAttempt",true).apply()
  requested=SetupStep.ACCESS
  val details=Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
   .putExtra(Intent.EXTRA_COMPONENT_NAME,serviceId)
  val list=Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
   .putExtra(":settings:fragment_args_key",serviceId)
  Toast.makeText(this,"Установленные службы → Project Manager Pro — автоматизация",Toast.LENGTH_LONG).show()
  launchMenu(details,list)
 }
 override fun onSaveInstanceState(outState:Bundle){
  outState.putString("requested",requested?.name)
  outState.putBoolean("fromInfo",fromInfo)
  outState.putBoolean("waiting",waiting)
  super.onSaveInstanceState(outState)
 }
 override fun onPause(){handler.removeCallbacks(retry);super.onPause()}
 override fun onResume(){
  super.onResume()
  val actual=step()
  val quick=intent.action==Intent.ACTION_MAIN && requested==null &&
   (actual==SetupStep.READY || actual==SetupStep.CONNECTING)
  val proceed=fromInfo || waiting || quick || continueSetup(requested,actual)
  fromInfo=false
  requested=null
  polls=0
  advance(proceed)
 }
 private fun advance(proceed:Boolean){
  val actual=step()
  waiting=false
  status.text=when(actual){
   SetupStep.OVERLAY->"Шаг 1 из 2 · Разрешите показ поверх окон для Project Manager Pro"
   SetupStep.ACCESS->"Шаг 2 из 2 · Включите «Project Manager Pro — автоматизация» в установленных службах"
   SetupStep.CONNECTING->"Доступ включён · ждём подключения службы"
   SetupStep.READY->"Оба разрешения получены · служба подключена"
  }
  val checkpoint=needsInfo(actual)
  primary.text=when{
   checkpoint->"Открыть сведения о приложении · ⋮"
   actual==SetupStep.READY->"Открыть панель"
   else->"Настроить всё"
  }
  infoHint.visibility=if(actual!=SetupStep.READY && prefs.getBoolean("permissionAttempt",false))android.view.View.VISIBLE else android.view.View.GONE
  infoButton.visibility=if(checkpoint)android.view.View.GONE else android.view.View.VISIBLE
  if(checkpoint)status.text="Realme · проверьте меню ⋮ в сведениях о приложении, затем вернитесь назад"
  val power=getSystemService(PowerManager::class.java)
  val restricted=Build.VERSION.SDK_INT>=28 && getSystemService(ActivityManager::class.java).isBackgroundRestricted
  health.text=buildString{
   append(if(power.isPowerSaveMode)"Включена экономия энергии" else "Экономия энергии выключена")
   append(if(power.isIgnoringBatteryOptimizations(packageName))"\nБез оптимизации батареи" else "\nДействует оптимизация батареи")
   if(restricted)append("\nAndroid ограничивает фоновую работу")
   if(prefs.getBoolean("startupBlocked",false))append("\nСистема отклонила запуск панели")
   if(realme)
    append("\nRealme UI / ColorOS · проверьте автозапуск и фоновую активность в настройках приложения. Android не сообщает состояние этих переключателей.")
  }
  if(!proceed)return
  if(checkpoint){appInfo(true);return}
  when(actual){
   SetupStep.ACCESS->accessMenu()
   SetupStep.READY->openPanel()
   SetupStep.CONNECTING->{
    if(polls++<12){waiting=true;handler.postDelayed(retry,400)}
    else status.text="Служба не подключилась. Проверьте её в специальных возможностях."
   }
   SetupStep.OVERLAY->Unit
  }
 }
 private fun openPanel(){
  if(step()!=SetupStep.READY)return
  if(startPanel("SHOW_PANEL")){
   prefs.edit().putBoolean("startupBlocked",false).apply()
   finish()
  }else status.text="Android отклонил запуск панели. Проверьте ограничения работы в фоне."
 }
}

