package com.projectmanagerpro

private val sendNames=setOf("send","send message","send prompt","submit prompt","send a message",
 "отправить подсказку","отправить","отправить сообщение","отправить запрос","отправить промпт",
 "отправить задачу","submit task","send task","send follow-up","send follow-up message",
 "отправить уточнение","отправить последующее сообщение","отправить команду","send command",
 "send request","send to chatgpt","отправить в chatgpt")

private val spacing=Regex("[\\s\u00a0\u202f]+")
fun sendName(label:String):Boolean {
 val name=label.lowercase().replace(spacing," ").trim().removeSuffix(" (enter)").removeSuffix(" (ввод)")
 return name in sendNames
}

fun Composer.matchesInput(expected:String):Boolean {
 if(showingHint || expected.isBlank())return false
 return value==expected || (chrome && !expected.endsWith("\n") && value==expected+"\n" &&
  selectionStart<=expected.length && selectionEnd<=expected.length)
}

fun sendReady(age:Long,controls:Int,enabled:Boolean):String?=when {
 controls>1->"Несколько кнопок отправки"
 age>=10000 && controls==0->"Текст введён. За 10 с кнопка отправки не найдена"
 age>=10000->"Текст введён. Кнопка не стала доступна за 10 с"
 !enabled || controls==0->"Ожидание кнопки отправки"
 else->null
}

// A successful ACTION_CLICK only acknowledges the Android action.
enum class Receipt { WAIT_TEXT, WAIT_RESPONSE, CONFIRMED, TIMEOUT_TEXT, TIMEOUT_RESPONSE }
fun receipt(age:Long,commandPresent:Boolean,generating:Boolean):Receipt=when {
 age>=20000 && commandPresent->Receipt.TIMEOUT_TEXT
 age>=20000->Receipt.TIMEOUT_RESPONSE
 commandPresent->Receipt.WAIT_TEXT
 generating->Receipt.CONFIRMED
 else->Receipt.WAIT_RESPONSE
}

// An editor offering a newline, Done, Go or a custom action is not a Send control.
internal fun explicitSend(pkg:String?,options:Int,customId:Int):Boolean {
 return pkg=="com.android.chrome" && customId==0 &&
  options and android.view.inputmethod.EditorInfo.IME_MASK_ACTION == android.view.inputmethod.EditorInfo.IME_ACTION_SEND &&
  options and android.view.inputmethod.EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0
}

internal fun editorOnlyAllowed(age:Long,controls:Int,focused:Boolean,shortcut:Boolean,
                               imeSend:Boolean,namedAction:Boolean):Boolean =
 age in 1500L until 10000L && controls==0 && focused && !shortcut && (imeSend || namedAction)
