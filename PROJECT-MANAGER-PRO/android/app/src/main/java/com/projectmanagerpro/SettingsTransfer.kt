package com.projectmanagerpro

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale

/** Versioned, bounded, offline transfer. No arbitrary preference files or credentials. */
internal object SettingsTransfer {
 const val MAX_BYTES=2*1024*1024
 const val MAX_PROFILES=32
 private const val HEADER="AUTOCLICK-PRO-SETTINGS/1"
 data class Profile(val name:String,val values:Map<String,Any>)
 data class Backup(val active:Int,val panel:Map<String,Any>,val profiles:List<Profile>)

 private val panelBools=setOf("nativeAutoScroll","nativeAutoModel","autoCollapse","keepPanelUnfocused","snapEdge")
 private val panelInts=mapOf("size" to 70..130,"opacity" to 20..100,"x" to 0..100000,"y" to 0..100000)
 private val profileBools=setOf("quickVisible","strict","antiStuck")
 private val profileInts=mapOf("interval" to 1..3600,"maxIterations" to 1..1000,"cycleSeconds" to 1..3600,
  "ciWaitSeconds" to 0..3600,"stallLimit" to 1..20,"repeatThreshold" to 2..5,
  "sendPollMs" to 250..2000,"quickPollMs" to 250..2000)
 private val profileStrings=mapOf("command" to 16000,"first" to 16000,"second" to 16000,"presets" to 320000)+
  Recovery.keys.associate{"recovery_"+it to 16000}+
  QuickCommands.presets.indices.associate{"quickLabel$it" to 24}+
  QuickCommands.presets.indices.associate{"quickCommand$it" to 16000}
 private fun validKey(panel:Boolean,k:String)=if(panel)k in panelBools||k in panelInts else k in profileBools||k in profileInts||k in profileStrings
 private fun validValue(panel:Boolean,k:String,v:Any):Boolean {
  val ints=if(panel)panelInts else profileInts
  if(k in ints)return v is Int && v in ints.getValue(k) && (k !in setOf("sendPollMs","quickPollMs")||v%250==0)
  if(k in (if(panel)panelBools else profileBools))return v is Boolean
  if(panel||k !in profileStrings||v !is String||v.length>profileStrings.getValue(k))return false
  if(v.any{it=='\u0000'})return false
  if(k.startsWith("quickLabel"))return v.isNotBlank()&&!v.any{it.isISOControl()}
  if(k.startsWith("quickCommand")||k=="command")return v.isNotBlank()
  return true
 }
 fun select(panel:Boolean,all:Map<String,*>):Map<String,Any> {
  val selected=linkedMapOf<String,Any>()
  for((k,v) in all)if(validKey(panel,k)){
   require(v!=null&&validValue(panel,k,v))
   selected[k]=v
  }
  return selected
 }
 private fun validate(b:Backup){
  require(b.profiles.size in 1..MAX_PROFILES && b.active in b.profiles.indices)
  require(b.profiles.map{it.name.lowercase(Locale.ROOT)}.distinct().size==b.profiles.size)
  fun checkMap(panel:Boolean,m:Map<String,Any>){require(m.all{(k,v)->validKey(panel,k)&&validValue(panel,k,v)})}
  checkMap(true,b.panel)
  for(p in b.profiles){
   require(p.name.length in 1..48 && p.name.isNotBlank() && p.name==p.name.trim() && !p.name.any{it.isISOControl()})
   checkMap(false,p.values)
  }
 }
 private fun b64(s:String)=Base64.getUrlEncoder().withoutPadding().encodeToString(s.toByteArray(Charsets.UTF_8))
 private fun un64(s:String):String {
  val bytes=Base64.getUrlDecoder().decode(s)
  require(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)==s)
  return utf8(bytes)
 }
 private fun utf8(bytes:ByteArray)=Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
  .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
 private fun digest(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){b->"%02x".format(Locale.ROOT,b.toInt() and 255)}
 private fun row(scope:String,k:String,v:Any):String {
  val type=when(v){is Boolean->"b";is Int->"i";is String->"s";else->error("Unsupported setting")}
  val payload=if(v is String)b64(v) else v.toString()
  return "$scope|$k|$type|$payload\n"
 }
 fun encode(b:Backup):ByteArray {
  validate(b)
  val result=buildString{
   append(HEADER).append('\n').append("A|").append(b.active).append('|').append(b.profiles.size).append('\n')
   b.panel.toSortedMap().forEach{(k,v)->append(row("G",k,v))}
   b.profiles.forEachIndexed{i,p->
    append("P|").append(i).append('|').append(b64(p.name)).append('\n')
    p.values.toSortedMap().forEach{(k,v)->append(row("V|$i",k,v))}
   }
  }.toByteArray(Charsets.UTF_8)
  val complete=result+("H|"+digest(result)+"\n").toByteArray(Charsets.UTF_8)
  require(complete.size<=MAX_BYTES)
  return complete
 }
 fun decode(bytes:ByteArray):Backup {
  require(bytes.size in 1..MAX_BYTES)
  val lines=utf8(bytes).split('\n')
  require(lines.size in 5..2000 && lines.first()==HEADER && lines.last().isEmpty())
  val footer=lines[lines.lastIndex-1].split('|')
  val body=(lines.subList(0,lines.lastIndex-1).joinToString("\n")+"\n").toByteArray(Charsets.UTF_8)
  require(footer.size==2&&footer[0]=="H"&&footer[1]==digest(body))
  val a=lines[1].split('|');require(a.size==3&&a[0]=="A")
  val count=a[2].toIntOrNull()?:error("Invalid count")
  require(count in 1..MAX_PROFILES)
  val active=a[1].toIntOrNull()?:error("Invalid active")
  val panel=linkedMapOf<String,Any>()
  val profiles=mutableListOf<Pair<String,MutableMap<String,Any>>>()
  fun entry(parts:List<String>,offset:Int,isPanel:Boolean,target:MutableMap<String,Any>){
   require(parts.size==offset+3)
   val k=parts[offset];val type=parts[offset+1];val raw=parts[offset+2]
   require(validKey(isPanel,k)&&k !in target)
   val v:Any=when(type){
    "b"->when(raw){"true"->true;"false"->false;else->error("Invalid boolean")}
    "i"->raw.toIntOrNull()?:error("Invalid integer")
    "s"->un64(raw)
    else->error("Invalid type")
   }
   require(validValue(isPanel,k,v));target[k]=v
  }
  for(line in lines.subList(2,lines.lastIndex-1)){
   val p=line.split('|')
   when(p[0]){
    "G"->{require(profiles.isEmpty());entry(p,1,true,panel)}
    "P"->{require(p.size==3&&profiles.size<MAX_PROFILES&&p[1].toIntOrNull()==profiles.size);profiles.add(un64(p[2]) to linkedMapOf())}
    "V"->{require(profiles.isNotEmpty()&&p.size==5&&p[1].toIntOrNull()==profiles.lastIndex);entry(p,2,false,profiles.last().second)}
    else->error("Unknown section")
   }
  }
  require(profiles.size==count)
  return Backup(active,panel,profiles.map{Profile(it.first,it.second.toMap())}).also(::validate)
 }
 /** Imports never reuse IDs or overwrite profiles. Names remain unique and bounded. */
 fun copyNames(existing:Collection<String>,incoming:List<String>):List<String>{
  val used=existing.map{it.lowercase(Locale.ROOT)}.toMutableSet()
  return incoming.map{name->
   var candidate=name
   var n=1
   while(!used.add(candidate.lowercase(Locale.ROOT))){
    val suffix=" (копия $n)"
    candidate=name.take(48-suffix.length).trimEnd()+suffix
    n++
   }
   candidate
  }
 }
 /** Runtime/permissions/credentials are never transferred. Explicit review is required. */
 fun restoredValues(p:Profile):Map<String,Any> = p.values+mapOf(
  "autoBind" to false,"autoConfirm" to false,"manualSend" to true,"shortcut" to false,"infinity" to false)
}
