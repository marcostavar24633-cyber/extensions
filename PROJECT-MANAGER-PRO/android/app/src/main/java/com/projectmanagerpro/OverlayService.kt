package com.projectmanagerpro

import android.app.*
import android.content.*
import android.graphics.PixelFormat
import android.os.IBinder
import android.provider.Settings
import android.view.*
import android.widget.*

class OverlayService : Service() {
 companion object {
  internal val panelTrace=PanelLifecycleTrace()
  @Volatile var automationRunning=false
   private set
  @Volatile var panelAvailable=false
   private set
  @Volatile internal var panelServiceActive=false
   private set
 }
 private var tileToggle:(()->Unit)?=null
 private var cancelDeferredModel:(()->Unit)?=null
 private fun refreshTile(){
  android.service.quicksettings.TileService.requestListeningState(this,ComponentName(this,AutoClickTile::class.java))
 }
 private lateinit var wm: WindowManager
 private var panel: LinearLayout? = null
 private var engine: SessionEngine? = null
 private var githubMonitor:GitHubMonitor?=null
 private var running=false
 private var explicitStop=false
 private val followHandler=android.os.Handler(android.os.Looper.getMainLooper())
 private var followTick:Runnable?=null
 private fun stopIdleFollower(){
  followTick?.let{followHandler.removeCallbacks(it)}
  followTick=null
 }

