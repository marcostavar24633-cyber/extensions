package com.projectmanagerpro

import org.junit.Test

class UpdateChannelTest {
 private val hash="a".repeat(64)
 private fun asset(code:Int=713,id:Long=42,size:Long=1024,digest:String="sha256:$hash",state:String="uploaded")=PrivateAsset(id,"autoclick-pro-$code.apk",size,digest,state)
 @Test fun stablePrivateMetadata(){
  check(stableRelease(712,"android-migration-713",false,false,listOf(asset()))==Updates.Release(713,42,hash,1024))
  check(stableRelease(713,"android-migration-713",false,false,listOf(asset()))==null)
  check(stableRelease(714,"android-migration-713",false,false,listOf(asset()))==null)
  check(assetUrl(42)=="https://api.github.com/repos/marcostavar24633-cyber/autoclick-pro-releases/releases/assets/42")
 }
 @Test fun rejectsDraftPrereleaseWrongTagAndAssets(){
  fun reject(tag:String="android-migration-713",draft:Boolean=false,pre:Boolean=false,assets:List<PrivateAsset> = listOf(asset())){
   check(runCatching{stableRelease(712,tag,draft,pre,assets)}.isFailure)
  }
  reject(draft=true);reject(pre=true);reject(tag="android-713");reject(tag="android-migration-0713")
  reject(assets=listOf(asset(712)));reject(assets=listOf(asset(),asset()))
  reject(assets=listOf(asset(id=0)));reject(assets=listOf(asset(size=0)));reject(assets=listOf(asset(size=MAX_UPDATE_BYTES+1)))
  reject(assets=listOf(asset(digest="sha256:abc")));reject(assets=listOf(asset(state="new")))
 }
 @Test fun redirectsAreRestricted(){
  check(downloadRedirect("https://release-assets.githubusercontent.com/a?test=value").startsWith("https://release-assets.githubusercontent.com/"))
  for(url in listOf("https://evil.example/x","http://release-assets.githubusercontent.com/x","https://release-assets.githubusercontent.com.evil.example/a","https://evil@release-assets.githubusercontent.com/a","https://release-assets.githubusercontent.com:8443/a","https://release-assets.githubusercontent.com/a#x","/a","https://api.github.com/repos/other")){
   check(runCatching{downloadRedirect(url)}.isFailure)
  }
 }
 @Test fun credentialShapeAndFailureMessages(){
  check(validUpdateToken("github_pat_"+"a".repeat(30)))
  check(!validUpdateToken(""));check(!validUpdateToken("ghp_"+"a".repeat(30)))
  check(!validUpdateToken("github_pat_"+"a".repeat(30)+"\n"))
  check("https" !in updateFailure(java.io.FileNotFoundException(releasesPage)))
  check("доступ" in updateFailure(UpdateAccess()))
  check("стабильного" in updateFailure(NoStableRelease()))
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
 @Test fun preparedMetadataCannotChangeAssetOrVersion(){
  requireReleaseMetadata(712,Updates.Release(713,42,hash,1024))
  for(r in listOf(
   Updates.Release(712,42,hash,1024),Updates.Release(713,0,hash,1024),
   Updates.Release(713,42,"../bad",1024),Updates.Release(713,42,hash,0)
  ))check(runCatching{requireReleaseMetadata(712,r)}.isFailure)
 }
}
