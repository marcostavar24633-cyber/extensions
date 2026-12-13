package com.projectmanagerpro

import org.junit.Test

class UpdateChannelTest {
 private val hash="a".repeat(64)
 private val tag="$releasesPage/tag/android-304"
 @Test fun failedApiUsesVerifiedChecksum(){
  for(code in listOf(403,404,429,503)){
   val r=resolveUpdate({throw UpdateHttp(code)}){
    fallbackRelease(302,tag){url->
     check(url==apkUrl(304)+".sha256")
     "$hash  project-manager-pro-304.apk\n"
    }
   }
   check(r==Updates.Release(304,apkUrl(304),hash))
  }
 }
 @Test fun noDowngradesOrUnneededRequests(){
  check(fallbackRelease(304,tag){error("unexpected")}==null)
  check(resolveUpdate({null},{error("unexpected")})==null)
 }
 @Test fun rejectUntrustedMetadata(){
  check(runCatching{fallbackRelease(302,"https://example.org/tag/android-304"){"$hash  project-manager-pro-304.apk"}}.isFailure)
  for(bad in listOf("$hash  wrong.apk","abc  project-manager-pro-304.apk","$hash  project-manager-pro-304.apk\nextra")){
   check(runCatching{fallbackRelease(302,tag){bad}}.isFailure)
  }
  check(runCatching{resolveUpdate({throw javax.net.ssl.SSLException("TLS")},{null})}.isFailure)
 }
 @Test fun neverShowRawNetworkUrl(){
  check("https" !in updateFailure(java.io.FileNotFoundException(latestPage)))
  check("403" in updateFailure(UpdateHttp(403)))
 }
 @Test fun downloadProgress(){
  check(downloadStatus(256,1024)=="Загружено 25%")
  check(downloadStatus(1024,1024)=="Загружено 100%")
  check(downloadStatus(2048,-1)=="Загружено 2 КБ")
  check(runCatching{downloadStatus(1025,1024)}.isFailure)
 }
}
