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
 private const val repo="marcostavar24633-cyber/extensions"
 data class Release(val code:Int,val url:String,val digest:String)
 private fun open(url:String)=(URL(url).openConnection() as HttpsURLConnection).apply{
  connectTimeout=10000;readTimeout=20000;useCaches=false
  setRequestProperty("User-Agent","ProjectManagerPro")
 }
 @Suppress("DEPRECATION")
 fun latest(context:Context):Release? {
  val installedLong=version(context.packageManager.getPackageInfo(context.packageName,0))
  require(installedLong in 1L..Int.MAX_VALUE.toLong()){"Неверный пакет или версия"}
  val installed=installedLong.toInt()
  return resolveUpdate({fromApi(installed)},{fromWeb(installed)})
 }
 private fun fromWeb(installed:Int):Release? {
  val conn=open(latestPage)
  val location=try{
   conn.instanceFollowRedirects=false
   val status=conn.responseCode
   if(status !in setOf(301,302,303,307,308))throw UpdateHttp(status)
   conn.getHeaderField("Location") ?: error("Нет адреса выпуска")
  }finally{conn.disconnect()}
  return fallbackRelease(installed,location){url->
   val checksum=open(url)
   try{
    if(checksum.responseCode!=200)throw UpdateHttp(checksum.responseCode)
    checksum.inputStream.bufferedReader().use{reader->
     val data=StringBuilder()
     while(true){
      val ch=reader.read()
      if(ch<0)break
      require(data.length<512)
      data.append(ch.toChar())
     }
     data.toString()
    }
   }finally{checksum.disconnect()}
  }
 }
 private fun fromApi(installed:Int):Release? {
  val conn=open("https://api.github.com/repos/$repo/releases/latest")
  val json=try{
   if(conn.responseCode!=200)throw UpdateHttp(conn.responseCode)
   JSONObject(conn.inputStream.bufferedReader().use{it.readText()})
  }finally{conn.disconnect()}
  val assets=json.getJSONArray("assets")
  val asset=(0 until assets.length()).map{assets.getJSONObject(it)}
   .singleOrNull{it.getString("name").matches(Regex("project-manager-pro-[0-9]+[.]apk"))} ?: error("APK выпуска отсутствует или неоднозначен")
  val code=asset.getString("name").substringAfterLast("-").substringBefore(".").toInt()
  if(code<=installed)return null
  val url=asset.getString("browser_download_url")
  require(url==apkUrl(code))
  val hash=asset.getString("digest")
  require(hash.matches(Regex("sha256:[a-f0-9]{64}"))){"Нет SHA-256"}
  return Release(code,url,hash.removePrefix("sha256:"))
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
  verifyUpdateHash(file,r.digest)
  val apk=pm.getPackageArchiveInfo(file.path,signingFlags()) ?: error("APK повреждён")
  require(apk.packageName==old.packageName&&version(apk)==r.code.toLong()){"Неверный пакет или версия"}
  val current=signer(old) ?: error("Неоднозначная подпись")
  require(signer(apk)==current){"Подпись отличается. Обновление отменено"}
 }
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
 @Synchronized fun prepare(context:Context,r:Release,report:(String)->Unit):File {
  requireReleaseMetadata(version(context.packageManager.getPackageInfo(context.packageName,0)),r)
  if(prepared?.release==r){
   val reused=runCatching{verifyPrepared(context)}.getOrNull()
   if(reused!=null)return reused
  }
  prepared=null
  return download(context,r,report).also{prepared=Prepared(it,r)}
 }
 private fun download(context:Context,r:Release,report:(String)->Unit={}):File {
  val dir=cacheDir(context)
  val file=File(dir,"${r.digest}.apk")
  // Only fully verified bytes are promoted; interrupted downloads cannot become ready.
  val part=File.createTempFile("update-",".part.apk",dir)
  val conn=try{open(r.url)}catch(e:Exception){part.delete();throw e}
  try {
   if(conn.responseCode!=200)throw UpdateHttp(conn.responseCode)
   val size=conn.contentLengthLong
   require(size<=MAX_UPDATE_BYTES){"Слишком большой APK"}
   var nextReport=0L
   conn.inputStream.use{input->part.outputStream().use{out->
    val buf=ByteArray(65536)
    var total=0L
    while(true){
     val n=input.read(buf)
     if(n<0)break
     total+=n;require(total<=MAX_UPDATE_BYTES){"Слишком большой APK"}
     out.write(buf,0,n)
     if(total>=nextReport || total==size){
      report(downloadStatus(total,size))
      nextReport=total+65536
     }
    }
    require(size<0 || total==size){"APK загружен не полностью"}
   }}
   report("Проверяю SHA-256 и подпись")
   verifyCandidate(context,part,r)
   Files.move(part.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
   return file
  }finally{part.delete();conn.disconnect()}
 }
}

