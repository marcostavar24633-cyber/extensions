package com.projectmanagerpro
class AntiStuckEngine {
 data class Decision(val command:String?=null,val stop:String?=null,val note:String="")
 private var previous:String?=null
 private var repeats=0
 private var interventions=0
 fun reset(){previous=null;repeats=0;interventions=0}
 fun evaluate(response:String?,threshold:Int):Decision{
  if(response.isNullOrBlank())return Decision(note="Ответ недоступен для анализа")
  val normalized=response.lowercase(java.util.Locale.ROOT).replace(Regex("\\s+")," ").trim()
  if(normalized==previous)repeats++ else repeats=0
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
