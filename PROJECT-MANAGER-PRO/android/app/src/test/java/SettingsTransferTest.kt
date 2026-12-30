package com.projectmanagerpro

import org.junit.Test
import org.junit.Assert.*
import java.security.MessageDigest

class SettingsTransferTest {
 private fun sample()=SettingsTransfer.Backup(1,mapOf("size" to 85,"nativeAutoScroll" to true),
  listOf(SettingsTransfer.Profile("Основной",mapOf("command" to "Продолжай\nстрока | 🧪","interval" to 5,"quickVisible" to false)),
   SettingsTransfer.Profile("Второй",mapOf("quickLabel0" to "Проверка","quickCommand0" to "Статус","first" to ""))))
 private fun fails(block:()->Unit){try{block();fail("Accepted invalid backup")}catch(_:Exception){}}
 private fun signed(body:String):ByteArray {
  val h=MessageDigest.getInstance("SHA-256").digest(body.toByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)}
  return (body+"H|"+h+"\n").toByteArray()
 }
 @Test fun roundTrip(){val b=sample();assertEquals(b,SettingsTransfer.decode(SettingsTransfer.encode(b)))}
 @Test fun excludesSecretsBindingsAndControlState(){
  val map=mapOf("command" to "Продолжай","token" to "secret","lastPackage" to "com.android.chrome","pending" to "send","autoConfirm" to true,"autoBind" to true,"infinity" to true)
  assertEquals(mapOf("command" to "Продолжай"),SettingsTransfer.select(false,map))
  assertEquals(mapOf("size" to 80),SettingsTransfer.select(true,mapOf("size" to 80,"restorePanel" to true,"password" to "secret")))
  val restore=SettingsTransfer.restoredValues(sample().profiles[0])
  assertEquals(false,restore["autoConfirm"]);assertEquals(false,restore["autoBind"]);assertEquals(false,restore["infinity"]);assertEquals(true,restore["manualSend"])
  assertFalse(restore.containsKey("token"))
 }
 @Test fun corruptionAndUnsupportedFormatRejected(){
  val good=SettingsTransfer.encode(sample())
  fails{SettingsTransfer.decode(good.copyOf(good.size-10))}
  fails{SettingsTransfer.decode(good.clone().also{it[25]=(it[25].toInt() xor 1).toByte()})}
  fails{SettingsTransfer.decode(ByteArray(SettingsTransfer.MAX_BYTES+1))}
  fails{SettingsTransfer.decode(signed("AUTOCLICK-PRO-SETTINGS/2\nA|0|1\nP|0|QQ\n"))}
 }
 @Test fun invalidSettingsEvenWithValidChecksum(){
  val prefix="AUTOCLICK-PRO-SETTINGS/1\nA|0|1\nP|0|QQ\n"
  for(row in listOf("V|0|token|s|c2VjcmV0\n","V|0|interval|i|0\n","V|0|interval|s|NQ\n","V|0|interval|i|5\nV|0|interval|i|10\n","V|0|quickVisible|b|1\n","V|0|autoConfirm|b|true\n","V|0|command|s|_w\n"))
   fails{SettingsTransfer.decode(signed(prefix+row))}
  fails{SettingsTransfer.decode(signed("AUTOCLICK-PRO-SETTINGS/1\nA|0|2\nP|0|QQ\n"))}
 }
 @Test fun distinctNamesAndBoundedLength(){
  assertEquals(listOf("Основной (копия 2)","Новый"),SettingsTransfer.copyNames(listOf("основной","Основной (копия 1)"),listOf("Основной","Новый")))
  val name="А".repeat(48);val copy=SettingsTransfer.copyNames(listOf(name),listOf(name)).single()
  assertTrue(copy.length<=48);assertNotEquals(name,copy)
 }
}