 private fun closePanelService(){
  explicitStop=true
  panelServiceActive=false
  AutomationAccessibility.accessibilityLease.clear()
  panelTrace.record("explicit close")
  cancelDeferredModel?.invoke()
  stopSelf()
 }
 private val global by lazy { getSharedPreferences("overlay", MODE_PRIVATE) }
 override fun onBind(intent: Intent?): IBinder? = null
 override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
  if (intent?.action == "STOP") { closePanelService(); return START_NOT_STICKY }
  if(panel?.isAttachedToWindow==false)panelAvailable=false
  if(intent?.action=="TILE_START" || intent?.action=="TILE_STOP"){
   val desired=intent.action=="TILE_START"
   if(panelAvailable && running!=desired)tileToggle?.invoke()
   if(panelAvailable){refreshTile();return START_STICKY}
   // Recreate a missing panel without replaying a tile start request.
  }
  val manager = getSystemService(NotificationManager::class.java)
  manager.createNotificationChannel(NotificationChannel("overlay", "Плавающая панель", NotificationManager.IMPORTANCE_LOW))
  val stop = PendingIntent.getService(this, 1, Intent(this, OverlayService::class.java).setAction("STOP"), PendingIntent.FLAG_IMMUTABLE)
  val show=PendingIntent.getForegroundService(this,2,Intent(this,OverlayService::class.java).setAction("RESTORE_PANEL"),PendingIntent.FLAG_IMMUTABLE)
  startForeground(1, Notification.Builder(this,"overlay").setSmallIcon(android.R.drawable.ic_media_pause).setContentTitle("AutoClick Pro").setContentText("Плавающая панель активна").setContentIntent(show).addAction(Notification.Action.Builder(null,"Восстановить панель",show).build()).addAction(Notification.Action.Builder(null,"Закрыть",stop).build()).build())
  if (!Settings.canDrawOverlays(this)) { closePanelService(); return START_NOT_STICKY }
  if(intent?.action=="PROJECT_REFRESH" && panel!=null)reloadProject()
  // Only an explicit launch from our activity/non-exported service notification may rebuild a stale
  // window. Background focus changes never override platform visibility.
  if(panel!=null && (intent?.action=="RESTORE_PANEL" ||
    intent?.action=="SHOW_PANEL" && panel?.let{it.parent==null || it.isAttachedToWindow && it.windowVisibility!=View.VISIBLE}==true)){
   panelTrace.record("explicit panel recovery")
   reloadProject("Восстановление панели")
  }
  if (panel == null){
   explicitStop=false
   if(intent!=null)AutomationAccessibility.accessibilityLease.clear()
   panelTrace.record(if(intent==null)"sticky start" else "explicit start")
   showPanel()
   panelServiceActive=true
   if(panelAvailable)AutomationAccessibility.instance?.panelStarted(intent==null)
  }
  // Restore a saved idle selection only after a sticky restart in the same process;
  // never resume sending, or override Android overlay visibility.
  return START_STICKY
 }
 private fun dp(value:Int)= (value*resources.displayMetrics.density+0.5f).toInt()
 private fun buttonSurface(color:Int,radius:Int=10)=ProTheme.ripple(color,dp(radius))
 private fun surface(color:Int,radius:Int=16)=ProTheme.box(color,dp(radius),ProTheme.line)
 private fun reloadProject(reason:String="Смена проекта"){
  AutomationAccessibility.accessibilityLease.clear()
  cancelDeferredModel?.invoke()
  cancelDeferredModel=null
  stopIdleFollower()
  engine?.stop(reason)
  githubMonitor?.close()
  val old=panel
  panel=null;panelAvailable=false
  old?.takeIf{it.parent!=null}?.let{wm.removeViewImmediate(it)}
  showPanel()
 }
 private fun showPanel() {
  val projects=Projects(this)
  val prefs=projects.settings("overlay")
  wm = getSystemService(WINDOW_SERVICE) as WindowManager
  val contentWidth=PanelViewport.contentWidth(resources.displayMetrics.widthPixels,dp(312),dp(22))
  var attachedOnce=false
  var unexpectedlyDetached=false
  val recovery=PanelWindowRecovery()
  val root = object:LinearLayout(this){
   override fun onAttachedToWindow(){super.onAttachedToWindow();attachedOnce=true;panelTrace.record("attached")}
   override fun onDetachedFromWindow(){
    panelTrace.record("detached")
    if(panel===this){unexpectedlyDetached=true;panelAvailable=false;refreshTile()}
    super.onDetachedFromWindow()
   }
   override fun onWindowVisibilityChanged(visibility:Int){
    super.onWindowVisibilityChanged(visibility)
    panelTrace.record(when(visibility){View.VISIBLE->"window visible";View.INVISIBLE->"window invisible";else->"window gone"})
   }
  }.apply { orientation = LinearLayout.VERTICAL; background=surface(ProTheme.panel,20); setPadding(dp(4),dp(4),dp(4),dp(4)); elevation=dp(8).toFloat() }
  val params = WindowManager.LayoutParams(-2,-2,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,PixelFormat.TRANSLUCENT).apply { gravity=Gravity.TOP or Gravity.LEFT; x=global.getInt("x",0); y=global.getInt("y",100) }
  val bar = LinearLayout(this)
  val handle=TextView(this).also(ProTheme::mark)
  val status = Button(this).apply { text="ПУСК"; background=buttonSurface(ProTheme.red,10); setTextColor(ProTheme.ink);typeface=android.graphics.Typeface.DEFAULT_BOLD; isAllCaps=false; minHeight=dp(36); minimumHeight=dp(36); minWidth=0; minimumWidth=0; setPadding(dp(12),0,dp(12),0); stateListAnimator=null }
  val expand = Button(this).apply { text="▼"; background=buttonSurface(ProTheme.raised,14); setTextColor(-1); minHeight=dp(36); minimumHeight=dp(36); minWidth=0; minimumWidth=0; setPadding(dp(10),0,dp(10),0); stateListAnimator=null }
  val diagnostic = TextView(this).apply {
   text="Проверка службы";maxLines=6;ellipsize=android.text.TextUtils.TruncateAt.END
   setOnClickListener{maxLines=if(maxLines==6)Int.MAX_VALUE else 6}
   contentDescription="Диагностика · нажмите для полного отчёта"
  }
  val githubStatus=TextView(this).apply{text="GitHub · мониторинг выключен";setTextColor(ProTheme.muted)}
  githubMonitor?.close()
  val githubPrefs=projects.settings("github_monitor")
  val githubCredentials=GitHubCredentialStore(applicationContext)
  val progressReader=GitHubProgressReader()
  githubMonitor=GitHubMonitor({progressReader.read(githubPrefs.getString("repository","").orEmpty(),githubPrefs.getString("branch","").orEmpty(),githubCredentials.read())}){result,snapshot->
   val changedFiles=engine?.observeGitHub(snapshot)==true
   githubStatus.text="GitHub · "+when(result){
    VerifiedProgress.Result.BASELINE->"исходное состояние получено"
    VerifiedProgress.Result.UNCHANGED->"без изменений"
    VerifiedProgress.Result.REVISION_CHANGED->if(changedFiles)"новый коммит с изменениями файлов" else "изменилась ревизия"
    VerifiedProgress.Result.CI_CHANGED->"состояние CI изменилось"
    VerifiedProgress.Result.UNAVAILABLE->"данные недоступны"
   }+if(snapshot!=null) " · "+safeCheck(snapshot).substringAfter("SHA ") else ""
  }
  val permission = Button(this).apply { text="Настроить всё · разрешения"
   setOnClickListener {
    cancelDeferredModel?.invoke()
    if(running)engine?.stop("Открыты настройки")
    startActivity(Intent(this@OverlayService,MainActivity::class.java).setAction("SETUP").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    closePanelService()
   } }
  val inspect = Button(this).apply { text="Проверить ChatGPT"; setOnClickListener { diagnostic.text=AutomationAccessibility.instance?.inspectChat()?.reason ?: "Служба не подключена" } }
  handle.contentDescription="Переместить плашку"; handle.visibility=View.VISIBLE; bar.gravity=Gravity.CENTER_VERTICAL
  bar.addView(handle,dp(36),dp(36))
  bar.addView(status,LinearLayout.LayoutParams(-2,-2).apply{setMargins(dp(5),0,dp(5),0)})
  root.addView(bar,LinearLayout.LayoutParams(-1,-2))
  val installedVersion=runCatching{packageManager.getPackageInfo(packageName,0).versionName}.getOrNull()?.takeIf{it.isNotBlank()} ?: "неизвестна"
  bar.addView(TextView(this).apply{
   maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END
   text="v"+installedVersion
   contentDescription="Установленная версия "+installedVersion
   textSize=10f
   gravity=Gravity.END
   setTextColor(ProTheme.muted)
   setPadding(dp(4),0,dp(4),dp(2))
  },LinearLayout.LayoutParams(-2,-2,1f).apply{marginEnd=dp(6)})
  bar.addView(expand)
  val closePanel=Button(this).apply{
   text="×";textSize=24f;gravity=Gravity.CENTER;includeFontPadding=false
   contentDescription="Остановить автоматизацию и закрыть панель"
   tooltipText="Закрыть панель"
   setTextColor(ProTheme.red);backgroundTintList=null
   background=buttonSurface(ProTheme.raised,12)
   setPadding(0,0,0,0);stateListAnimator=null
  }
  bar.addView(closePanel,LinearLayout.LayoutParams(dp(48),dp(48)).apply{marginStart=dp(6)})
  val stallLine=TextView(this).apply{
   visibility=View.GONE;textSize=14f;setTextColor(ProTheme.amber)
  }
  val queueLine=TextView(this).apply{visibility=View.GONE;textSize=11f;setTextColor(-1);maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END;setPadding(dp(4),dp(2),dp(4),dp(2))}
  var completed=0
  var stopNotice=""
  fun showQueue(){
   val labels=engine?.quickLabels().orEmpty()
   val next=if(labels.isEmpty())stopNotice else "Очередь (${labels.size}) · "+labels.joinToString(" → ")
   if(queueLine.text.toString()!=next)queueLine.text=next
   queueLine.setTextColor(if(labels.isEmpty())0xffcbd5e1.toInt() else 0xff93c5fd.toInt())
   queueLine.visibility=if(queueLine.text.isEmpty())View.GONE else View.VISIBLE
  }
  var editing=false
  val accountLauncher=AccountLauncher(this)
  val accountMail=AccountMailStore(this)
  val accountCalibration=AccountCalibrationStore(this)
  fun accountSurface(selected:Boolean=false)=android.graphics.drawable.RippleDrawable(
   android.content.res.ColorStateList.valueOf(0x33e8bd72),
   ProTheme.box(if(selected)ProTheme.amber else ProTheme.raised,dp(10),if(selected)null else ProTheme.line),
   ProTheme.box(-1,dp(10)))
  fun styleAccountButton(button:Button,selected:Boolean=false){
   button.backgroundTintList=null;button.stateListAnimator=null
   button.background=accountSurface(selected)
   button.setTextColor(if(selected)ProTheme.ink else ProTheme.amber)
   button.minHeight=dp(48);button.minimumHeight=dp(48)
   button.minWidth=0;button.minimumWidth=0;button.isAllCaps=false
   button.textSize=12f;button.setPadding(dp(4),0,dp(4),0)
  }
  val accountHeader=Button(this).apply{
   text="Аккаунты ▾";isAllCaps=false;minHeight=dp(48);minimumHeight=dp(48)
   styleAccountButton(this)
  }
  val accountRow=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}
  val accountStatus=TextView(this).apply{setTextColor(ProTheme.muted);textSize=11f}
  val slotButtons=mutableMapOf<AccountSwitchPolicy.Slot,Button>()
  var accountMessage="Открытие приложений вручную"
  var accountEvent=AccountSwitchDiagnostics.Event.IDLE
  var requestedSlot:AccountSwitchPolicy.Slot?=null
  fun renderAccounts(){
   val active=AutomationAccessibility.instance?.observedBrowserPackage()
   slotButtons.forEach{(slot,button)->
    val observed=AccountSwitchPolicy.observed(slot,accountLauncher.pwa,active)
    if(button.isSelected!=observed){
     button.isSelected=observed
     styleAccountButton(button,observed)
    }
   }
   val observed=requestedSlot?.let{AccountSwitchPolicy.observed(it,accountLauncher.pwa,active)}==true
   val next=if(observed)"Приложение открыто · аккаунт не проверяется" else accountMessage
   if(accountStatus.text.toString()!=next)accountStatus.text=next
  }
  fun displayAccounts(){
   val open=accountLauncher.expanded
   accountHeader.text=if(open)"Аккаунты ▲" else "Аккаунты ▼"
   accountRow.visibility=if(open)View.VISIBLE else View.GONE
   accountStatus.visibility=accountRow.visibility
  }
  accountHeader.setOnClickListener{accountLauncher.expanded=!accountLauncher.expanded;displayAccounts()}
  fun choosePwa(anchor:View){
   val entries=runCatching{accountLauncher.candidates()}.getOrElse{
    accountEvent=AccountSwitchDiagnostics.Event.PWA_QUERY_FAILED
    accountMessage="Не удалось проверить PWA · повторите выбор вручную"
    requestedSlot=null;renderAccounts();return
   }
   if(entries.isEmpty()){
    accountEvent=AccountSwitchDiagnostics.Event.PWA_MISSING
    accountMessage="Нет доступного WebAPK · установите PWA отдельного браузера"
    requestedSlot=null;renderAccounts();return
   }
   val menu=PopupMenu(this,anchor)
   entries.forEachIndexed{i,p->menu.menu.add(0,i+1,i,p.second+" · "+p.first)}
   menu.setOnMenuItemClickListener{item->
    val selected=entries.getOrNull(item.itemId-1) ?: return@setOnMenuItemClickListener false
    if(accountLauncher.pwa!=selected.first && !accountCalibration.clear(AccountSwitchPolicy.Slot.PWA)){
     accountMessage="Не удалось сбросить старый профиль PWA";renderAccounts();return@setOnMenuItemClickListener false
    }
    accountLauncher.pwa=selected.first
    accountEvent=AccountSwitchDiagnostics.Event.PWA_SELECTED
    requestedSlot=null;accountMessage="PWA выбрана · нажмите кнопку для открытия";renderAccounts();true
   }
   menu.show()
  }
  fun openAccount(slot:AccountSwitchPolicy.Slot,anchor:View){
   if(editing){accountEvent=AccountSwitchDiagnostics.Event.EDITING;accountMessage="Завершите редактирование";requestedSlot=null;renderAccounts();return}
   if(slot==AccountSwitchPolicy.Slot.PWA && accountLauncher.pwa==null){choosePwa(anchor);return}
   val service=AutomationAccessibility.instance
   val inFlight=service?.browserSwitchInFlight()==true
   cancelDeferredModel?.invoke()
   engine?.stop("Смена приложения · сессия остановлена")
   AutomationAccessibility.manualBindingRequired=true
   AutomationAccessibility.accessibilityLease.clear()
   service?.cancelForBrowserSwitch()
   requestedSlot=null
   if(inFlight){
    accountEvent=AccountSwitchDiagnostics.Event.BLOCKED_IN_FLIGHT
    accountMessage="Проверьте предыдущую отправку или жест, затем нажмите снова"
   }else if(accountLauncher.launch(slot)){
    requestedSlot=slot
    accountEvent=AccountSwitchDiagnostics.Event.LAUNCH_REQUESTED
    accountMessage="Открытие запрошено · подтвердите приложение и чат"
   }else{
    accountEvent=AccountSwitchDiagnostics.Event.LAUNCH_REFUSED
    accountMessage="Приложение недоступно · проверьте установку"
   }
   renderAccounts()
  }
  val accountSlots=listOf(AccountSwitchPolicy.Slot.PWA to "1 PWA",AccountSwitchPolicy.Slot.CHROME to "2 Chrome",AccountSwitchPolicy.Slot.FIREFOX to "3 Firefox")
  for((slot,label) in accountSlots){
   val button=Button(this).apply{
    text=label;isAllCaps=false;minHeight=dp(48);minimumHeight=dp(48);minWidth=0;minimumWidth=0
    textSize=12f;setPadding(dp(2),0,dp(2),0);contentDescription="Открыть "+label
    styleAccountButton(this)
    setOnClickListener{openAccount(slot,this)}
    if(slot==AccountSwitchPolicy.Slot.PWA)setOnLongClickListener{choosePwa(this);true}
   }
   slotButtons[slot]=button
   accountRow.addView(button,LinearLayout.LayoutParams(0,dp(48),1f))
  }
  val gmailButton=Button(this).apply{
   text="Gmail";contentDescription="Почта аккаунтов";styleAccountButton(this)
   setOnClickListener{
    if(editing){Toast.makeText(this@OverlayService,"Завершите редактирование",Toast.LENGTH_SHORT).show();return@setOnClickListener}
    val service=AutomationAccessibility.instance
    val inFlight=service?.browserSwitchInFlight()==true
    val foreground=runCatching{service?.observedBrowserPackage()}.getOrNull()
    val slot=AccountSwitchPolicy.Slot.values().firstOrNull{AccountSwitchPolicy.observed(it,accountLauncher.pwa,foreground)}
    cancelDeferredModel?.invoke()
    engine?.stop("Открытие почты · сессия остановлена")
    AutomationAccessibility.manualBindingRequired=true
    AutomationAccessibility.accessibilityLease.clear()
    service?.cancelForBrowserSwitch()
    requestedSlot=null
    if(inFlight){
     accountEvent=AccountSwitchDiagnostics.Event.BLOCKED_IN_FLIGHT
     accountMessage="Проверьте предыдущую отправку или жест, затем нажмите снова"
     renderAccounts()
     Toast.makeText(this@OverlayService,accountMessage,Toast.LENGTH_LONG).show()
     return@setOnClickListener
    }
    try{
     startActivity(Intent(this@OverlayService,AccountMailActivity::class.java)
      .putExtra(AccountMailActivity.EXTRA_SLOT,slot?.name)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
     accountMessage="Почта · требуется ручная привязка чата"
    }catch(_:RuntimeException){accountMessage="Не удалось открыть настройки почты"}
    renderAccounts()
   }
  }
  root.addView(LinearLayout(this).apply{
   orientation=LinearLayout.HORIZONTAL
   addView(accountHeader,LinearLayout.LayoutParams(0,dp(48),2f))
   addView(gmailButton,LinearLayout.LayoutParams(0,dp(48),1f))
  },LinearLayout.LayoutParams(contentWidth,-2))
  root.addView(accountRow,LinearLayout.LayoutParams(contentWidth,-2))
  root.addView(accountStatus,LinearLayout.LayoutParams(contentWidth,-2))
  displayAccounts();renderAccounts()
  var keepPanelUnfocused=global.getBoolean("keepPanelUnfocused",false)
  val shortcuts=QuickSettings(prefs)
  val quickBar=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;visibility=if(shortcuts.visible)View.VISIBLE else View.GONE}
  val quickButtons=QuickCommands.presets.indices.map{index->
   Button(this).apply{
    text=shortcuts.read(index).label;contentDescription=text;isAllCaps=false;textSize=10f;maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END;stateListAnimator=null;minWidth=0;minimumWidth=0;minHeight=dp(32)
    setPadding(dp(3),0,dp(3),0);setTextColor(ProTheme.text);background=buttonSurface(ProTheme.raised,8)
    setOnClickListener{
     cancelDeferredModel?.invoke()
     val service=AutomationAccessibility.instance
     val issue=when{
      editing->"Сначала завершите редактирование"
      service==null->"Разрешите автоматизацию"
      !running && !service.ensureBoundForAction(prefs.getBoolean("autoBind",true))->"Откройте однозначное окно ChatGPT"
      service.bound==null->"Откройте ChatGPT и привяжите окно"
      !running && !service.bindingActive()->"Вернитесь в привязанный чат"
      else->null
     }
     if(issue!=null){
      if(!running){stopNotice="Подтверждено: $completed · $issue";showQueue()}
      Toast.makeText(this@OverlayService,issue,Toast.LENGTH_LONG).show()
      return@setOnClickListener
     }
     val command=shortcuts.read(index)
     val accepted=engine?.enqueueQuick(command.payload,command.label)==true
     if(accepted){
      animate().cancel();scaleX=0.94f;scaleY=0.94f
      animate().scaleX(1f).scaleY(1f).setDuration(140).start()
      performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
     }
     showQueue()
     Toast.makeText(this@OverlayService,if(accepted)"В очереди: "+command.label else "Команда уже добавлена или очередь заполнена",Toast.LENGTH_SHORT).show()
    }
    quickBar.addView(this,LinearLayout.LayoutParams(0,dp(36),1f).apply{setMargins(dp(2),dp(2),dp(2),dp(2))})
   }
  }
  root.addView(quickBar,LinearLayout.LayoutParams(contentWidth,-2))
  root.addView(stallLine)
  root.addView(queueLine,LinearLayout.LayoutParams(contentWidth,-2))
  val details = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; visibility=View.GONE }
  val scroll=object:ScrollView(this){
   override fun onMeasure(widthMeasureSpec:Int,heightMeasureSpec:Int){
    val cap=PanelViewport.detailsHeight(resources.displayMetrics.heightPixels)
    val existing=View.MeasureSpec.getSize(heightMeasureSpec)
    val limit=if(View.MeasureSpec.getMode(heightMeasureSpec)==View.MeasureSpec.UNSPECIFIED)cap else minOf(cap,existing)
    super.onMeasure(widthMeasureSpec,View.MeasureSpec.makeMeasureSpec(limit,View.MeasureSpec.AT_MOST))
   }
  }.apply{isFillViewport=false;visibility=View.GONE;addView(details)}
  details.visibility=View.VISIBLE
  val tabs=LinearLayout(this).apply{visibility=View.GONE}
  root.addView(tabs,LinearLayout.LayoutParams(contentWidth,-2))
  fun column()=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
  val pages=List(4){column().also{details.addView(it)}}
  val headers=mutableSetOf<Button>()
  var beforeFold:()->Boolean={true}
  fun section(page:Int,title:String,opened:Boolean=false):LinearLayout {
   val section=PanelSection(pages[page],title,opened){beforeFold()}
   headers.add(section.header)
   return section.body
  }
  val summary=TextView(this)
  pages[0].addView(summary)
  val session=section(0,"Сессия",true)
  val favorites=section(0,"Избранное")
  val quickSettings=section(0,"Быстрые команды")
  val permissions=section(0,"Окно и разрешения")
  val logs=section(3,"Журнал и диагностика",true)
  val rules=section(1,"Ожидание и антитупик",true)
  val corrections=section(1,"Корректировка команд")
  val history=section(3,"Решения сессии")
  val appearance=section(2,"Размер и прозрачность",true)
  val behavior=section(2,"Поведение панели")
  val autoModelLine=TextView(this).apply{text="MODEL_NEXT: —";visibility=View.GONE}
  val scrollToggle=Switch(this).apply{
   text="Прокрутка";contentDescription="Автопрокрутка после 5 секунд простоя"
   isChecked=global.getBoolean("nativeAutoScroll",true)
   setOnCheckedChangeListener{_,enabled->
    global.edit().putBoolean("nativeAutoScroll",enabled).apply()
    AutomationAccessibility.instance?.configureNativeScroll(enabled)
   }
  }
  val modelToggle=Switch(this).apply{
   text="MODEL_NEXT";contentDescription="Автоопределение рекомендуемой модели"
   isChecked=global.getBoolean("nativeAutoModel",true)
   setOnCheckedChangeListener{_,enabled->
    global.edit().putBoolean("nativeAutoModel",enabled).apply()
    autoModelLine.visibility=if(enabled)View.VISIBLE else View.GONE
    autoModelLine.text="MODEL_NEXT: —"
   }
  }
  val autoRow=LinearLayout(this).apply{
   orientation=LinearLayout.HORIZONTAL
   addView(scrollToggle,LinearLayout.LayoutParams(0,-2,1f))
   addView(modelToggle,LinearLayout.LayoutParams(0,-2,1f))
  }
  pages[0].addView(autoRow,1)
  pages[0].addView(autoModelLine,2)
  autoModelLine.visibility=if(modelToggle.isChecked)View.VISIBLE else View.GONE

  val scrollIntervalLabel=TextView(this).apply{setTextColor(-1);textSize=12f}
  val currentScrollMs=NativeScrollCadence.clamp(global.getInt("nativeScrollIntervalMs",NativeScrollCadence.DEFAULT_MS))
  scrollIntervalLabel.text="Интервал прокрутки · ${currentScrollMs / 1000.0} с"
  behavior.addView(scrollIntervalLabel)
  behavior.addView(SeekBar(this).apply{
   max=NativeScrollCadence.MAX_PROGRESS
   progress=NativeScrollCadence.progress(currentScrollMs)
   contentDescription="Интервал автопрокрутки: 1–10 секунд"
   setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
    override fun onProgressChanged(bar:SeekBar?,value:Int,fromUser:Boolean){
     val ms=NativeScrollCadence.fromProgress(value)
     scrollIntervalLabel.text="Интервал прокрутки · ${ms / 1000.0} с"
     if(fromUser){
      global.edit().putInt("nativeScrollIntervalMs",ms).apply()
      AutomationAccessibility.instance?.configureNativeScrollInterval(ms)
     }
    }
    override fun onStartTrackingTouch(bar:SeekBar?){}
    override fun onStopTrackingTouch(bar:SeekBar?){}
   })
  })

  quickSettings.addView(android.widget.Switch(this).apply{
   text="Быстрые команды на плашке";setTextColor(-1);isChecked=shortcuts.visible
   setOnCheckedChangeListener{_,checked->shortcuts.visible=checked;quickBar.visibility=if(checked)View.VISIBLE else View.GONE}
  })
  val quickResetFields=mutableListOf<Pair<EditText,EditText>>()
  val resetQuick=Button(this).apply{
   text="Сбросить быстрые команды"
   setOnClickListener{
    shortcuts.restore()
    QuickCommands.presets.forEachIndexed{index,label->quickButtons[index].text=label;quickButtons[index].contentDescription=label;quickResetFields.getOrNull(index)?.let{(name,payload)->name.setText(label);payload.setText(label)}}
   }
  }
  val command=EditText(this).apply { setText(prefs.getString("command","Продолжай разработку")); hint="Команда" }
  val interval=EditText(this).apply { inputType=2; setText(prefs.getInt("interval",10).toString()); hint="Интервал, сек." }
  fun darkAdapter(items:List<String>)=object:ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,items){
   override fun getView(position:Int,convertView:View?,parent:ViewGroup):View=super.getView(position,convertView,parent).also{(it as? TextView)?.setTextColor(ProTheme.text)}
   override fun getDropDownView(position:Int,convertView:View?,parent:ViewGroup):View=super.getDropDownView(position,convertView,parent).also{it.setBackgroundColor(ProTheme.raised);(it as? TextView)?.setTextColor(-1)}
  }
  val target=Button(this)
  var candidate:Target?=null
  fun refreshTarget(){
   val service=AutomationAccessibility.instance
   candidate=service?.discover()
   target.text=when{
    service?.bound!=null->service.bindingStatus()+" · "+service.bound
    candidate==null->"Повторить поиск окна"
    else->"Привязать · "+candidate
   }
   diagnostic.text=(service?.report() ?: "Служба не подключена")+"\nАккаунты: "+accountStatus.text+" · PWA настроена="+(accountLauncher.pwa!=null)
  }
  target.setOnClickListener {
   val selected=candidate
   val service=AutomationAccessibility.instance
   if(!running && service!=null){
    if(service.bound!=null)service.ensureBoundForAction(false)
    else if(selected!=null && service.bind(selected))prefs.edit().putString("lastPackage",selected.pkg).apply()
   }
   refreshTarget()
  }
  inspect.setOnClickListener{refreshTarget()}
  permissions.addView(TextView(this).apply{text="Последнее приложение: "+prefs.getString("lastPackage","—")})
  session.addView(target)
  session.addView(Button(this).apply{
   text="Отвязать окно"
   setOnClickListener{
    cancelDeferredModel?.invoke()
    if(running)engine?.stop("Окно отвязано")
    AutomationAccessibility.instance?.unbind()
    refreshTarget()
   }
  })
  val modelStatus=TextView(this).apply{text="Модель: остановите сессию и выберите нужный уровень"}
  val modelSection=section(0,"Выбор модели ChatGPT")
  modelSection.addView(modelStatus)
  modelSection.addView(Button(this).apply{
   text="Встроенный ChatGPT · тест"
   setOnClickListener{
    if(running || editing){modelStatus.text="Остановите сессию и завершите редактирование";return@setOnClickListener}
    if(AutomationAccessibility.instance?.preparingSend==true || AutomationAccessibility.instance?.awaitingDelivery==true){
     modelStatus.text="Дождитесь завершения отправки";return@setOnClickListener
    }
    cancelDeferredModel?.invoke()
    // Close the old controller explicitly. Never restore or replay its session.
    closePanelService()
    startActivity(Intent(this@OverlayService,BrowserModelActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
   }
  })
  fun cancelModel(){
   if(AutomationAccessibility.instance?.cancelModelSelection()==true)modelStatus.text="Выбор отменён · проверьте текущую модель"
  }
  cancelDeferredModel={cancelModel()}
  val delayedModel=Switch(this).apply{
   text="Ручное открытие меню · ожидание 7 с"
   isChecked=global.getBoolean("delayModelSelection",false)
   setOnCheckedChangeListener{_,checked->
    cancelModel()
    global.edit().putBoolean("delayModelSelection",checked).apply()
   }
  }
  modelSection.addView(delayedModel)
  modelSection.addView(Button(this).apply{
   text="Отменить выбор модели"
   setOnClickListener{cancelModel()}
  })
  SolLevel.values().forEach{level->
   modelSection.addView(Button(this).apply{
    text="6.2 Sol "+level.title
    setOnClickListener {
     if(running || editing){modelStatus.text="Остановите сессию и завершите редактирование";return@setOnClickListener}
     val service=AutomationAccessibility.instance
     if(service==null){modelStatus.text="Служба не подключена";return@setOnClickListener}
     if(!service.ensureBoundForAction(prefs.getBoolean("autoBind",true))){
      modelStatus.text="Вернитесь в привязанный чат или выберите окно вручную"
      refreshTarget()
      return@setOnClickListener
     }
     refreshTarget()
     // Hidden windows do not cancel the service operation. If the panel still
     // reports visible bounds, conservatively exclude them from the drag path.
     fun panelBox():ModelBounds? {
      if(!root.isAttachedToWindow || !root.isShown || root.width<=0 || root.height<=0)return null
      val location=IntArray(2)
      root.getLocationOnScreen(location)
      return ModelBounds(location[0],location[1],location[0]+root.width,location[1]+root.height)
     }
     fun result(message:String){
      if(root.isAttachedToWindow){
       modelStatus.text=message
       Toast.makeText(this@OverlayService,message,Toast.LENGTH_LONG).show()
      }
     }
     val bound=service.bound
     service.selectSolLevel(level,::result,openMenu=!delayedModel.isChecked,panelBounds=::panelBox,
      requestAllowed={DeferredModelPolicy.permits(panelAvailable && panel===root,running,editing,
       AutomationAccessibility.instance===service,service.bound==bound,service.discover()==bound)})
    }
   })
  }
  refreshTarget()
  permissions.addView(Button(this).apply{
   text="Открыть ChatGPT в Chrome"
   setOnClickListener{
    if(!running){
     val launch=Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://chatgpt.com/")).setPackage("com.android.chrome").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
     try{startActivity(launch)}catch(e:ActivityNotFoundException){diagnostic.text="Chrome не установлен"}
    }
   }
  })
  permissions.addView(TextView(this).apply{text="Установленная версия: "+installedVersion})
  permissions.addView(permission); permissions.addView(inspect)
  val trace=SessionTrace(installedVersion)
  val logTitle=TextView(this).apply{text=trace.title()}
  val preview=TextView(this).apply{textSize=11f;maxLines=3;ellipsize=android.text.TextUtils.TruncateAt.END;setTextIsSelectable(true)}
  var journalEnabled=prefs.getBoolean("journalEnabled",true)
  logs.addView(Switch(this).apply{
   text="Запись журнала";isChecked=journalEnabled
   setOnCheckedChangeListener{_,enabled->journalEnabled=enabled;prefs.edit().putBoolean("journalEnabled",enabled).apply()}
  })
  logs.addView(logTitle)
  fun copyReport(label:String,value:String){
   val copied=runCatching{
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label,value))
   }.isSuccess
   val message=if(copied)"Скопировано" else "Не удалось скопировать · старый буфер может сохраниться"
   val header=value.lineSequence().firstOrNull().orEmpty().take(180)
   logTitle.text=message+" · "+header
   Toast.makeText(this,message+" · "+header,Toast.LENGTH_LONG).show()
  }
  // Deliberately separate account diagnostics: no legacy text/URLs/identifiers, no gestures or network.
  val accountDiagTitle=TextView(this).apply{text="Аккаунты · диагностика";textSize=13f}
  val accountDiagSummary=TextView(this).apply{text="Не проверено";textSize=12f}
  fun accountSnapshot():AccountSwitchDiagnostics {
   val service=AutomationAccessibility.instance
   val foreground=runCatching{service?.observedBrowserPackage()}.getOrNull()
   val observed=AccountSwitchPolicy.Slot.values().firstOrNull{AccountSwitchPolicy.observed(it,accountLauncher.pwa,foreground)}
   val binding=if(service==null)null else runCatching{service.bindingActive()}.getOrNull()
   val gesture=if(service==null)null else runCatching{service.browserSwitchInFlight()}.getOrNull()
   return AccountSwitchDiagnostics(
    accountLauncher.availability(AccountSwitchPolicy.Slot.PWA),
    accountLauncher.availability(AccountSwitchPolicy.Slot.CHROME),
    accountLauncher.availability(AccountSwitchPolicy.Slot.FIREFOX),
    observed,service!=null,Settings.canDrawOverlays(this),binding,gesture,running,
    AutomationAccessibility.manualBindingRequired,accountEvent)
  }
  fun inspectAccounts():AccountSwitchDiagnostics{
   val snapshot=accountSnapshot()
   accountDiagSummary.text=snapshot.summary()+"\n"+accountMail.statusReport()+"\n"+accountCalibration.report(accountLauncher.pwa)
   return snapshot
  }
  val accountCheck=Button(this).apply{text="Проверить всё";contentDescription="Проверить все функции переключения аккаунтов без действий";setOnClickListener{inspectAccounts()}}
  val accountProblems=Button(this).apply{text="Проблемы";contentDescription="Копировать проблемы переключения аккаунтов";setOnClickListener{copyReport("UNIQUE ACCOUNT SWITCH",inspectAccounts().problems()+"\n"+accountMail.problems())}}
  val accountFull=Button(this).apply{text="Полный отчёт";contentDescription="Копировать полный обезличенный отчёт переключения аккаунтов";setOnClickListener{copyReport("UNIQUE ACCOUNT SWITCH", "AutoClick Pro "+installedVersion+"\n"+inspectAccounts().report()+"\n"+accountMail.statusReport()+"\n"+accountMail.problems()+"\nСнимки калибровки (не разрешения)\n"+accountCalibration.report(accountLauncher.pwa))}}
  logs.addView(accountDiagTitle)
  logs.addView(accountCheck)
  logs.addView(accountDiagSummary)
  logs.addView(LinearLayout(this).apply{
   orientation=LinearLayout.HORIZONTAL
   addView(accountProblems,LinearLayout.LayoutParams(0,dp(48),1f))
   addView(accountFull,LinearLayout.LayoutParams(0,dp(48),1f))
  })
  val calibrationTitle=TextView(this).apply{text="Калибровка браузеров";textSize=13f}
  val calibrationSummary=TextView(this).apply{text=accountCalibration.report(accountLauncher.pwa);textSize=12f}
  val calibrationButton=Button(this).apply{
   text="Снять профиль"
   contentDescription="Снять диагностический профиль активного браузера без нажатий и отправки"
   setOnClickListener{
    val service=AutomationAccessibility.instance
    val foreground=runCatching{service?.observedBrowserPackage()}.getOrNull()
    val slot=AccountSwitchPolicy.Slot.values().firstOrNull{AccountSwitchPolicy.observed(it,accountLauncher.pwa,foreground)}
    if(slot==null || service==null){
     calibrationSummary.text="Откройте нужный браузер · "+accountCalibration.report(accountLauncher.pwa)
     return@setOnClickListener
    }
    val observed=runCatching{service.calibrateAccount(slot,accountLauncher.pwa)}
     .getOrElse{AccountCalibration.rejected(AccountCalibration.Result.TREE_UNAVAILABLE)}
    val expected=AccountSwitchPolicy.target(slot,accountLauncher.pwa)
    val saved=observed.recordable() && expected!=null && accountCalibration.save(slot,expected,observed)
    val status=if(saved)"Снимок сохранён" else if(observed.recordable())"Сохранение не удалось" else "Снимок не изменён"
    calibrationSummary.text=status+" · "+slot.name+": "+observed.report()+"\n"+accountCalibration.report(accountLauncher.pwa)
   }
  }
  val calibrationClear=Button(this).apply{
   text="Сбросить снимки"
   contentDescription="Сбросить все три диагностических снимка калибровки"
   setOnClickListener{
    val results=AccountSwitchPolicy.Slot.values().map{accountCalibration.clear(it)}
    calibrationSummary.text=(if(results.all{it})"Снимки сброшены" else "Не все снимки сброшены")+"\n"+accountCalibration.report(accountLauncher.pwa)
   }
  }
  val calibrationCopy=Button(this).apply{text="Копировать снимки";setOnClickListener{
   copyReport("UNIQUE ACCOUNT SWITCH · снимки",accountCalibration.report(accountLauncher.pwa))
  }}
  logs.addView(calibrationTitle);logs.addView(calibrationSummary);logs.addView(calibrationCopy)
  logs.addView(calibrationButton);logs.addView(calibrationClear)
  logs.addView(Button(this).apply{
   text="Скопировать журнал сессии"
   setOnClickListener{copyReport("AutoClick Pro",trace.export())}
  })
  logs.addView(Button(this).apply{
   text="Скопировать расширенную диагностику"
   setOnClickListener{
    val structure=runCatching{AutomationAccessibility.instance?.report()}.getOrNull().orEmpty()
    copyReport("AutoClick Pro diagnostics",trace.export()+"\n\nОкно при копировании\n"+structure)
   }
  })
  logs.addView(Button(this).apply{
   text="Скопировать историю сеансов (до 10)"
   setOnClickListener{copyReport("AutoClick Pro history",trace.title()+" · история\n"+trace.history().ifBlank{"Нет предыдущих сеансов"})}
  })
  logs.addView(Button(this).apply{
   text="Проверить распознавание без отправки"
   setOnClickListener{
    val service=AutomationAccessibility.instance
    val result=when{
     running->"Сначала остановите сеанс"
     service==null->"Служба отключена"
     !service.bindingActive()->"Сначала привяжите текущее окно"
     else->service.inspectReplyOnly()
    }
    diagnostic.text=result
    Toast.makeText(this@OverlayService,result,Toast.LENGTH_LONG).show()
   }
  })
  logs.addView(Button(this).apply{
   text="Читать последний ответ (Chrome)"
   setOnClickListener{
    val service=AutomationAccessibility.instance
    if(running||service==null||!service.bindingActive()){
     diagnostic.text="Остановите сеанс и привяжите окно Chrome"
    }else{
     diagnostic.text="Проверяем ответ без отправки…"
     service.readLatestChromeReply{result->
      diagnostic.text=result
      Toast.makeText(this@OverlayService,result,Toast.LENGTH_LONG).show()
     }
    }
   }
  })
  logs.addView(preview)
  logs.addView(Switch(this).apply{
   text="Записывать текст проблемных узлов (до выключения)"
   isChecked=AutomationAccessibility.instance?.capturePromptEvidence ?: true
   setOnCheckedChangeListener{_,enabled->
    AutomationAccessibility.instance?.capturePromptEvidence=enabled
    if(enabled)Toast.makeText(this@OverlayService,"Текст хранится в памяти. Проверьте его перед передачей.",Toast.LENGTH_LONG).show()
   }
  })
  logs.addView(Button(this).apply{
   text="Скопировать текст проблемных узлов"
   setOnClickListener{
    val evidence=AutomationAccessibility.instance?.diagnosticEvidence().orEmpty()
    val header=trace.title()+" · проблемные узлы"
    copyReport("AutoClick Pro private evidence",header+"\n"+evidence.ifBlank{"Нет записанных узлов в текущей диагностике"})
   }
  })
  logs.addView(Button(this).apply{
   text="Очистить журнал и диагностику"
   setOnClickListener{
    trace.clear()
    trace.clearHistory()
    AutomationAccessibility.instance?.clearDiagnosticHistory()
    diagnostic.text=""
    preview.text=""
    logTitle.text=trace.title()+" · очищено"
    Toast.makeText(this@OverlayService,"Журнал и снимки очищены",Toast.LENGTH_SHORT).show()
   }
  })
  logs.addView(Button(this).apply{
   text="Скопировать диагностику JSON"
   setOnClickListener{
    val report=org.json.JSONObject()
    report.put("schema",1)
    report.put("version",runCatching{packageManager.getPackageInfo(packageName,0).versionName}.getOrNull().orEmpty())
    report.put("session",trace.export())
    report.put("structure",runCatching{AutomationAccessibility.instance?.report()}.getOrNull().orEmpty())
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("AutoClick Pro JSON",report.toString(2)))
    Toast.makeText(this@OverlayService,"JSON скопирован без текста узлов",Toast.LENGTH_SHORT).show()
   }
  })
  logs.addView(diagnostic)
  logs.addView(githubStatus)
  var sessionLimit=prefs.getInt("maxIterations",1000)
  val decisions=TextView(this).apply{text="Решений пока нет"}
  val events=mutableListOf<String>()
  var restorePanel=false
  var manualNotice=false
  val manualSend=RadioButton(this).apply{id=View.generateViewId();text="Вручную"}
  val automatic=RadioButton(this).apply{id=View.generateViewId();text="Авто"}
  val shortcut=RadioButton(this).apply{
   id=View.generateViewId();text="Ctrl+Enter"
   if(android.os.Build.VERSION.SDK_INT<33)visibility=View.GONE
  }
  fun mode()=when{manualSend.isChecked->"Вручную";shortcut.isChecked->"Ctrl+Enter";else->"Авто"}
  val modes=RadioGroup(this).apply{
   orientation=LinearLayout.HORIZONTAL
   for(option in listOf(automatic,shortcut,manualSend)){
    option.textSize=12f;option.minWidth=0;option.setPadding(0,0,0,0)
    addView(option,RadioGroup.LayoutParams(0,dp(44),if(option==automatic)0.8f else 1.15f))
   }
   check(when{
    prefs.getBoolean("manualSend",false)->manualSend.id
    android.os.Build.VERSION.SDK_INT>=33 && prefs.getBoolean("shortcut",false)->shortcut.id
    else->automatic.id
   })
   setOnCheckedChangeListener{_,id->
    prefs.edit().putBoolean("manualSend",id==manualSend.id).putBoolean("shortcut",id==shortcut.id).apply()
    summary.text="Отправка · "+mode()
   }
  }
  session.addView(modes)
  summary.text="Отправка · "+mode()
  engine=SessionEngine(object:SessionEngine.Adapter {
   override fun refreshFiles(done:()->Unit){githubMonitor?.refreshAfterReply(done) ?: done()}
   override fun editing()=editing
   override fun recoverableIntervalProblem(reason:String)=reason=="Ответ временно недоступен"
   override fun intervalProblem():String? {
    val service=AutomationAccessibility.instance ?: return "Служба отключена"
    return service.intervalProblem()
   }
   override fun progress()=AutomationAccessibility.instance?.progress
   private var transient=false
   override fun transientFocus()=transient
   override fun interruptObservation(){AutomationAccessibility.instance?.interruptObservation()}
   override fun problem():String? {
    transient=false
    val service=AutomationAccessibility.instance ?: return "Служба отключена"
    val state=service.inspectChat()
    transient=state.transientFocus
    return state.reason.takeUnless{state.ready || it=="Ответ генерируется"}
   }
   override fun completedResponse():String?=AutomationAccessibility.instance?.completedResponse(prefs.getBoolean("strict",false))?.also{response->
    if(modelToggle.isChecked){
     val target=terminalDirective(listOf(response)).target
     autoModelLine.text="MODEL_NEXT: "+(target ?: "нет")
    }
   }
   override fun attempt(command:String):SessionEngine.Result {
    if(!panelAvailable || !root.isAttachedToWindow)return SessionEngine.Result.BLOCKED
    if(AutomationAccessibility.instance?.bound==null)return SessionEngine.Result.BLOCKED
    val service=AutomationAccessibility.instance ?: return SessionEngine.Result.BLOCKED
    if(service.preparingSend && scroll.visibility==View.VISIBLE){
     restorePanel=true
     expand.performClick()
     return SessionEngine.Result.WAIT
    }
    val location=IntArray(2)
    root.getLocationOnScreen(location)
    val panelBox=TapBounds(location[0],location[1],location[0]+root.width,location[1]+root.height)
    val result=service.attempt(command,manualSend.isChecked,shortcut.isChecked,panelBox)
    if(service.awaitingDelivery && manualSend.isChecked && !manualNotice){
     manualNotice=true
     Toast.makeText(this@OverlayService,"Нажмите стрелку отправки в чате",Toast.LENGTH_LONG).show()
    }
    return result
   }
  }, { SessionEngine.Config(prefs.getString("command","Продолжай разработку") ?: "",prefs.getInt("interval",10),sessionLimit,prefs.getBoolean("antiStuck",true),prefs.getInt("repeatThreshold",3),prefs.getBoolean("autoConfirm",false),prefs.getString("first","").orEmpty(),prefs.getString("second","").orEmpty(),prefs.getInt("sendPollMs",1000),prefs.getInt("quickPollMs",1000),prefs.getInt("stallLimit",5),
    infinity=prefs.getBoolean("infinity",false),cycleSeconds=prefs.getInt("cycleSeconds",60),
    github=githubPrefs.getBoolean("enabled",false),
    commands=Recovery.keys.map{prefs.getString("recovery_$it","").orEmpty()},ciWaitSeconds=prefs.getInt("ciWaitSeconds",0)) }, { state ->
   val now=android.os.SystemClock.elapsedRealtime()
   if(!running && state.running){
    autoModelLine.text="MODEL_NEXT: —"
    AutomationAccessibility.instance?.clearDiagnosticHistory()
    trace.begin(now,mode())
    logTitle.text=trace.title()
   }
   if(journalEnabled && completed<state.completed)trace.record(now,"Подтверждена отправка №"+state.completed)
   if(!running && state.running){events.clear();decisions.text="Решений пока нет"}
   if(state.reason.startsWith("Антитупик") || state.reason.startsWith("Новый результат") || state.reason.startsWith("Автоподтверждение") || state.reason=="Нужен ответ пользователя"){
    val event="№${state.completed} · ${state.reason}"
    if(events.lastOrNull()!=event){
     events.add(event)
     if(events.size>5)events.removeAt(0)
     decisions.text=events.asReversed().joinToString("\n")
    }
   }
   if(journalEnabled)trace.record(now,state.reason)
   val latest=trace.report().lines().takeLast(3).joinToString("\n")
   if(preview.text.toString()!=latest)preview.text=latest
   val changed=running!=state.running
   running=state.running;completed=state.completed
   stallLine.text="Тупик ${state.level}/5 · цикл ${state.cycle} · ${state.stallReason}"
   stallLine.visibility=if(state.stalls>0)View.VISIBLE else View.GONE
   automationRunning=running
   if(changed){
    refreshTile()
    if(running && githubPrefs.getBoolean("enabled",false)){githubStatus.text="GitHub · проверка…";githubMonitor?.start()}
    else{githubMonitor?.stop();githubStatus.text="GitHub · мониторинг выключен"}
   }
   stopNotice=if(!running && state.reason.isNotBlank() &&
    state.reason !in setOf("Остановлено","Завершено","Быстрые команды выполнены","Проверка обновления","Открыты настройки"))
    "Подтверждено: $completed · "+state.reason else ""
   showQueue()
   target.isEnabled=!running
   manualSend.isEnabled=!running;automatic.isEnabled=!running;shortcut.isEnabled=!running
   val service=AutomationAccessibility.instance
   if(!running || (service?.preparingSend!=true && service?.awaitingDelivery!=true)){
    manualNotice=false
    if(restorePanel && root.isAttachedToWindow && scroll.visibility!=View.VISIBLE)expand.performClick()
    restorePanel=false
   }
   if(!running)runCatching{AutomationAccessibility.instance?.clearSession()}.onFailure{trace.record(now,"Ошибка очистки сессии: "+it.javaClass.simpleName)}
   val mainActive=engine?.mainRunning()==true
   val nextStatus=if(mainActive) "СТОП" else if(running) "ОЧЕРЕДЬ" else "ПУСК"
   // Keep the drawable alive between polls so an active ripple is not interrupted.
   if(status.text.toString()!=nextStatus){
    status.text=nextStatus
    status.background=buttonSurface(if(mainActive) ProTheme.green else ProTheme.red,10)
   }
   summary.text=mode()+" · Подтверждено: "+state.completed+" "+state.reason+if(state.remainingSeconds>0) " · "+state.remainingSeconds+" с" else ""
   if(running)diagnostic.text="Окно · "+(service?.bound ?: "—")
   if(!running && root.isAttachedToWindow)diagnostic.text=runCatching{service?.report()}.getOrNull() ?: "Служба отключена"
   if(!running && state.reason.isNotBlank())Toast.makeText(this,state.reason,Toast.LENGTH_SHORT).show()
  })
  status.setOnClickListener {
   cancelDeferredModel?.invoke()
   if(running)engine?.stop() else if(AutomationAccessibility.instance==null)Toast.makeText(this,"Разрешите автоматизацию",Toast.LENGTH_SHORT).show() else if(AutomationAccessibility.instance?.ensureBoundForAction(prefs.getBoolean("autoBind",true))!=true)Toast.makeText(this,"Откройте однозначное окно ChatGPT",Toast.LENGTH_LONG).show() else if(AutomationAccessibility.instance?.bound==null || AutomationAccessibility.instance?.discover()!=AutomationAccessibility.instance?.bound)Toast.makeText(this,"Выберите активное приложение",Toast.LENGTH_SHORT).show() else { Toast.makeText(this,"Отправка · "+mode(),Toast.LENGTH_SHORT).show();sessionLimit=prefs.getInt("maxIterations",1000); if(global.getBoolean("autoCollapse",true)&&scroll.visibility==View.VISIBLE)expand.performClick();engine?.start() }
  }
  tileToggle={status.performClick()}
  session.addView(command)
  command.maxLines=3
  command.contentDescription="Основная команда"
  val presets=Spinner(this)
  fun loadPresets():List<String>{
   val raw=prefs.getString("presets","[]") ?: "[]"
   return try{val a=org.json.JSONArray(raw);(0 until a.length()).map{a.getString(it)}}catch(e:org.json.JSONException){emptyList()}
  }
  fun refreshPresets(){presets.adapter=darkAdapter(listOf("Выберите команду")+loadPresets());presets.setSelection(0)}
  refreshPresets()
  favorites.addView(presets)
  val presetBar=LinearLayout(this)
  presetBar.addView(Button(this).apply{text="Сохранить";setOnClickListener{
   val value=command.text.toString().trim()
   if(value.isNotEmpty()&&value.length<=16000){
    val items=(listOf(value)+loadPresets().filter{it!=value}).take(20)
    prefs.edit().putString("presets",org.json.JSONArray(items).toString()).apply();refreshPresets()
   }
  }})
  presetBar.addView(Button(this).apply{text="Применить";setOnClickListener{
   loadPresets().getOrNull(presets.selectedItemPosition-1)?.let{command.setText(it);prefs.edit().putString("command",it).apply()}
  }})
  presetBar.addView(Button(this).apply{text="Удалить";setOnClickListener{
   val index=presets.selectedItemPosition-1
   val items=loadPresets().filterIndexed{i,_->i!=index}
   prefs.edit().putString("presets",org.json.JSONArray(items).toString()).apply();refreshPresets()
  }})
  for(i in 0 until presetBar.childCount){
   presetBar.getChildAt(i).layoutParams=LinearLayout.LayoutParams(0,-2,1f).apply{setMargins(dp(2),0,dp(2),0)}
  }
  favorites.addView(presetBar)
  val limit=EditText(this).apply { inputType=2; setText(prefs.getInt("maxIterations",1000).toString()); hint="Максимум итераций" }
  val numbers=LinearLayout(this)
  fun numericField(title:String,field:EditText){
   val group=column()
   group.addView(TextView(this).apply{text=title;textSize=12f})
   field.contentDescription=title
   group.addView(field)
   numbers.addView(group,LinearLayout.LayoutParams(0,-2,1f).apply{setMargins(dp(2),0,dp(2),0)})
  }
  numericField("Интервал, с · 1–3600",interval)
  numericField("Ещё итераций · 1–1000",limit)
  session.addView(numbers)
  val pollLabel=TextView(this).apply{text="Проверка отправки · "+prefs.getInt("sendPollMs",1000).coerceIn(250,2000)+" мс"}
  session.addView(pollLabel)
  session.addView(SeekBar(this).apply{
   max=7;progress=prefs.getInt("sendPollMs",1000).coerceIn(250,2000)/250-1
   setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
    override fun onProgressChanged(s:SeekBar?,p:Int,u:Boolean){val ms=(p+1)*250;pollLabel.text="Проверка отправки · $ms мс";prefs.edit().putInt("sendPollMs",ms).apply()}
    override fun onStartTrackingTouch(s:SeekBar?){}
    override fun onStopTrackingTouch(s:SeekBar?){}
   })
  })
  session.addView(TextView(this).apply{text="Рекомендуется 1000 мс. При сбоях увеличьте интервал.";textSize=11f})
  val quickPollLabel=TextView(this).apply{text="Проверка быстрых команд · "+prefs.getInt("quickPollMs",1000).coerceIn(250,2000)+" мс"}
  quickSettings.addView(quickPollLabel)
  quickSettings.addView(SeekBar(this).apply{
   max=7;progress=prefs.getInt("quickPollMs",1000).coerceIn(250,2000)/250-1
   setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
    override fun onProgressChanged(s:SeekBar?,p:Int,u:Boolean){val ms=(p+1)*250;quickPollLabel.text="Проверка быстрых команд · $ms мс";prefs.edit().putInt("quickPollMs",ms).apply()}
    override fun onStartTrackingTouch(s:SeekBar?){}
    override fun onStopTrackingTouch(s:SeekBar?){}
   })
  })
  val apply=Button(this).apply{text="Применить изменения"}
  session.addView(apply)
  fun focusPanel(on:Boolean):Boolean{
   if(on && keepPanelUnfocused){
    Toast.makeText(this,"Для редактирования отключите режим без захвата фокуса во вкладке «Вид»",Toast.LENGTH_SHORT).show()
    return false
   }
   if(on)cancelDeferredModel?.invoke()
   editing=on
   if(!on){
    root.findFocus()?.let{focused->
     getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(focused.windowToken,0)
     focused.clearFocus()
    }
   }
   params.flags=if(on) WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
   wm.updateViewLayout(root,params)
   return true
  }
  var editorOpen=false
  val quickEditor=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;visibility=View.GONE}
  quickSettings.addView(Button(this).apply{text="Редактировать быстрые команды";setOnClickListener{editorOpen=!editorOpen;quickEditor.visibility=if(editorOpen)View.VISIBLE else View.GONE;if(!editorOpen)focusPanel(false)}})
  quickSettings.addView(quickEditor)
  QuickCommands.presets.forEachIndexed{index,label->
   val name=EditText(this).apply{hint="Название кнопки";setText(shortcuts.read(index).label);isSingleLine=true}
   val payload=EditText(this).apply{hint="Отправляемая команда";setText(shortcuts.read(index).payload)}
   quickResetFields.add(name to payload)
   for(field in listOf(name,payload)){
    field.setOnTouchListener{_,event->
     if(event.actionMasked==MotionEvent.ACTION_DOWN){if(!focusPanel(true))return@setOnTouchListener true;field.requestFocus();field.post{getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(field,0)}}
     false
    }
   }
   quickEditor.addView(name);quickEditor.addView(payload)
   quickEditor.addView(Button(this).apply{
    text="Сохранить кнопку "+(index+1)
    setOnClickListener{
     val n=name.text.toString().trim();val v=payload.text.toString().trim()
     if(!shortcuts.save(index,n,v)){Toast.makeText(this@OverlayService,"Проверьте название и команду",Toast.LENGTH_SHORT).show()}
     else{quickButtons[index].text=n;quickButtons[index].contentDescription=n;focusPanel(false)}
    }
   })
  }
  quickEditor.addView(resetQuick)
  val cycleDelay=EditText(this).apply{
   inputType=android.text.InputType.TYPE_CLASS_NUMBER
   setText(prefs.getInt("cycleSeconds",60).toString())
  }
  val ciDelay=EditText(this).apply{
   inputType=android.text.InputType.TYPE_CLASS_NUMBER
   setText(prefs.getInt("ciWaitSeconds",0).toString())
  }
  val recoveryFields=Recovery.keys.mapIndexed{i,key->
   EditText(this).apply{
    hint=Recovery.commands[i]
    setText(prefs.getString("recovery_$key",Recovery.commands[i]))
   }
  }
  val legacyFields=listOf("first","second").filter{!prefs.getString(it,"").isNullOrBlank()}.associateWith{key->
   EditText(this).apply{hint="Прежнее дополнение";setText(prefs.getString(key,""))}
  }
  val inputs=listOf(command,interval,limit,cycleDelay,ciDelay)+recoveryFields+legacyFields.values
  var limitEdited=false
  for(field in inputs)field.setOnTouchListener{_,event->
   if(event.actionMasked==MotionEvent.ACTION_DOWN){
    if(field===limit)limitEdited=true
    if(!focusPanel(true))return@setOnTouchListener true
    field.requestFocus()
    field.post{getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(field,0)}
   }
   false
  }
  fun save():Boolean {
   val seconds=interval.text.toString().toIntOrNull()
   val count=limit.text.toString().toIntOrNull()
   val delay=cycleDelay.text.toString().toIntOrNull()
   val ciSeconds=ciDelay.text.toString().toIntOrNull()
   if(ciSeconds==null || ciSeconds !in 0..3600 || delay==null || delay !in 1..3600 || seconds==null || seconds !in 1..3600 || count==null || count !in 1..1000 || command.text.isBlank()){
    Toast.makeText(this,"Проверьте команду, интервал и лимит",Toast.LENGTH_SHORT).show();return false
   }
   if(limitEdited){sessionLimit=(if(running)completed else 0)+count;limitEdited=false}
   prefs.edit().putString("command",command.text.toString()).putInt("interval",seconds).putInt("maxIterations",count).putInt("cycleSeconds",delay).putInt("ciWaitSeconds",ciSeconds).also{edit->
    recoveryFields.forEachIndexed{i,field->edit.putString("recovery_"+Recovery.keys[i],field.text.toString())}
    legacyFields.forEach{(key,field)->edit.putString(key,field.text.toString())}
   }.apply()
   focusPanel(false)
   return true
  }
  beforeFold={ !editing || save() }
  closePanel.setOnClickListener {
   cancelDeferredModel?.invoke()
   restorePanel=false
   if(running)engine?.stop()
   if(!beforeFold())return@setOnClickListener
   closePanel.isEnabled=false
   closePanelService()
  }
  apply.setOnClickListener{save()}
  root.viewTreeObserver.addOnWindowFocusChangeListener{hasFocus->
   if(!hasFocus && editing){root.post{if(editing && !root.hasWindowFocus() && root.isAttachedToWindow)save()}}
  }
  for(field in inputs)field.setOnEditorActionListener{_,action,event->
   if(action==android.view.inputmethod.EditorInfo.IME_ACTION_DONE){save();true}else false
  }
  val update=Button(this).apply{text="Обновить приложение"}
  pages[0].addView(update,0)
  fun openProject(create:Boolean){
   cancelDeferredModel?.invoke()
   if(!beforeFold())return
   if(running)engine?.stop("Настройка проекта")
   if(scroll.visibility==View.VISIBLE)expand.performClick()
   startActivity(Intent(this,GitHubSettingsActivity::class.java).putExtra("create",create).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
  }
  val picker=Button(this).apply{
   text="Проект · "+projects.name+"  ▾"
   setOnClickListener{
    if(!beforeFold())return@setOnClickListener
    val menu=PopupMenu(this@OverlayService,this)
    val entries=projects.entries()
    entries.forEachIndexed{i,p->menu.menu.add(0,i+1,i,(if(p.first==projects.id)"✓ " else "")+p.second)}
    menu.menu.add(0,entries.size+1,entries.size,"Настройки проекта и GitHub")
    menu.menu.add(0,entries.size+2,entries.size+1,"＋ Новый проект")
    menu.setOnMenuItemClickListener{item->
     val entry=entries.getOrNull(item.itemId-1)
     if(entry==null)openProject(item.itemId==entries.size+2)
     else if(entry.first!=projects.id){
      projects.select(entry.first)
      reloadProject()
      Toast.makeText(this@OverlayService,"Проект · "+entry.second+" · проверьте чат перед запуском",Toast.LENGTH_LONG).show()
     }
     true
    }
    menu.show()
   }
  }
  pages[0].addView(picker,1)
  pages[3].addView(Button(this).apply{text="Подключение GitHub";setOnClickListener{openProject(false)}},0)
  update.setOnClickListener{
   cancelDeferredModel?.invoke()
   if(!beforeFold())return@setOnClickListener
   if(running)engine?.stop("Проверка обновления")
   if(scroll.visibility==View.VISIBLE)expand.performClick()
   try{
    startActivity(Intent(this,UpdateActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
   }catch(_:Exception){Toast.makeText(this,"Откройте обновление повторно",Toast.LENGTH_LONG).show()}
  }
  val size=SeekBar(this).apply {max=60;progress=global.getInt("size",100).coerceIn(70,130)-70}
  fun applySize(percent:Int){
   status.textSize=14f*percent/100f
   expand.textSize=14f*percent/100f
   handle.textSize=13f*percent/100f
  }
  applySize(size.progress+70)
  appearance.addView(TextView(this).apply{text="Размер элементов"});appearance.addView(size)
  size.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
   override fun onProgressChanged(s:SeekBar?,p:Int,u:Boolean){applySize(p+70);global.edit().putInt("size",p+70).apply()}
   override fun onStartTrackingTouch(s:SeekBar?){}
   override fun onStopTrackingTouch(s:SeekBar?){}
  })
  val opacity=SeekBar(this).apply { max=80; progress=global.getInt("opacity",100)-20 }
  root.alpha=(opacity.progress+20)/100f
  appearance.addView(TextView(this).apply { text="Прозрачность" }); appearance.addView(opacity)
  opacity.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener {
   override fun onProgressChanged(s:SeekBar?,p:Int,u:Boolean){ root.alpha=(p+20)/100f; global.edit().putInt("opacity",p+20).apply() }
   override fun onStartTrackingTouch(s:SeekBar?) {}
   override fun onStopTrackingTouch(s:SeekBar?) {}
  })
  rules.addView(Switch(this).apply{text="Ждать стабильный ответ 5 с вместо 2";isChecked=prefs.getBoolean("strict",false);setOnCheckedChangeListener{_,v->prefs.edit().putBoolean("strict",v).apply()}})
  rules.addView(Switch(this).apply{text="Антитупик";isChecked=prefs.getBoolean("antiStuck",true);setOnCheckedChangeListener{_,checked->prefs.edit().putBoolean("antiStuck",checked).apply()}})
  val stallLabel=TextView(this).apply{text="Лимит тупиков: "+prefs.getInt("stallLimit",5)}
  rules.addView(stallLabel)
  rules.addView(SeekBar(this).apply{max=19;progress=prefs.getInt("stallLimit",5).coerceIn(1,20)-1;setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{override fun onProgressChanged(bar:SeekBar?,value:Int,fromUser:Boolean){stallLabel.text="Лимит тупиков: "+(value+1);prefs.edit().putInt("stallLimit",value+1).apply()};override fun onStartTrackingTouch(bar:SeekBar?){};override fun onStopTrackingTouch(bar:SeekBar?){} })})
  val thresholdLabel=TextView(this).apply{text="Порог похожих ответов · "+prefs.getInt("repeatThreshold",3)}
  rules.addView(thresholdLabel)
  rules.addView(SeekBar(this).apply{max=3;progress=prefs.getInt("repeatThreshold",3).coerceIn(2,5)-2;setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
   override fun onProgressChanged(s:SeekBar?,p:Int,u:Boolean){thresholdLabel.text="Порог похожих ответов · "+(p+2);prefs.edit().putInt("repeatThreshold",p+2).apply()}
   override fun onStartTrackingTouch(s:SeekBar?){}
   override fun onStopTrackingTouch(s:SeekBar?){}
  })})
  rules.addView(Switch(this).apply{text="Автоподтверждение продолжения";isChecked=prefs.getBoolean("autoConfirm",false);setOnCheckedChangeListener{_,checked->prefs.edit().putBoolean("autoConfirm",checked).apply()}})
  root.addView(scroll,LinearLayout.LayoutParams(contentWidth,-2))
  rules.addView(Switch(this).apply{
   text="AntiStuck Infinity · повторять циклы без лимита тупиков"
   isChecked=prefs.getBoolean("infinity",false)
   setOnCheckedChangeListener{_,checked->prefs.edit().putBoolean("infinity",checked).apply()}
  })
  rules.addView(TextView(this).apply{text="Пауза между циклами, с (1–3600)"})
  rules.addView(cycleDelay)
  rules.addView(TextView(this).apply{text="Задержка при активном CI, с (0–3600; 0 — отключено)"})
  rules.addView(ciDelay)
  rules.addView(Button(this).apply{text="Применить";setOnClickListener{save()}})
  corrections.addView(TextView(this).apply{text="Очистите поле для стандартной команды."})
  recoveryFields.forEachIndexed{i,field->
   corrections.addView(TextView(this).apply{text="Уровень ${i+1}"})
   corrections.addView(field)
   legacyFields[Recovery.keys[i]]?.let{
    corrections.addView(TextView(this).apply{text="Сохранённое дополнение"})
    corrections.addView(it)
   }
  }
  corrections.addView(Button(this).apply{text="Применить";setOnClickListener{save()}})
  history.addView(decisions)
  val autoCollapse=Switch(this).apply{text="Сворачивать при запуске";isChecked=global.getBoolean("autoCollapse",true);setOnCheckedChangeListener{_,checked->global.edit().putBoolean("autoCollapse",checked).apply()}}
  behavior.addView(autoCollapse)
  fun applyFocusPreference(){
   (inputs+quickResetFields.flatMap{listOf(it.first,it.second)}).forEach{field->
    field.isFocusable=!keepPanelUnfocused
    field.isFocusableInTouchMode=!keepPanelUnfocused
    field.showSoftInputOnFocus=!keepPanelUnfocused
   }
  }
  val persistentPanel=Switch(this).apply{
   text="Панель без захвата фокуса"
   isChecked=keepPanelUnfocused
   setOnCheckedChangeListener{button,checked->
    if(editing && !save()){
     button.isChecked=keepPanelUnfocused
     return@setOnCheckedChangeListener
    }
    cancelDeferredModel?.invoke()
    keepPanelUnfocused=checked
    global.edit().putBoolean("keepPanelUnfocused",checked).apply()
    focusPanel(false)
    applyFocusPreference()
   }
  }
  behavior.addView(persistentPanel)
  behavior.addView(TextView(this).apply{
   text="Панель не забирает фокус у приложений; для редактирования выключите режим. Android может скрывать поверхностные окна на защищённых экранах."
   textSize=11f
  })
  applyFocusPreference()
  behavior.addView(Switch(this).apply{text="Автопривязка при первом запуске действия";isChecked=prefs.getBoolean("autoBind",true);setOnCheckedChangeListener{_,checked->prefs.edit().putBoolean("autoBind",checked).apply()}})
  behavior.addView(Switch(this).apply{text="Привязка к краю";isChecked=global.getBoolean("snapEdge",true);setOnCheckedChangeListener{_,checked->global.edit().putBoolean("snapEdge",checked).apply()}})
  fun tab(index:Int){
   pages.forEachIndexed{i,page->page.visibility=if(i==index)View.VISIBLE else View.GONE}
   for(i in 0 until tabs.childCount){
    val item=tabs.getChildAt(i) as Button
    item.isSelected=i==index
    item.background=buttonSurface(if(item.isSelected)ProTheme.accent else ProTheme.raised,8)
    item.setTextColor(if(item.isSelected)ProTheme.ink else ProTheme.muted)
   }
   scroll.scrollTo(0,0)
  }
  listOf("Управление","ИИ","Вид","Диагностика").forEachIndexed{i,title->
   tabs.addView(Button(this).apply{text=title;textSize=12f;setOnClickListener{if(!editing || save())tab(i)}},LinearLayout.LayoutParams(0,dp(38),if(i==0 || i==3)1.8f else 0.8f).apply{setMargins(dp(2),dp(3),dp(2),dp(3))})
  }
  expand.setOnClickListener {
   val opening=scroll.visibility!=View.VISIBLE
   if(opening){refreshTarget();scroll.scrollTo(0,0)}
   if(!opening && editing && !save())return@setOnClickListener
   scroll.visibility=if(opening) View.VISIBLE else View.GONE
   tabs.visibility=scroll.visibility
   expand.contentDescription=if(opening)"Свернуть панель" else "Раскрыть панель"
   expand.text=if(opening) "▲" else "▼"
   params.flags=WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
   wm.updateViewLayout(root,params)
  }
  var sx=0f; var sy=0f; var px=0; var py=0; var dragging=false
  val touchSlop=ViewConfiguration.get(this).scaledTouchSlop
  handle.setOnTouchListener { _,e ->
   when(e.actionMasked){
    MotionEvent.ACTION_DOWN->{sx=e.rawX;sy=e.rawY;px=params.x;py=params.y;dragging=false;true}
    MotionEvent.ACTION_MOVE->{if(!dragging && (kotlin.math.abs(e.rawX-sx)>touchSlop || kotlin.math.abs(e.rawY-sy)>touchSlop))dragging=true;if(!dragging)return@setOnTouchListener true;val dm=resources.displayMetrics;params.x=(px+(e.rawX-sx).toInt()).coerceIn(0,(dm.widthPixels-root.width).coerceAtLeast(0));params.y=(py+(e.rawY-sy).toInt()).coerceIn(0,(dm.heightPixels-root.height).coerceAtLeast(0));wm.updateViewLayout(root,params);true}
    MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{if(!dragging)return@setOnTouchListener true;val right=(resources.displayMetrics.widthPixels-root.width).coerceAtLeast(0);if(global.getBoolean("snapEdge",true)){params.x=if(params.x<right/2)0 else right;wm.updateViewLayout(root,params)};global.edit().putInt("x",params.x).putInt("y",params.y).apply();true}
    else->false
   }
  }
  // Pair short action buttons in-place: their listeners and full accessible
  // descriptions survive. Sections, text, editors and switches remain ordered.
  fun compactActions(parent:LinearLayout){
   val originals=(0 until parent.childCount).map{parent.getChildAt(it)}
   var index=0
   while(index<originals.size){
    val first=originals[index]
    val second=originals.getOrNull(index+1)
    if(first is Button && first !is CompoundButton && second is Button && second !is CompoundButton){
     val position=parent.indexOfChild(first)
     parent.removeView(first);parent.removeView(second)
     val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
     for(button in listOf(first,second))row.addView(button,LinearLayout.LayoutParams(0,-2,1f).apply{marginStart=dp(1);marginEnd=dp(1)})
     parent.addView(row,position,LinearLayout.LayoutParams(-1,-2))
     index+=2
    }else index++
   }
  }
  val shortLabels=mapOf(
   "Скопировать журнал сессии" to "Журнал",
   "Скопировать расширенную диагностику" to "Полный отчёт",
   "Скопировать историю сеансов (до 10)" to "История",
   "Проверить распознавание без отправки" to "Проверить ответ",
   "Читать последний ответ (Chrome)" to "Читать ответ",
   "Скопировать текст проблемных узлов" to "Текст узлов",
   "Очистить журнал и диагностику" to "Очистить",
   "Скопировать диагностику JSON" to "JSON",
   "Настроить всё · разрешения" to "Разрешения",
   "Открыть ChatGPT в Chrome" to "Chrome",
   "Встроенный ChatGPT · тест" to "Встроенный чат",
   "Отменить выбор модели" to "Отменить",
   "6.2 Sol Instant" to "Instant",
   "6.2 Sol Средний" to "Средний")
  for(group in listOf(logs,permissions,modelSection)){
   for(i in 0 until group.childCount){
    val item=group.getChildAt(i) as? Button ?: continue
    shortLabels[item.text.toString()]?.let{short->item.contentDescription=item.text;item.text=short}
   }
   compactActions(group)
  }
  fun style(view:View){
   when(view){
    is EditText->{
     view.setTextColor(ProTheme.text);view.setHintTextColor(ProTheme.muted)
     view.background=surface(ProTheme.bg,8);view.setPadding(dp(8),dp(4),dp(8),dp(4))
     view.textSize=13f;view.minHeight=dp(44);view.minimumHeight=dp(44);view.maxLines=3
    }
    is CompoundButton->{
     ProTheme.tint(view);view.textSize=12f
     view.minHeight=dp(44);view.minimumHeight=dp(44)
     view.setPadding(dp(2),dp(2),dp(2),dp(2))
    }
    is Button->{
     view.isAllCaps=false;view.backgroundTintList=null;view.background=buttonSurface(ProTheme.raised,10)
     view.minHeight=dp(44);view.minimumHeight=dp(44);view.minWidth=0;view.minimumWidth=0
     view.textSize=12f;view.setPadding(dp(4),dp(2),dp(4),dp(2));view.stateListAnimator=null
     view.typeface=android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL)
     view.setTextColor(if(view===update)ProTheme.accent else ProTheme.text)
    }
    is TextView->{
     view.setTextColor(if(view===summary)ProTheme.text else ProTheme.muted)
     view.setPadding(dp(3),dp(2),dp(3),dp(2))
     if(view===summary){
      view.background=surface(ProTheme.bg,10)
      view.textSize=12f;view.setPadding(dp(6),dp(3),dp(6),dp(3))
     }
    }
    is SeekBar->{
     val tint=android.content.res.ColorStateList.valueOf(ProTheme.accent)
     view.progressTintList=tint;view.thumbTintList=tint
    }
   }
   if(view.parent is LinearLayout && view.parent!==tabs && (view is Button || view is EditText)){
    (view.layoutParams as LinearLayout.LayoutParams).apply{topMargin=dp(1);bottomMargin=dp(1)}
   }
   if(view is ViewGroup)for(i in 0 until view.childCount)style(view.getChildAt(i))
  }
  style(details);style(tabs)
  accountDiagTitle.setTextColor(ProTheme.amber)
  calibrationTitle.setTextColor(ProTheme.amber)
  listOf(accountCheck,accountProblems,accountFull,calibrationButton,calibrationClear,calibrationCopy).forEach{styleAccountButton(it)}
  for(header in headers){
   header.gravity=Gravity.START or Gravity.CENTER_VERTICAL
   header.setPadding(dp(10),0,dp(8),0)
   header.textSize=13f;header.setTextColor(ProTheme.accent)
   header.background=buttonSurface(ProTheme.panel,8)
   header.minimumHeight=dp(40)
  }
  resetQuick.setTextColor(ProTheme.red)
  apply.background=buttonSurface(ProTheme.accent)
  apply.setTextColor(ProTheme.ink)
  presetBar.getChildAt(2).let{(it as Button).setTextColor(ProTheme.red)}
  expand.contentDescription="Раскрыть панель"
  tab(0)
  expand.minWidth=dp(42);status.minWidth=dp(64)
  root.addOnLayoutChangeListener{_,_,_,_,_,_,_,_,_->
   if(root.isAttachedToWindow && !dragging){
    val dm=resources.displayMetrics
    val x=panelOffset(global.getInt("x",0),dm.widthPixels,root.width)
    val y=panelOffset(global.getInt("y",100),dm.heightPixels,root.height)
    if(params.x!=x || params.y!=y){params.x=x;params.y=y;wm.updateViewLayout(root,params)}
   }
  }
  wm.addView(root,params);panel=root;panelAvailable=true;refreshTile()
  stopIdleFollower()
  var lossHandled=false
  var recoveryEnded=false
  val ticker=object:Runnable{
   override fun run(){
    if(panel!==root || explicitStop)return
    if(!Settings.canDrawOverlays(this@OverlayService)){closePanelService();return}
    val service=AutomationAccessibility.instance
    val activeBrowser=service?.observedBrowserPackage()
    if(AccountSwitchPolicy.changedBrowser(service?.bound?.pkg,activeBrowser)){
     cancelDeferredModel?.invoke()
     engine?.stop("Браузер изменился · сессия остановлена")
     AutomationAccessibility.manualBindingRequired=true
     service?.cancelForBrowserSwitch()
     accountEvent=AccountSwitchDiagnostics.Event.BROWSER_CHANGED
     requestedSlot=null;accountMessage="Браузер изменился · привяжите чат вручную"
    }
    renderAccounts()
    if(!editing && !running)service?.recoverAccessibilityBinding()
    else AutomationAccessibility.accessibilityLease.clear()
    if(unexpectedlyDetached && !lossHandled){
     lossHandled=true;panelAvailable=false;refreshTile()
     panelTrace.record("panel lost · session stopped")
     cancelDeferredModel?.invoke()
     if(running)engine?.stop("Окно панели отсоединено · автоматизация остановлена")
    }
    if(!root.isAttachedToWindow){
     // Initial WM attach is asynchronous; do not repair a never-attached window.
     if(!attachedOnce){followHandler.postDelayed(this,500L);return}
     // After the bounded recovery expires, only observe the attachment flag.
     // A late system reattach is still recognized; there are no further addView calls.
     if(recoveryEnded){followHandler.postDelayed(this,2000L);return}
     val ordinaryChat=root.parent==null && !editing && !running && service?.normalChatForPanelRecovery()==true
     when(recovery.observe(attached=false,allowed=true,normalChat=ordinaryChat)){
      PanelWindowRecovery.Action.REATTACH->{
       // Re-add an actually detached window with the same ordinary overlay
       // type, permissions, position and view. Android may refuse or hide it.
       try{
        wm.addView(root,params)
        panelTrace.record("detached panel reattach requested")
       }catch(_:RuntimeException){panelTrace.record("detached panel reattach refused")}
      }
      PanelWindowRecovery.Action.STOP->{
       recoveryEnded=true;panelTrace.record("panel recovery ended · reopen from notification")
       followHandler.postDelayed(this,2000L);return
      }
      else->Unit
     }
     followHandler.postDelayed(this,500L);return
    }
    recovery.observe(attached=true,allowed=true,normalChat=false)
    recoveryEnded=false
    if(lossHandled){
     lossHandled=false;unexpectedlyDetached=false
     panelTrace.record("detached panel restored · stopped")
    }
    if(!panelAvailable){panelAvailable=true;refreshTile()}
    // Attached-but-hidden windows are controlled by Android. Never re-add/show them.
    val enabled=scrollToggle.isChecked
    service?.configureNativeScroll(enabled)
    service?.configureNativeScrollInterval(global.getInt("nativeScrollIntervalMs",NativeScrollCadence.DEFAULT_MS))
    if(!editing && !running && root.isShown && root.windowVisibility==View.VISIBLE)service?.followIdleChat(enabled)
    followHandler.postDelayed(this,500L)
   }
  }
  followTick=ticker
  followHandler.post(ticker)
 }
 override fun onDestroy(){
  stopIdleFollower()
  panelServiceActive=false
  AutomationAccessibility.accessibilityLease.clear()
  panelTrace.record("service destroyed")
  // Snapshot before stopping the engine: a busy or uncertain session must not
  // accidentally become eligible as a result of teardown.
  val service=AutomationAccessibility.instance
  if(explicitStop || !Settings.canDrawOverlays(this))service?.unbind() else service?.suspendPanelBinding()
  cancelDeferredModel?.invoke();cancelDeferredModel=null;githubMonitor?.close();githubMonitor=null;panelAvailable=false;tileToggle=null;engine?.stop("");automationRunning=false;refreshTile();engine=null
  val old=panel;panel=null
  old?.takeIf{it.parent!=null}?.let{wm.removeView(it)}
  super.onDestroy()
 }
}

