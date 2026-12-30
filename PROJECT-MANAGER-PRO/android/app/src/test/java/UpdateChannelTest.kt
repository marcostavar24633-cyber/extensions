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
 @Test fun cachedHashIsRecomputedAfterTampering(){
  val file=java.io.File.createTempFile("verified-update-",".apk")
  try{
   val bytes="one verified test payload".toByteArray()
   val digest=java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
   file.writeBytes(bytes)
   verifyUpdateHash(file,digest)
   file.writeBytes(bytes.copyOf().apply{this[0]=(this[0].toInt() xor 1).toByte()})
   check(runCatching{verifyUpdateHash(file,digest)}.isFailure)
   file.writeBytes(byteArrayOf())
   check(runCatching{verifyUpdateHash(file,digest)}.isFailure)
   file.writeBytes(bytes)
   check(runCatching{verifyUpdateHash(file,"../bad")}.isFailure)
   java.io.RandomAccessFile(file,"rw").use{it.setLength(MAX_UPDATE_BYTES+1)}
   check(runCatching{verifyUpdateHash(file,digest)}.isFailure)
  }finally{file.delete()}
 }
 @Test fun preparedMetadataCannotChangeOriginOrVersion(){
  requireReleaseMetadata(688,Updates.Release(689,apkUrl(689),hash))
  for(r in listOf(
   Updates.Release(688,apkUrl(688),hash),Updates.Release(689,"https://evil.example/x.apk",hash),
   Updates.Release(690,apkUrl(689),hash),Updates.Release(690,apkUrl(690),"../bad")
  ))check(runCatching{requireReleaseMetadata(688,r)}.isFailure)
 }
}
