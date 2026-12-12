package com.projectmanagerpro
class AntiStuckEngine {
 data class Decision(val command:String?=null,val stop:String?=null,val note:String="")
 private var previous:String?=null
 private var repeats=0
 private var interventions=0
 fun reset(){previous=null;repeats=0;interventions=0}
 fun evaluate(response:String?,threshold:Int,autoConfirm:Boolean=false):Decision{
  if(response.isNullOrBlank())return Decision(note="Ответ недоступен для анализа")
  val normalized=response.lowercase(java.util.Locale.ROOT).replace(Regex("\\s+")," ").trim()
  val question=normalized
  if(normalized.contains("требуется подтверждение пользователя")||normalized.contains("требуется вмешательство пользователя")||normalized.contains("требуется ваше подтверждение")||normalized.contains("requires your confirmation"))return Decision(stop="Антитупик: требуется подтверждение пользователя")
  if(autoConfirm && question in setOf("продолжить разработку?","продолжать работу?","перейти к следующему этапу?","продолжить?")){
   if(previous==normalized)return Decision(stop="Повторный запрос подтверждения: нужна проверка")
   previous=normalized
   return Decision(command="Да, продолжай",note="Автоподтверждение продолжения")
  }
  val old=previous
  fun words(text:String)=Regex("[\\p{L}\\p{N}]+").findAll(text).map{it.value}.filter{it.length>2}.toSet()
  val a=words(normalized);val z=old?.let{words(it)} ?: emptySet()
  val similar=old!=null&&(normalized==old||(a.size>=12&&z.size>=12&&a.intersect(z).size.toDouble()/a.union(z).size>=0.88))
  if(similar)repeats++ else repeats=0
  if(normalized.contains("требуется вмешательство пользователя")||normalized.contains("требуется ваше подтверждение")||normalized.contains("requires your confirmation"))return Decision(stop="Антитупик: требуется подтверждение пользователя")
  previous=normalized
  if(repeats<threshold.coerceIn(2,5)-1)return Decision()
  repeats=0
  interventions++
  return when(interventions){
   1->Decision(command="Проверь фактический прогресс. Если текущая задача заблокирована, выбери другую доступную незавершённую задачу. Не обходи ограничения.",note="Антитупик: проверка прогресса")
   2->Decision(command="Проанализируй причину повторения результата и предложи другой безопасный подход. Если требуется моё участие, явно сообщи об этом.",note="Антитупик: смена подхода")
   else->Decision(stop="Антитупик: повторный застой, нужна проверка")
  }
 }
}
