package com.projectmanagerpro

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import java.security.MessageDigest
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
  val installed=context.packageManager.getPackageInfo(context.packageName,0).versionCode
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
 @Synchronized @Suppress("DEPRECATION")
 fun download(context:Context,r:Release,report:(String)->Unit={}):File {
  val file=File(File(context.cacheDir,"updates").apply{mkdirs()},"${r.digest}.apk")
  val md=MessageDigest.getInstance("SHA-256")
  val conn=open(r.url)
  try {
   if(conn.responseCode!=200)throw UpdateHttp(conn.responseCode)
   val size=conn.contentLengthLong
   require(size<=100_000_000){"Слишком большой APK"}
   var nextReport=0L
   conn.inputStream.use{input->file.outputStream().use{out->
    val buf=ByteArray(65536)
    var total=0L
    while(true){
     val n=input.read(buf)
     if(n<0)break
     total+=n;require(total<=100_000_000){"Слишком большой APK"}
     md.update(buf,0,n);out.write(buf,0,n)
     if(total>=nextReport || total==size){
      report(downloadStatus(total,size))
      nextReport=total+65536
     }
    }
    require(size<0 || total==size){"APK загружен не полностью"}
   }}
   report("Проверяю SHA-256 и подпись")
   require(md.digest().joinToString(""){"%02x".format(it)}==r.digest){"SHA-256 не совпадает"}
   val pm=context.packageManager
   val old=pm.getPackageInfo(context.packageName,PackageManager.GET_SIGNATURES)
   val apk=pm.getPackageArchiveInfo(file.path,PackageManager.GET_SIGNATURES) ?: error("APK повреждён")
   require(apk.packageName==old.packageName && apk.versionCode==r.code && r.code>old.versionCode){"Неверный пакет или версия"}
   val signer=old.signatures?.singleOrNull() ?: error("Неоднозначная подпись")
   require(apk.signatures?.singleOrNull()==signer){"Подпись отличается. Обновление отменено"}
   return file
  }catch(e:Exception){file.delete();throw e}finally{conn.disconnect()}
 }
}

class UpdateActivity:Activity(){
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  val pad=(24*resources.displayMetrics.density).toInt()
  val installed=packageManager.getPackageInfo(packageName,0).versionName
  val title=TextView(this).apply{text="Обновление AutoClick Pro";textSize=23f;setTextColor(-1)}
  val version=TextView(this).apply{text="Установлено · $installed";textSize=15f;setTextColor(0xffcbd5e1.toInt())}
  val status=TextView(this).apply{textSize=18f;setTextColor(-1);setPadding(0,pad,0,pad)}
  val action=Button(this).apply{
   isAllCaps=false
   backgroundTintList=android.content.res.ColorStateList.valueOf(0xff136ca1.toInt())
   setTextColor(-1)
  }
  val releases=Button(this).apply{
   text="Открыть выпуски на GitHub";isAllCaps=false
   setOnClickListener{
    try{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(latestPage)))}
    catch(_:android.content.ActivityNotFoundException){status.text="Браузер недоступен"}
   }
  }
  setContentView(LinearLayout(this).apply{
   orientation=LinearLayout.VERTICAL;gravity=android.view.Gravity.CENTER_VERTICAL
   setBackgroundColor(0xff101827.toInt());setPadding(pad,pad,pad,pad)
   for(view in listOf(title,version,status,action,releases))addView(view,-1,-2)
  })
  fun checkNow(){
   action.isEnabled=false;action.text="Проверяю…"
   status.text="Получаю сведения о выпуске"
   Thread{
    try{
     val release=Updates.latest(this)
     if(release==null){
      runOnUiThread{status.text="Новых версий нет. Проверено в "+android.text.format.DateFormat.getTimeFormat(this).format(java.util.Date());action.text="Проверить ещё раз";action.isEnabled=true}
      return@Thread
     }
     runOnUiThread{status.text="Загрузка версии ${release.code}…";action.text="Подождите…" }
     val file=Updates.download(this,release){message->
      runOnUiThread{
       if(!isFinishing && !isDestroyed)status.text="Версия ${release.code} · $message"
      }
     }
     runOnUiThread{
      if(isFinishing || isDestroyed)return@runOnUiThread
      status.text="Версия ${release.code} готова. Подпись и SHA-256 проверены."
      action.text="Установить обновление";action.isEnabled=true
      action.setOnClickListener{
       try{
        if(!packageManager.canRequestPackageInstalls()){
         status.text="После разрешения установки вернитесь и нажмите «Установить обновление»."
         startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:$packageName")))
        }else{
         stopService(Intent(this,OverlayService::class.java))
         val uri=FileProvider.getUriForFile(this,"$packageName.updates",file)
         startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
         finish()
        }
       }catch(_:Exception){status.text="Установщик недоступен"}
      }
     }
    }catch(e:Exception){
     runOnUiThread{status.text=updateFailure(e);action.text="Повторить проверку";action.isEnabled=true}
    }
   }.start()
  }
  action.setOnClickListener{checkNow()}
  checkNow()
 }
}
