package com.projectmanagerpro

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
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
  connectTimeout=10000;readTimeout=20000
  setRequestProperty("User-Agent","ProjectManagerPro")
 }
 @Suppress("DEPRECATION")
 fun latest(context:Context):Release? {
  val conn=open("https://api.github.com/repos/$repo/releases/latest")
  val json=try{
   if(conn.responseCode==404)return null
   JSONObject(conn.inputStream.bufferedReader().use{it.readText()})
  }finally{conn.disconnect()}
  val assets=json.getJSONArray("assets")
  val asset=(0 until assets.length()).map{assets.getJSONObject(it)}
   .singleOrNull{it.getString("name").matches(Regex("project-manager-pro-[0-9]+[.]apk"))} ?: return null
  val code=asset.getString("name").substringAfterLast("-").substringBefore(".").toInt()
  if(code<=context.packageManager.getPackageInfo(context.packageName,0).versionCode)return null
  val url=asset.getString("browser_download_url")
  require(url.startsWith("https://github.com/$repo/releases/download/"))
  val hash=asset.getString("digest")
  require(hash.matches(Regex("sha256:[a-f0-9]{64}"))){"Нет SHA-256"}
  return Release(code,url,hash.removePrefix("sha256:"))
 }
 @Synchronized @Suppress("DEPRECATION")
 fun download(context:Context,r:Release):File {
  val file=File(File(context.cacheDir,"updates").apply{mkdirs()},"${r.digest}.apk")
  val md=MessageDigest.getInstance("SHA-256")
  val conn=open(r.url)
  try {
   conn.inputStream.use{input->file.outputStream().use{out->
    val buf=ByteArray(65536)
    var total=0L
    while(true){
     val n=input.read(buf)
     if(n<0)break
     total+=n;require(total<=100_000_000){"Слишком большой APK"}
     md.update(buf,0,n);out.write(buf,0,n)
    }
   }}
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
  val status=Button(this).apply{text="Проверка обновлений…";isEnabled=false}
  setContentView(status)
  Thread{
   try{
    val release=Updates.latest(this) ?: error("Новых опубликованных APK нет")
    runOnUiThread{status.text="Загрузка и проверка версии ${release.code}…"}
    val file=Updates.download(this,release)
    runOnUiThread{
     if(!isFinishing && !isDestroyed){
      status.text="Установить версию ${release.code}";status.isEnabled=true
      status.setOnClickListener{
       try{
        if(!packageManager.canRequestPackageInstalls()){
         startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:$packageName")))
        }else{
         stopService(Intent(this,OverlayService::class.java))
         val uri=FileProvider.getUriForFile(this,"$packageName.updates",file)
         startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
         finish()
        }
       }catch(e:Exception){status.text="Установщик недоступен"}
      }
     }
    }
   }catch(e:Exception){runOnUiThread{status.text=e.message ?: "Не удалось проверить обновление"}}
  }.start()
 }
}
