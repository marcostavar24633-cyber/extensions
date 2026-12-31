package com.projectmanagerpro

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class GitHubCredentialStore(context:Context, privateUpdates:Boolean=false) {
 private val prefs=context.getSharedPreferences(if(privateUpdates)"private_update_credentials" else "github_credentials",Context.MODE_PRIVATE)
 private val alias=if(privateUpdates)"autoclick_update_read_only_v1" else "github_read_only_v1"
 private fun key(create:Boolean):SecretKey? {
  val store=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
  (store.getKey(alias,null) as? SecretKey)?.let{return it}
  if(!create)return null
  return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{
   init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
  }.generateKey()
 }
 @Synchronized fun save(token:String):Boolean {
  if(token.isBlank() || token.length>1024 || token.any{it.isWhitespace()})return false
  return try {
   val cipher=Cipher.getInstance("AES/GCM/NoPadding")
   cipher.init(Cipher.ENCRYPT_MODE,key(true) ?: return false)
   val data=cipher.doFinal(token.toByteArray(Charsets.UTF_8))
   prefs.edit().putString("iv",Base64.encodeToString(cipher.iv,Base64.NO_WRAP))
    .putString("data",Base64.encodeToString(data,Base64.NO_WRAP)).commit()
  }catch(_:Exception){false}
 }
 @Synchronized fun read():String? {
  return try {
   val iv=prefs.getString("iv",null) ?: return null
   val data=prefs.getString("data",null) ?: return null
   val cipher=Cipher.getInstance("AES/GCM/NoPadding")
   cipher.init(Cipher.DECRYPT_MODE,key(false) ?: return null,GCMParameterSpec(128,Base64.decode(iv,Base64.NO_WRAP)))
   String(cipher.doFinal(Base64.decode(data,Base64.NO_WRAP)),Charsets.UTF_8)
  }catch(_:Exception){null}
 }
 @Synchronized fun clear():Boolean=prefs.edit().clear().commit()
}
