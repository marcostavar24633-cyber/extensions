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

/** A rollover is single-flight; navigation is not permission to send. */
class RolloverGuard {
 enum class Phase { IDLE, NAVIGATING, VERIFIED, FINISHED, BLOCKED }
 var phase=Phase.IDLE
  private set
 private var project=""
 private var oldChat=""
 private var context=""
 fun begin(limit:ConversationLimit,projectId:String,chatId:String,handoff:String?):Boolean {
  if(phase!=Phase.IDLE || limit!=ConversationLimit.LENGTH || projectId.isBlank() || chatId.isBlank() || handoff.isNullOrBlank())return false
  project=projectId;oldChat=chatId;context=handoff;phase=Phase.NAVIGATING
  return true
 }
 fun verify(projectId:String,chatId:String,emptyComposer:Boolean):Boolean {
  if(phase!=Phase.NAVIGATING)return false
  if(projectId!=project){phase=Phase.BLOCKED;return false}
  if(chatId.isBlank() || chatId==oldChat || !emptyComposer)return false
  phase=Phase.VERIFIED;return true
 }
 fun takeHandoff():String? {
  if(phase!=Phase.VERIFIED)return null
  phase=Phase.FINISHED
  return context.also{context=""}
 }
 fun cancel(){phase=Phase.BLOCKED;context=""}
}
