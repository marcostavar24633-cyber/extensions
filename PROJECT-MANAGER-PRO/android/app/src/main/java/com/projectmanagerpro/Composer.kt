package com.projectmanagerpro

private val hints=setOf("спросить chatgpt","ask chatgpt","ask anything","message chatgpt","спросите что-нибудь",
 "спросите о чём угодно","написать сообщение chatgpt","поручите что угодно",
 "запросите внесение дополнительных изменений","ask for follow-up changes","ask codex anything")

fun knownHint(value:String?)=value?.lowercase()?.trimEnd('.','…') in hints

data class Composer(val value:String,val hint:String?,val showingHint:Boolean,
 val chrome:Boolean,val selectionStart:Int,val selectionEnd:Int) {
 // contenteditable may expose a single line break or zero-width filler.
 private fun filler()=value.singleOrNull() in setOf('\n','\r','\u200B','\uFEFF','\u00A0','\u2028','\u2029')
 private fun kind()=when {
  filler()->"служебный U+"+value.single().code.toString(16).uppercase().padStart(4,'0')
  value==" "->"обычный пробел"
  else->"символов "+value.length
 }
 fun empty(disabledSend:Boolean):Boolean {
  if(value.isEmpty() || showingHint)return true
  // Chromium may expose placeholder text as the value. Never rely on wording alone.
  if(chrome && disabledSend && value=="\n" && selectionStart==1 && selectionEnd==1)return true
  if(!chrome || !disabledSend || selectionStart>0 || selectionEnd>0)return false
  if(filler())return selectionStart==0 && selectionEnd==0
  return knownHint(value) && (hint.isNullOrEmpty() || hint==value)
 }
 // Called only for a unique editor in the verified foreground window.
 // ChatGPT can show voice controls instead of Send until Chrome receives text.
 fun canPrepare(sends:Int,disabled:Boolean,knownComposer:Boolean):Boolean {
  if(sends==0 && chrome && value=="\n" && selectionStart==selectionEnd && selectionStart in 0..1)return true
  return (sends==1 || (sends==0 && knownComposer)) && empty(sends==1 && disabled)
 }
 // For the explicit read-only Chrome reply inspection, re-use the same
 // empty-field contract without relying on a placeholder being exposed.
 // The caller must identify the one live visible editor in the WebView.
 internal fun manualReplyWitness(editorCount:Int,sends:Int,disabledSend:Boolean,knownComposer:Boolean,insideWebView:Boolean):Boolean =
  chrome && editorCount==1 && insideWebView && canPrepare(sends,disabledSend,knownComposer)
 fun diagnostic()="${kind()}, подсказка ${showingHint || knownHint(hint) || knownHint(value)}, курсор $selectionStart/$selectionEnd"
}
