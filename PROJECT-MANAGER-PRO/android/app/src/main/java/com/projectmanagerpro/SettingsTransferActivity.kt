package com.projectmanagerpro

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.ByteArrayOutputStream

/** No network, broad storage permission, implicit import or session activation. */
class SettingsTransferActivity:Activity(){
 private lateinit var status:TextView
 private lateinit var exportButton:Button
 private lateinit var importButton:Button
 private var busy=false
 private val stopped get()=!OverlayService.panelAvailable&&!OverlayService.automationRunning
 private val store by lazy{SettingsTransferStore(this)}
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  val column=LinearLayout(this).apply{
   orientation=LinearLayout.VERTICAL
   val p=(16*resources.displayMetrics.density).toInt()
   setPadding(p,p,p,p);setBackgroundColor(ProTheme.bg)
  }
  fun label(value:String)=TextView(this).apply{text=value;textSize=14f;setTextColor(ProTheme.text);column.addView(this)}
  fun button(value:String,action:()->Unit)=Button(this).apply{
   text=value;isAllCaps=false;ProTheme.button(this);setOnClickListener{action()};column.addView(this)
  }
  ProTheme.header(column,"Перенос настроек")
  label("Закройте плавающую панель. Сохраните файл в выбранное вами место. Файл не зашифрован и содержит ваши команды и названия проектов. Не отправляйте его посторонним.")
  label("Сохраняются профили, команды, интервалы и оформление. Не сохраняются токены, GitHub-подключения, история чатов, привязки окон, очередь, активные сеансы и разрешения.")
  exportButton=button("Сохранить настройки"){pick(true)}
  importButton=button("Восстановить настройки"){pick(false)}
  status=label("")
  button("Назад"){finish()}
  setContentView(ScrollView(this).apply{addView(column)})
 }
 private fun setBusy(value:Boolean){
  busy=value;exportButton.isEnabled=!value;importButton.isEnabled=!value
 }
 private fun ready():Boolean{
  if(!stopped){status.text="Остановите сеанс и закройте панель перед переносом.";return false}
  return !busy
 }
 private fun pick(export:Boolean){
  if(!ready())return
  val intent=Intent(if(export)Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_OPEN_DOCUMENT).apply{
   addCategory(Intent.CATEGORY_OPENABLE)
   type="*/*"
   if(export){type="application/octet-stream";putExtra(Intent.EXTRA_TITLE,"AutoClick-Pro-settings.acpbackup")}
  }
  try{startActivityForResult(intent,if(export)EXPORT else IMPORT)}catch(_:RuntimeException){
   status.text="На устройстве нет доступного приложения для выбора файла."
  }
 }
 private fun report(message:String){
  if(!isFinishing&&!isDestroyed){setBusy(false);status.text=message}
 }
 private fun read(uri:Uri):ByteArray {
  val out=ByteArrayOutputStream()
  val stream=contentResolver.openInputStream(uri)?:error("Missing file")
  stream.use{
   val buf=ByteArray(8192)
   while(true){
    val n=it.read(buf)
    if(n<0)break
    require(n>0&&out.size()+n<=SettingsTransfer.MAX_BYTES)
    out.write(buf,0,n)
   }
  }
  return out.toByteArray()
 }
 override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){
  super.onActivityResult(requestCode,resultCode,data)
  if(requestCode!=EXPORT&&requestCode!=IMPORT||resultCode!=RESULT_OK)return
  val uri=data?.data?:return
  if(!ready())return
  setBusy(true);status.text="Проверка…"
  if(requestCode==EXPORT){
   val bytes=try{SettingsTransfer.encode(store.snapshot())}catch(_:Exception){
    report("Настройки не сохранены. Проверьте размер и значения профилей.");return
   }
   Thread{
    val success=try{
     val stream=contentResolver.openOutputStream(uri,"wt")?:error("Missing file")
     stream.use{it.write(bytes)}
     true
    }catch(_:Exception){false}
    runOnUiThread{report(if(success)"Файл сохранён. Проверьте его наличие перед любым удалением приложения." else "Ошибка записи. Не используйте неполный файл.")}
   }.start()
  }else{
   Thread{
    val backup=try{SettingsTransfer.decode(read(uri))}catch(_:Exception){null}
    runOnUiThread{
     if(isFinishing||isDestroyed)return@runOnUiThread
     setBusy(false)
     if(backup==null){status.text="Файл повреждён, слишком большой или имеет неизвестный формат.";return@runOnUiThread}
     if(!ready())return@runOnUiThread
     AlertDialog.Builder(this).setTitle("Восстановить настройки?")
      .setMessage("Профилей: "+backup.profiles.size+". Будут созданы копии, старые профили сохранятся. Оформление панели изменится. Проверьте импортированные команды; автоматическое подтверждение, бесконечный режим и автопривязка отключены. Отправка первоначально ручная. Сеанс не запустится.")
      .setNegativeButton("Отмена",null)
      .setPositiveButton("Восстановить"){_,_->
       if(ready()){
        setBusy(true)
        try{
         val count=store.restore(backup)
         report("Восстановлено профилей: $count. Проверьте команды и вручную привяжите окно.")
        }catch(_:Exception){report("Восстановление не завершено. Старые профили не заменялись. Проверьте свободное место и число профилей.")}
       }
      }.show()
    }
   }.start()
  }
 }
 companion object{private const val EXPORT=401;private const val IMPORT=402}
}
