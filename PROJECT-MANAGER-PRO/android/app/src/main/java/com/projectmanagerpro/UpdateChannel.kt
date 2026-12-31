package com.projectmanagerpro

import java.io.IOException
import java.io.File
import java.security.MessageDigest
import java.net.URI

internal const val updateRepo="marcostavar24633-cyber/autoclick-pro-releases"
internal const val releasesPage="https://github.com/$updateRepo/releases"
internal const val updateApi="https://api.github.com/repos/$updateRepo"
internal fun assetUrl(id:Long)="$updateApi/releases/assets/$id"

internal fun validUpdateToken(token:String)=token.matches(Regex("github_pat_[A-Za-z0-9_]{20,1000}"))
internal class UpdateAccess:IOException()
internal class NoStableRelease:IOException()
internal data class PrivateAsset(val id:Long,val name:String,val size:Long,val digest:String,val state:String)
internal fun stableRelease(installed:Long,tag:String,draft:Boolean,prerelease:Boolean,assets:List<PrivateAsset>):Updates.Release? {
 require(!draft&&!prerelease){"Данные обновления не прошли проверку"}
 val code=tag.removePrefix("android-migration-").toIntOrNull()
 require(code!=null&&code>0&&tag=="android-migration-$code"){"Неверный пакет или версия"}
 if(code.toLong()<=installed)return null
 val asset=assets.singleOrNull{it.name=="autoclick-pro-$code.apk"} ?: error("APK выпуска отсутствует или неоднозначен")
 require(asset.state=="uploaded"&&asset.id>0&&asset.size in 1L..MAX_UPDATE_BYTES){"APK повреждён или слишком большой"}
 require(asset.digest.matches(Regex("sha256:[a-f0-9]{64}"))){"SHA-256 выпуска не прошёл проверку"}
 return Updates.Release(code,asset.id,asset.digest.removePrefix("sha256:"),asset.size)
}

// Redirect is accepted only from the fixed asset API and only to a GitHub download host.
// The second request is always anonymous; never forward Authorization.
internal fun downloadRedirect(location:String):String {
 val uri=URI(location)
 require(uri.scheme=="https"&&uri.host in setOf("release-assets.githubusercontent.com","objects.githubusercontent.com","github-releases.githubusercontent.com")&&
  uri.rawUserInfo==null&&(uri.port==-1||uri.port==443)&&uri.rawFragment==null&&!uri.rawPath.isNullOrEmpty())
 return uri.toASCIIString()
}

internal class UpdateHttp(val code:Int):IOException()

internal fun updateFailure(error:Exception):String=when(error){
 is UpdateAccess -> "Нет доступа к приватному каналу. Проверьте токен только для чтения."
 is NoStableRelease -> "Нет доступного стабильного выпуска. Тестовые версии — в приватном GitHub."
 is UpdateHttp -> "GitHub вернул HTTP ${error.code}. Повторите позже."
 is java.net.SocketTimeoutException -> "GitHub не ответил вовремя. Проверьте соединение."
 is javax.net.ssl.SSLException -> "Не удалось подтвердить защищённое соединение с GitHub."
 is IOException -> "Не удалось подключиться к GitHub. Проверьте интернет."
 is IllegalArgumentException, is IllegalStateException -> error.message?.takeIf{it.startsWith("APK") ||
   it.startsWith("SHA-256") || it.startsWith("Подпись") || it.startsWith("Неверный пакет") ||
   it.startsWith("Слишком большой") || it.startsWith("Неоднозначная подпись")} ?: "Данные обновления не прошли проверку."
 else -> "Не удалось проверить данные выпуска."
}

internal const val MAX_UPDATE_BYTES=100_000_000L
internal fun requireReleaseMetadata(installed:Long,release:Updates.Release){
 require(release.code>0&&release.code.toLong()>installed&&release.assetId>0&&release.size in 1L..MAX_UPDATE_BYTES){"Неверный пакет или версия"}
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
