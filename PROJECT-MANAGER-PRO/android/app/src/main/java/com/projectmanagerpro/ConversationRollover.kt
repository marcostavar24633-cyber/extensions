package com.projectmanagerpro

enum class ConversationLimit { NONE, LENGTH, USAGE }
object ConversationRollover {
 fun classify(systemNotice:String):ConversationLimit {
  val s=systemNotice.lowercase(java.util.Locale.ROOT).replace(Regex("\\s+")," ").trim()
  if(listOf("usage limit","rate limit","message limit","лимит сообщений","лимит использования","попробуйте позже").any{s.contains(it)})return ConversationLimit.USAGE
  if(listOf("maximum length for this conversation","maximum conversation length","conversation has reached its maximum length","достигнута максимальная длина этого диалога","достигнута максимальная длина разговора","максимальная длина этого чата").any{s.contains(it)})return ConversationLimit.LENGTH
  return ConversationLimit.NONE
 }
 fun handoff(project:String,repository:String,task:String,verifiedSummary:String):String? {
  if(project.isBlank() || task.isBlank() || verifiedSummary.isBlank())return null
  return "Продолжи работу в том же проекте: "+project+"\nРепозиторий: "+repository+"\nТекущая задача: "+task+"\nПоследний доступный контекст (проверь актуальность):\n"+verifiedSummary+"\nПроверь состояние проекта перед изменениями. Не повторяй уже выполненную работу."
 }
}