class UpdateActivity:Activity(){
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  val pad=(24*resources.displayMetrics.density).toInt()
  val installed=packageManager.getPackageInfo(packageName,0).versionName
  val version=TextView(this).apply{text="Установлено · $installed";textSize=15f;setTextColor(ProTheme.muted)}
  val status=TextView(this).apply{textSize=17f;setTextColor(ProTheme.text);setPadding(0,pad,0,pad)}
  val action=Button(this).apply{
   isAllCaps=false
   ProTheme.button(this,true)
  }
  val releases=Button(this).apply{
   ProTheme.button(this)
   text="Открыть выпуски на GitHub";isAllCaps=false
   setOnClickListener{
    try{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(latestPage)))}
    catch(_:android.content.ActivityNotFoundException){status.text="Браузер недоступен"}
   }
  }
  setContentView(LinearLayout(this).apply{
   orientation=LinearLayout.VERTICAL;gravity=android.view.Gravity.CENTER_VERTICAL
   setBackgroundColor(ProTheme.bg);setPadding(pad,pad,pad,pad)
   ProTheme.header(this,"Обновление AutoClick Pro")
   addView(version,-1,-2);addView(status,-1,-2);addView(action);addView(releases)
  })
  val flow=InstallFlow(savedInstanceState?.getBoolean("permissionPending")==true)
  installer=flow
  fun advance(){
   if(checking||isFinishing||isDestroyed||!resumed)return
   checking=true;action.isEnabled=false;status.text="Повторно проверяю APK, подпись и SHA-256…"
   Thread{
    val verified=runCatching{Updates.verifyPrepared(applicationContext)}
    runOnUiThread{
     checking=false
     if(isFinishing||isDestroyed||!resumed)return@runOnUiThread
     action.isEnabled=true
     action.text="Установить обновление"
     if(verified.isFailure){
      val error=verified.exceptionOrNull()
      status.text=if(error is java.io.IOException)"APK недоступен. Повторите обновление на плашке." else updateFailure(error as? Exception ?: IllegalStateException())
      action.text="Закрыть";action.setOnClickListener{finish()}
      return@runOnUiThread
     }
     val file=verified.getOrNull()?.takeIf{it==Updates.ready()}
     // Recheck local automation on the main thread after the background verification.
     val busy=OverlayService.automationRunning||AutomationAccessibility.instance?.preparingSend==true||
      AutomationAccessibility.instance?.awaitingDelivery==true
     val step=flow.next(file!=null,packageManager.canRequestPackageInstalls(),busy)
     try{
      when(step){
       InstallStep.MISSING->{
        status.text="Файл недоступен. Повторите обновление на плашке."
        action.text="Закрыть";action.setOnClickListener{finish()}
       }
       InstallStep.BUSY->status.text="Остановите сессию перед установкой."
       InstallStep.PERMISSION->{
        status.text="Разрешите установку из этого источника и вернитесь в приложение."
        startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:$packageName")))
       }
       InstallStep.DENIED->status.text="Установка не разрешена. Нажмите кнопку, чтобы открыть настройки ещё раз."
       InstallStep.INSTALL->{
        val uri=FileProvider.getUriForFile(this,"$packageName.updates",requireNotNull(file))
        stopService(Intent(this,OverlayService::class.java))
        startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        finish()
       }
       InstallStep.DONE->return@runOnUiThread
      }
     }catch(_:Exception){flow.retry();status.text="Установщик недоступен. Повторите попытку."}
    }
   }.start()
  }
  status.text="Подготовка повторной проверки APK…"
  action.setOnClickListener{flow.retry();advance()}
  resumeInstall={advance()}
 }
 private var checking=false
 private var resumed=false
 private lateinit var installer:InstallFlow
 private lateinit var resumeInstall:()->Unit
 override fun onResume(){
  super.onResume();resumed=true
  if(!isFinishing)resumeInstall()
 }
 override fun onPause(){resumed=false;super.onPause()}
 override fun onSaveInstanceState(outState:Bundle){
  outState.putBoolean("permissionPending",installer.permissionPending)
  super.onSaveInstanceState(outState)
 }
}
