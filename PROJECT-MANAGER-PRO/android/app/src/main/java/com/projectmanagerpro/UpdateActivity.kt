package com.projectmanagerpro

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.os.Build
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.LinearLayout
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.net.ssl.HttpsURLConnection

object Updates {
 private val operation=java.util.concurrent.atomic.AtomicBoolean(false)
 fun beginOperation()=operation.compareAndSet(false,true)
 fun endOperation(){operation.set(false)}
 data class Release(val code:Int,val assetId:Long,val digest:String,val size:Long)
 private fun open(url:String,token:String?=null,accept:String="application/vnd.github+json")=(URL(url).openConnection() as HttpsURLConnection).apply{
  connectTimeout=10000;readTimeout=20000;useCaches=false;instanceFollowRedirects=false
  setRequestProperty("User-Agent","AutoClickPro")
  setRequestProperty("Accept",accept)
  if(token!=null){
   require(url==updateApi||url=="$updateApi/releases/latest"||url.matches(Regex(Regex.escape("$updateApi/releases/assets/")+"[1-9][0-9]*")))
   require(validUpdateToken(token));setRequestProperty("Authorization","Bearer $token")
   setRequestProperty("X-GitHub-Api-Version","2022-11-28")
  }
 }
 private fun json(url:String,token:String,latest:Boolean=false):JSONObject {
  val conn=open(url,token)
  try {
   val status=conn.responseCode
   if(status==404&&latest)throw NoStableRelease()
   if(status in listOf(401,403,404))throw UpdateAccess()
   if(status!=200)throw UpdateHttp(status)
   val output=java.io.ByteArrayOutputStream()
   conn.inputStream.use{input->
    val buf=ByteArray(8192)
    while(true){
     val n=input.read(buf);if(n<0)break
     require(output.size()+n<=2_000_000)
     output.write(buf,0,n)
    }
   }
   return JSONObject(output.toString("UTF-8"))
  }finally{conn.disconnect()}
 }
 @Suppress("DEPRECATION")
 fun latest(context:Context,token:String):Release? {
  val installed=version(context.packageManager.getPackageInfo(context.packageName,0))
  require(installed in 1L..Int.MAX_VALUE.toLong())
  if(!validUpdateToken(token))throw UpdateAccess()
  val repo=json(updateApi,token)
  require(repo.getString("full_name")==updateRepo&&repo.getBoolean("private"))
  val release=json("$updateApi/releases/latest",token,true)
  val arr=release.getJSONArray("assets")
  require(arr.length()<=1000)
  return stableRelease(installed,release.getString("tag_name"),release.getBoolean("draft"),release.getBoolean("prerelease"),
   (0 until arr.length()).map{arr.getJSONObject(it).let{a->PrivateAsset(a.getLong("id"),a.getString("name"),a.getLong("size"),a.optString("digest"),a.getString("state"))}})
 }
 private fun downloadConnection(r:Release,token:String):HttpsURLConnection {
  val conn=open(assetUrl(r.assetId),token,"application/octet-stream")
  try {
   val status=conn.responseCode
   if(status==200)return conn
   if(status in listOf(401,403,404))throw UpdateAccess()
   if(status!=302)throw UpdateHttp(status)
   val location=downloadRedirect(conn.getHeaderField("Location") ?: error("APK недоступен"))
   conn.disconnect()
   // No bearer header or cookies injected into the signed download URL.
   return open(location,accept="application/octet-stream")
  }catch(e:Exception){conn.disconnect();throw e}
 }
 private data class Prepared(val file:File,val release:Release)
 @Volatile private var prepared:Prepared?=null
 // Only a UI hint; never a proof of integrity or authorization to install.
 fun ready():File?=prepared?.file?.takeIf{it.isFile}
 @Suppress("DEPRECATION")
 private fun version(info:PackageInfo):Long=if(Build.VERSION.SDK_INT>=28)info.longVersionCode else info.versionCode.toLong()
 @Suppress("DEPRECATION")
 private fun signingFlags():Int=if(Build.VERSION.SDK_INT>=28)PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
 @Suppress("DEPRECATION")
 private fun signer(info:PackageInfo):Signature?=if(Build.VERSION.SDK_INT>=28)
  info.signingInfo?.apkContentsSigners?.singleOrNull() else info.signatures?.singleOrNull()
 private fun cacheDir(context:Context)=File(context.cacheDir,"updates").apply{mkdirs()}
 @Suppress("DEPRECATION")
 private fun verifyCandidate(context:Context,file:File,r:Release){
  require(file.canonicalFile.parentFile==cacheDir(context).canonicalFile){"APK находится вне кэша обновлений"}
  val pm=context.packageManager
  val old=pm.getPackageInfo(context.packageName,signingFlags())
  requireReleaseMetadata(version(old),r)
  require(file.length()==r.size){"APK загружен не полностью"}
  verifyUpdateHash(file,r.digest)
  val apk=pm.getPackageArchiveInfo(file.path,signingFlags()) ?: error("APK повреждён")
  require(apk.packageName==old.packageName&&version(apk)==r.code.toLong()){"Неверный пакет или версия"}
  val current=signer(old) ?: error("Неоднозначная подпись")
  require(signer(apk)==current){"Подпись отличается. Обновление отменено"}
 }
 @Synchronized fun clearPrepared(){prepared?.file?.delete();prepared=null}
 @Synchronized fun verifyPrepared(context:Context):File?{
  val p=prepared ?: return null
  return try{
   require(p.file.name=="${p.release.digest}.apk"){"APK повреждён"}
   verifyCandidate(context,p.file,p.release)
   p.file
  }catch(e:Exception){
   prepared=null;p.file.delete();throw e
  }
 }
 @Synchronized fun prepare(context:Context,r:Release,token:String,report:(String)->Unit):File {
  requireReleaseMetadata(version(context.packageManager.getPackageInfo(context.packageName,0)),r)
  if(prepared?.release==r){
   val reused=runCatching{verifyPrepared(context)}.getOrNull()
   if(reused!=null)return reused
  }
  prepared=null
  return download(context,r,token,report).also{prepared=Prepared(it,r)}
 }
 private fun download(context:Context,r:Release,token:String,report:(String)->Unit={}):File {
  val dir=cacheDir(context)
  val file=File(dir,"${r.digest}.apk")
  // Only fully verified bytes are promoted; interrupted downloads cannot become ready.
  val part=File.createTempFile("update-",".part.apk",dir)
  val conn=try{downloadConnection(r,token)}catch(e:Exception){part.delete();throw e}
  try {
   if(conn.responseCode!=200)throw UpdateHttp(conn.responseCode)
   val size=conn.contentLengthLong
   require(size<0||size==r.size){"Слишком большой APK"}
   var nextReport=0L
   conn.inputStream.use{input->part.outputStream().use{out->
    val buf=ByteArray(65536)
    var total=0L
    while(true){
     val n=input.read(buf)
     if(n<0)break
     total+=n;require(total<=r.size){"Слишком большой APK"}
     out.write(buf,0,n)
     if(total>=nextReport || total==size){
      report(downloadStatus(total,size))
      nextReport=total+65536
     }
    }
    require(total==r.size && (size<0 || total==size)){"APK загружен не полностью"}
   }}
   report("Проверяю SHA-256 и подпись")
   verifyCandidate(context,part,r)
   Files.move(part.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
   return file
  }finally{part.delete();conn.disconnect()}
 }
}

class UpdateActivity:Activity(){
 private lateinit var credentials:GitHubCredentialStore
 private lateinit var status:TextView
 private lateinit var checkButton:Button
 private lateinit var install:Button
 private lateinit var access:Button
 private lateinit var clearAccess:Button
 private var busy=false
 private var resumed=false
 private var permissionPending=false
 private var started=false
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
  credentials=GitHubCredentialStore(this,true)
  permissionPending=savedInstanceState?.getBoolean("permissionPending")==true
  started=savedInstanceState!=null
  val pad=(24*resources.displayMetrics.density).toInt()
  val column=LinearLayout(this).apply{
   orientation=LinearLayout.VERTICAL;setPadding(pad,pad,pad,pad);setBackgroundColor(ProTheme.bg)
  }
  ProTheme.header(column,"Обновление AutoClick Pro")
  column.addView(TextView(this).apply{ text="Установлено · "+packageManager.getPackageInfo(packageName,0).versionName;textSize=15f;setTextColor(ProTheme.muted)})
  status=TextView(this).apply{textSize=16f;setTextColor(ProTheme.text);setPadding(0,pad,0,pad);column.addView(this)}
  fun button(label:String,action:()->Unit)=Button(this).apply{
   text=label;isAllCaps=false;ProTheme.button(this);setOnClickListener{action()};column.addView(this)
  }
  checkButton=button("Проверить и загрузить"){checkUpdate()}
  install=button("Установить проверенный APK"){installVerified()}
  access=button("Доступ к приватным обновлениям"){configureAccess()}
  clearAccess=button("Удалить доступ"){
   android.app.AlertDialog.Builder(this).setMessage("Удалить только токен обновлений с устройства?")
    .setNegativeButton("Отмена",null).setPositiveButton("Удалить"){_,_->
     if(busy||!Updates.beginOperation()){status.text="Дождитесь завершения проверки";return@setPositiveButton}
     try{if(credentials.clear()){Updates.clearPrepared();status.text="Доступ удалён";refreshButtons()}else status.text="Не удалось удалить доступ"}finally{Updates.endOperation()}
    }.show()
  }
  button("Открыть приватные выпуски в GitHub"){
   if(busy)return@button
   try{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(releasesPage)))}
   catch(_:android.content.ActivityNotFoundException){status.text="Браузер недоступен"}
  }
  setContentView(android.widget.ScrollView(this).apply{addView(column)})
  status.text=if(credentials.read()==null)"Для автоматической проверки нужен отдельный токен только для чтения. Тестовые выпуски доступны через GitHub." else "Можно проверить стабильное обновление."
  refreshButtons()
 }
 private fun refreshButtons(){
  val has=credentials.read()?.let(::validUpdateToken)==true
  checkButton.isEnabled=!busy&&has
  access.isEnabled=!busy
  clearAccess.isEnabled=!busy&&has
  install.isEnabled=!busy&&has&&Updates.ready()!=null
 }
 private fun configureAccess(){
  if(busy)return
  val entry=android.widget.EditText(this).apply{
   hint="Токен только для чтения";setSingleLine(true)
   inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
   isSaveEnabled=false;importantForAutofill=android.view.View.IMPORTANT_FOR_AUTOFILL_NO
  }
  val dialog=android.app.AlertDialog.Builder(this).setTitle("Приватные обновления")
   .setMessage("Создайте отдельный fine-grained GitHub token: только autoclick-pro-releases, Contents: Read-only. Не используйте токен публикации или общий токен проектов. Хранение — локально в Android Keystore.")
   .setView(entry).setNegativeButton("Отмена",null).setPositiveButton("Сохранить",null).create()
  dialog.setOnShowListener{
   dialog.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
   dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener{
    val token=entry.text.toString()
    if(!validUpdateToken(token)){entry.error="Нужен fine-grained токен";return@setOnClickListener}
    if(!Updates.beginOperation()){entry.error="Дождитесь завершения проверки";return@setOnClickListener}
    try{
     if(!credentials.save(token)){entry.error="Не удалось сохранить доступ";return@setOnClickListener}
     Updates.clearPrepared()
    }finally{Updates.endOperation()}
    entry.text.clear();dialog.dismiss()
    status.text="Доступ сохранён. Проверяю…";checkUpdate()
   }
  }
  dialog.setOnDismissListener{entry.text.clear()}
  dialog.show()
 }
 private fun checkUpdate(){
  if(busy||!resumed)return
  val token=credentials.read()?.takeIf(::validUpdateToken) ?: run{status.text="Настройте доступ только для чтения";return}
  if(!Updates.beginOperation()){status.text="Дождитесь завершения проверки и повторите";return}
  busy=true;refreshButtons();status.text="Проверяю стабильный выпуск…"
  Thread{
   val r=try{runCatching{
    Updates.clearPrepared()
    val release=Updates.latest(applicationContext,token) ?: return@runCatching null
    Updates.prepare(applicationContext,release,token){message->runOnUiThread{
     if(!isFinishing&&!isDestroyed)status.text="Версия "+release.code+" · "+message
    }}
    release.code
   }}finally{Updates.endOperation()}
   runOnUiThread{
    if(isFinishing||isDestroyed)return@runOnUiThread
    busy=false
    status.text=if(r.isFailure)updateFailure(r.exceptionOrNull() as? Exception ?: IllegalStateException())
     else r.getOrNull()?.let{"Версия $it проверена. Нажмите «Установить проверенный APK»."} ?: "Установлена актуальная стабильная версия."
    refreshButtons()
   }
  }.start()
 }
 private fun installVerified(){
  if(busy||!resumed)return
  if(credentials.read()?.let(::validUpdateToken)!=true){status.text="Доступ не настроен";return}
  if(!Updates.beginOperation()){status.text="Дождитесь завершения проверки и повторите";return}
  busy=true;refreshButtons();status.text="Повторно проверяю APK, SHA-256 и подпись…"
  Thread{
   val verified=try{runCatching{Updates.verifyPrepared(applicationContext)}}finally{Updates.endOperation()}
   runOnUiThread{
    if(isFinishing||isDestroyed)return@runOnUiThread
    busy=false;refreshButtons()
    if(!resumed)return@runOnUiThread
    val error=verified.exceptionOrNull()
    if(error!=null){status.text=updateFailure(error as? Exception ?: IllegalStateException());return@runOnUiThread}
    val file=verified.getOrNull()?.takeIf{it==Updates.ready()&&credentials.read()?.let(::validUpdateToken)==true}
    if(file==null){status.text="APK недоступен. Повторите проверку.";return@runOnUiThread}
    val sending=OverlayService.automationRunning||AutomationAccessibility.instance?.preparingSend==true||
     AutomationAccessibility.instance?.awaitingDelivery==true
    if(sending){status.text="Остановите сессию перед установкой.";return@runOnUiThread}
    try{
     if(!packageManager.canRequestPackageInstalls()){
      permissionPending=true;status.text="Разрешите установку из этого источника и вернитесь."
      startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:$packageName")))
     }else{
      permissionPending=false
      val uri=FileProvider.getUriForFile(this,"$packageName.updates",file)
      stopService(Intent(this,OverlayService::class.java))
      startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
      finish()
     }
    }catch(_:Exception){permissionPending=false;status.text="Установщик недоступен. Повторите попытку."}
   }
  }.start()
 }
 override fun onResume(){
  super.onResume();resumed=true
  if(permissionPending){
   permissionPending=false
   if(packageManager.canRequestPackageInstalls())installVerified() else status.text="Установка не разрешена. Нажмите кнопку повторно."
  }else if(!started){started=true;if(credentials.read()?.let(::validUpdateToken)==true)checkUpdate()}
 }
 override fun onPause(){resumed=false;super.onPause()}
 override fun onSaveInstanceState(outState:Bundle){outState.putBoolean("permissionPending",permissionPending);super.onSaveInstanceState(outState)}
}
