package com.projectmanagerpro

private val hints=setOf("ask anything","message chatgpt","спросите что-нибудь",
 "спросите о чём угодно","написать сообщение chatgpt","поручите что угодно",
 "запросите внесение дополнительных изменений","ask for follow-up changes","ask codex anything")

fun knownHint(value:String?)=value?.lowercase()?.trimEnd('.','…') in hints

data class Composer(val value:String,val hint:String?,val showingHint:Boolean,
 val chrome:Boolean,val selectionStart:Int,val selectionEnd:Int) {
 fun empty(disabledSend:Boolean):Boolean {
  if(value.isEmpty() || showingHint)return true
  // Chromium may expose placeholder text as the value. Never rely on wording alone.
  if(!chrome || !disabledSend || selectionStart>0 || selectionEnd>0)return false
  return knownHint(value) && (hint.isNullOrEmpty() || hint==value)
 }
 fun diagnostic()="символов ${value.length}, подсказка ${showingHint || knownHint(hint) || knownHint(value)}, курсор $selectionStart/$selectionEnd"
}
