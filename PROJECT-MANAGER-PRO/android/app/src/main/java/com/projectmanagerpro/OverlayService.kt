package com.projectmanagerpro

import android.app.*
import android.content.*
import android.graphics.PixelFormat
import android.os.IBinder
import android.provider.Settings
import android.view.*
import android.widget.*

class OverlayService : Service() {
 private lateinit var wm: WindowManager
 private var panel: LinearLayout? = null
 private var engine: SessionEngine? = null
 private var running=false
 private val prefs by lazy { getSharedPreferences("overlay", MODE_PRIVATE) }
 override fun onBind(intent: Intent?): IBinder? = null
 override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
  if (intent?.action == "STOP") { stopSelf(); return START_NOT_STICKY }
  val manager = getSystemService(NotificationManager::class.java)
  manager.createNotificationChannel(NotificationChannel("overlay", "Плавающая панель", NotificationManager.IMPORTANCE_LOW))
  val stop = PendingIntent.getService(this, 1, Intent(this, OverlayService::class.java).setAction("STOP"), PendingIntent.FLAG_IMMUTABLE)
  startForeground(1, Notification.Builder(this,"overlay").setSmallIcon(android.R.drawable.ic_media_pause).setContentTitle("Project Manager Pro").setContentText("Плавающая панель активна").addAction(Notification.Action.Builder(null,"Закрыть",stop).build()).build())
  if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
  if (panel == null) showPanel()
  return START_NOT_STICKY
 }
 private fun dp(value:Int)= (value*resources.displayMetrics.density+0.5f).toInt()
 private fun surface(color:Int,radius:Int=16)=android.graphics.drawable.GradientDrawable().apply{setColor(color);cornerRadius=dp(radius).toFloat()}
 private fun showPanel() {
  wm = getSystemService(WINDOW_SERVICE) as WindowManager
  val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background=surface(0xff172033.toInt(),20); setPadding(dp(8),dp(8),dp(8),dp(8)); elevation=dp(8).toFloat() }
  val params = WindowManager.LayoutParams(-2,-2,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT).apply { gravity=Gravity.TOP or Gravity.LEFT; x=prefs.getInt("x",0); y=prefs.getInt("y",100) }
  val bar = LinearLayout(this)
  val handle = TextView(this).apply { text="⋮⋮"; setTextColor(0xff94a3b8.toInt()); textSize=24f; setPadding(12,8,12,8) }
  val status = Button(this).apply { text="ПУСК"; background=surface(0xffb91c1c.toInt(),14); setTextColor(-1); isAllCaps=false; minHeight=dp(32);  }
  val expand = Button(this).apply { text="▼"; background=surface(0xff334155.toInt(),14); setTextColor(-1); minHeight=dp(32) }
  val diagnostic = TextView(this).apply { text="Проверка службы" }
  val permission = Button(this).apply { text="Разрешить автоматизацию"; setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
  val inspect = Button(this).apply { text="Проверить ChatGPT"; setOnClickListener { diagnostic.text=AutomationAccessibility.instance?.inspectChat()?.reason ?: "Служба не подключена" } }
  bar.addView(handle); bar.addView(status); bar.addView(expand); root.addView(bar)
  val details = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; visibility=View.GONE }
  val scroll=ScrollView(this).apply{isFillViewport=false;visibility=View.GONE;addView(details)}
  details.visibility=View.VISIBLE
  val command=EditText(this).apply { setText(prefs.getString("command","Продолжай разработку")); hint="Команда" }
  val interval=EditText(this).apply { inputType=2; setText(prefs.getInt("interval",10).toString()); hint="Интервал, сек." }
  val target = Spinner(this)
  var selectedPackage:String?=null
  fun refreshTarget(){
   val active=AutomationAccessibility.instance?.detectedPackage()
   selectedPackage=null
   target.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,if(active!=null)listOf("Выберите приложение",if(active=="com.android.chrome")"ChatGPT — Chrome / PWA" else "ChatGPT — приложение")else listOf("Нет поддерживаемого активного окна"))
   target.onItemSelectedListener=object:AdapterView.OnItemSelectedListener{
    override fun onItemSelected(parent:AdapterView<*>?,view:View?,position:Int,id:Long){if(!running)selectedPackage=if(position==1)active else null}
    override fun onNothingSelected(parent:AdapterView<*>?){if(!running)selectedPackage=null}
   }
   diagnostic.text=if(AutomationAccessibility.instance==null)"Служба не подключена" else if(active==null)"Откройте ChatGPT и сверните панель" else "Обнаружено: "+active+"; "+(AutomationAccessibility.instance?.inspectChat()?.reason ?: "")
  }
  details.addView(TextView(this).apply{text="Активное приложение"})
  details.addView(target)
  details.addView(Button(this).apply{text="Привязать активное окно";setOnClickListener{if(!running){refreshTarget();if(target.adapter.count>1){target.setSelection(1);selectedPackage=AutomationAccessibility.instance?.detectedPackage()}}}})
  refreshTarget()
  details.addView(Button(this).apply{
   text="Открыть ChatGPT в Chrome"
   setOnClickListener{
    if(!running){
     val launch=Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://chatgpt.com/")).setPackage("com.android.chrome").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
     try{startActivity(launch)}catch(e:ActivityNotFoundException){diagnostic.text="Chrome не установлен"}
    }
   }
  })
  details.addView(permission); details.addView(inspect); details.addView(diagnostic)
  engine=SessionEngine(object:SessionEngine.Adapter {
   override fun responseBusy():Boolean=AutomationAccessibility.instance?.inspectChat()?.reason=="Ответ генерируется"
   override fun completedResponse():String?=AutomationAccessibility.instance?.completedResponse()
   override fun attempt(command:String):SessionEngine.Result {
    if(selectedPackage==null || AutomationAccessibility.instance?.activeSupportedPackage()!=selectedPackage)return SessionEngine.Result.BLOCKED
    return AutomationAccessibility.instance?.attempt(command) ?: SessionEngine.Result.BLOCKED
   }
  }, { SessionEngine.Config(prefs.getString("command","Продолжай разработку") ?: "",prefs.getInt("interval",10),prefs.getInt("maxIterations",100),prefs.getBoolean("antiStuck",true),prefs.getInt("repeatThreshold",3),prefs.getBoolean("autoConfirm",false)) }, { state ->
   running=state.running
   target.isEnabled=!running
   if(!running)AutomationAccessibility.instance?.resetPending()
   status.text=if(running) "РАБОТАЕТ" else "ПУСК"
   status.background=surface(if(running) 0xff15803d.toInt() else 0xffb91c1c.toInt(),14)
   diagnostic.text="Отправлено: "+state.completed+" "+state.reason+if(state.remainingSeconds>0) " · "+state.remainingSeconds+" с" else ""
   if(!running && state.reason.isNotBlank())Toast.makeText(this,state.reason,Toast.LENGTH_SHORT).show()
  })
  status.setOnClickListener {
   if(running)engine?.stop() else if(AutomationAccessibility.instance==null)Toast.makeText(this,"Разрешите автоматизацию",Toast.LENGTH_SHORT).show() else if(selectedPackage==null)Toast.makeText(this,"Выберите активное приложение",Toast.LENGTH_SHORT).show() else { if(prefs.getBoolean("autoCollapse",true)&&scroll.visibility==View.VISIBLE)expand.performClick();engine?.start() }
  }
  details.addView(command); details.addView(interval)
  val presets=Spinner(this)
  fun loadPresets():List<String>{
   val raw=prefs.getString("presets","[]") ?: "[]"
   return try{val a=org.json.JSONArray(raw);(0 until a.length()).map{a.getString(it)}}catch(e:org.json.JSONException){emptyList()}
  }
  fun refreshPresets(){presets.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,listOf("Выберите команду")+loadPresets());presets.setSelection(0)}
  refreshPresets()
  details.addView(presets)
  val presetBar=LinearLayout(this)
  presetBar.addView(Button(this).apply{text="Сохранить";setOnClickListener{
   val value=command.text.toString().trim()
   if(value.isNotEmpty()&&value.length<=16000){
    val items=(listOf(value)+loadPresets().filter{it!=value}).take(20)
    prefs.edit().putString("presets",org.json.JSONArray(items).toString()).apply();refreshPresets()
   }
  }})
  presetBar.addView(Button(this).apply{text="Применить";setOnClickListener{
   loadPresets().getOrNull(presets.selectedItemPosition-1)?.let{command.setText(it)}
  }})
  presetBar.addView(Button(this).apply{text="Удалить";setOnClickListener{
   val index=presets.selectedItemPosition-1
   val items=loadPresets().filterIndexed{i,_->i!=index}
   prefs.edit().putString("presets",org.json.JSONArray(items).toString()).apply();refreshPresets()
  }})
  details.addView(presetBar)
  val limit=EditText(this).apply { inputType=2; setText(prefs.getInt("maxIterations",100).toString()); hint="Максимум итераций" }
  details.addView(TextView(this).apply{text="Максимум итераций (1–1000)"});details.addView(limit)
  limit.addTextChangedListener(object:android.text.TextWatcher {
   override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
   override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){s?.toString()?.toIntOrNull()?.takeIf{it in 1..1000}?.let{prefs.edit().putInt("maxIterations",it).apply()}}
   override fun afterTextChanged(s:android.text.Editable?){}
  })
  val watcher=object:android.text.TextWatcher {
   override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
   override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){
    prefs.edit().putString("command",command.text.toString()).apply()
    interval.text.toString().toIntOrNull()?.takeIf{it in 1..3600}?.let{prefs.edit().putInt("interval",it).apply()}
   }
   override fun afterTextChanged(s:android.text.Editable?){}
  }
  command.addTextChangedListener(watcher); interval.addTextChangedListener(watcher)
  val size=SeekBar(this).apply {max=60;progress=prefs.getInt("size",100).coerceIn(70,130)-70}
  fun applySize(percent:Int){
   status.textSize=14f*percent/100f
   expand.textSize=14f*percent/100f
   handle.textSize=24f*percent/100f
  }
  applySize(size.progress+70)
  details.addView(TextView(this).apply{text="Размер элементов"});details.addView(size)
  size.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
   override fun onProgressChanged(s:SeekBar?,p:Int,u:Boolean){applySize(p+70);prefs.edit().putInt("size",p+70).apply()}
   override fun onStartTrackingTouch(s:SeekBar?){}
   override fun onStopTrackingTouch(s:SeekBar?){}
  })
  val opacity=SeekBar(this).apply { max=80; progress=prefs.getInt("opacity",100)-20 }
  root.alpha=(opacity.progress+20)/100f
  details.addView(TextView(this).apply { text="Прозрачность" }); details.addView(opacity)
  opacity.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
   override fun onProgressChanged(s:SeekBar?,p:Int,u:Boolean){ root.alpha=(p+20)/100f; prefs.edit().putInt("opacity",p+20).apply() }
   override fun onStartTrackingTouch(s:SeekBar?) {}
   override fun onStopTrackingTouch(s:SeekBar?) {}
  })
  details.addView(Switch(this).apply{text="Антитупик";isChecked=prefs.getBoolean("antiStuck",true);setOnCheckedChangeListener{_,checked->prefs.edit().putBoolean("antiStuck",checked).apply()}})
  details.addView(TextView(this).apply{text="Повторных ответов до вмешательства (2–5)"})
  details.addView(SeekBar(this).apply{max=3;progress=prefs.getInt("repeatThreshold",3).coerceIn(2,5)-2;setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
   override fun onProgressChanged(s:SeekBar?,p:Int,u:Boolean){prefs.edit().putInt("repeatThreshold",p+2).apply()}
   override fun onStartTrackingTouch(s:SeekBar?){}
   override fun onStopTrackingTouch(s:SeekBar?){}
  })})
  details.addView(Switch(this).apply{text="Автоподтверждение продолжения";isChecked=prefs.getBoolean("autoConfirm",false);setOnCheckedChangeListener{_,checked->prefs.edit().putBoolean("autoConfirm",checked).apply()}})
  root.addView(scroll,LinearLayout.LayoutParams(dp(280), (resources.displayMetrics.heightPixels*0.48f).toInt()))
  val autoCollapse=Switch(this).apply{text="Сворачивать при запуске";isChecked=prefs.getBoolean("autoCollapse",true);setOnCheckedChangeListener{_,checked->prefs.edit().putBoolean("autoCollapse",checked).apply()}}
  details.addView(autoCollapse)
  details.addView(Switch(this).apply{text="Привязка к краю";isChecked=prefs.getBoolean("snapEdge",true);setOnCheckedChangeListener{_,checked->prefs.edit().putBoolean("snapEdge",checked).apply()}})
  expand.setOnClickListener {
   val opening=scroll.visibility!=View.VISIBLE
   if(!opening) prefs.edit().putString("command",command.text.toString()).putInt("interval",interval.text.toString().toIntOrNull()?.coerceIn(1,3600)?:10).apply()
   scroll.visibility=if(opening) View.VISIBLE else View.GONE
   expand.text=if(opening) "▲" else "▼"
   params.flags=if(opening) WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
   wm.updateViewLayout(root,params)
  }
  var sx=0f; var sy=0f; var px=0; var py=0
  handle.setOnTouchListener { _,e ->
   when(e.actionMasked){
    MotionEvent.ACTION_DOWN->{sx=e.rawX;sy=e.rawY;px=params.x;py=params.y;true}
    MotionEvent.ACTION_MOVE->{val dm=resources.displayMetrics;params.x=(px+(e.rawX-sx).toInt()).coerceIn(0,(dm.widthPixels-root.width).coerceAtLeast(0));params.y=(py+(e.rawY-sy).toInt()).coerceIn(0,(dm.heightPixels-root.height).coerceAtLeast(0));wm.updateViewLayout(root,params);true}
    MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{val right=(resources.displayMetrics.widthPixels-root.width).coerceAtLeast(0);if(prefs.getBoolean("snapEdge",true)){params.x=if(params.x<right/2)0 else right;wm.updateViewLayout(root,params)};prefs.edit().putInt("x",params.x).putInt("y",params.y).apply();true}
    else->false
   }
  }
  fun style(view:View){
   if(view is TextView){view.setTextColor(0xffe2e8f0.toInt());if(view is EditText){view.setHintTextColor(0xff94a3b8.toInt());view.background=surface(0xff263449.toInt(),10);view.setPadding(dp(12),dp(8),dp(12),dp(8))}else if(view is Button && view !is Switch && view!==status && view!==expand){view.isAllCaps=false;view.background=surface(0xff334155.toInt(),10);view.minHeight=dp(32)}}
   if(view is ViewGroup)for(i in 0 until view.childCount)style(view.getChildAt(i))
  }
  style(details)
  fun darkAdapter(items:List<String>)=object:ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,items){
   override fun getView(position:Int,convertView:View?,parent:ViewGroup):View=super.getView(position,convertView,parent).also{(it as? TextView)?.setTextColor(0xffe2e8f0.toInt())}
   override fun getDropDownView(position:Int,convertView:View?,parent:ViewGroup):View=super.getDropDownView(position,convertView,parent).also{it.setBackgroundColor(0xff263449.toInt());(it as? TextView)?.setTextColor(-1)}
  }
  fun recolor(spinner:Spinner){val old=spinner.adapter ?: return;val index=spinner.selectedItemPosition;spinner.adapter=darkAdapter((0 until old.count).map{old.getItem(it).toString()});if(index>=0)spinner.setSelection(index)}
  recolor(target);recolor(presets)
  wm.addView(root,params);panel=root
 }
 override fun onDestroy(){engine?.stop();engine=null;panel?.let { wm.removeView(it) };panel=null;super.onDestroy()}
}
