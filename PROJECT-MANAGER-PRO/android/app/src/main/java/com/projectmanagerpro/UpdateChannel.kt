package com.projectmanagerpro

import java.io.IOException
import java.io.File
import java.security.MessageDigest
import java.net.URI

internal const val releasesPage="https://github.com/marcostavar24633-cyber/extensions/releases"
internal const val latestPage="$releasesPage/latest"

internal fun apkUrl(code:Int)="$releasesPage/download/android-$code/project-manager-pro-$code.apk"

internal class UpdateHttp(val code:Int):IOException()

internal fun updateFailure(error:Exception):String=when(error){
 is UpdateHttp -> "GitHub вернул HTTP ${error.code}. Повторите позже."
 is java.net.SocketTimeoutException -> "GitHub не ответил вовремя. Проверьте соединение."
 is javax.net.ssl.SSLException -> "Не удалось подтвердить защищённое соединение с GitHub."
 is IOException -> "Не удалось подключиться к GitHub. Проверьте интернет."
 is IllegalArgumentException, is IllegalStateException -> error.message?.takeIf{it.startsWith("APK") ||
   it.startsWith("SHA-256") || it.startsWith("Подпись") || it.startsWith("Неверный пакет") ||
   it.startsWith("Слишком большой") || it.startsWith("Неоднозначная подпись")} ?: "Данные обновления не прошли проверку."
 else -> "Не удалось проверить данные выпуска."
}

internal fun fallbackRelease(installed:Int,location:String,read:(String)->String):Updates.Release? {
 val link=URI(latestPage).resolve(location).toString()
 val code=link.removePrefix("$releasesPage/tag/android-").toIntOrNull()
 require(code!=null && code>0 && link=="$releasesPage/tag/android-$code")
 if(code<=installed)return null
 val url=apkUrl(code)
 val line=read("$url.sha256").trimEnd('\r','\n')
 val digest=line.substringBefore(" ")
 require(digest.matches(Regex("[a-f0-9]{64}")) && line=="$digest  project-manager-pro-$code.apk"){
  "SHA-256 выпуска не прошёл проверку"
 }
 return Updates.Release(code,url,digest)
}

internal fun resolveUpdate(api:()->Updates.Release?,web:()->Updates.Release?):Updates.Release? {
 return try{api()}catch(e:IOException){
  if(e is javax.net.ssl.SSLException)throw e
  web()
 }
}

internal const val MAX_UPDATE_BYTES=100_000_000L
internal fun requireReleaseMetadata(installed:Long,release:Updates.Release){
 require(release.code>0&&release.code.toLong()>installed&&release.url==apkUrl(release.code)){"Неверный пакет или версия"}
 require(release.digest.matches(Regex("[a-f0-9]{64}"))){"SHA-256 выпуска не прошёл проверку"}
}
internal fun verifyUpdateHash(file:File,expected:String){
 require(expected.matches(Regex("[a-f0-9]{64}"))){"SHA-256 выпуска не прошёл проверку"}
 require(file.isFile&&file.length() in 1L..MAX_UPDATE_BYTES){"APK повреждён или слишком большой"}
 val md=MessageDigest.getInstance("SHA-256")
 var total=0L
 file.inputStream().use{input->
  val buffer=ByteArray(65536)
  while(true){
   val n=input.read(buffer);if(n<0)break
   total+=n;require(total<=MAX_UPDATE_BYTES){"Слишком большой APK"}
   md.update(buffer,0,n)
  }
 }
 require(total>0&&total==file.length()){"APK изменился при проверке"}
 require(md.digest().joinToString(""){"%02x".format(it)}==expected){"SHA-256 не совпадает"}
}
internal fun downloadStatus(received:Long,size:Long):String {
 if(size<=0)return "Загружено ${received/1024} КБ"
 require(received<=size){"APK больше заявленного размера"}
 return "Загружено ${received*100/size}%"
}

internal enum class InstallStep { MISSING, BUSY, PERMISSION, DENIED, INSTALL, DONE }
internal class InstallFlow(pending:Boolean=false){
 var permissionPending=pending
  private set
 private var done=false
 fun retry(){done=false;permissionPending=false}
 fun next(verified:Boolean,allowed:Boolean,busy:Boolean):InstallStep {
  if(done)return InstallStep.DONE
  done=true
  if(!verified)return InstallStep.MISSING
  if(busy)return InstallStep.BUSY
  if(allowed)return InstallStep.INSTALL
  if(permissionPending)return InstallStep.DENIED
  permissionPending=true
  done=false
  return InstallStep.PERMISSION
 }
}
