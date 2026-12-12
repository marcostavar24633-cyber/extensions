package com.projectmanagerpro

private val sendNames=setOf("send","send message","send prompt","submit prompt","send a message",
 "отправить подсказку","отправить","отправить сообщение","отправить запрос","отправить промпт",
 "отправить задачу","submit task","send task")

fun sendName(label:String)=label.trim().lowercase() in sendNames

fun Composer.matchesInput(expected:String):Boolean {
 if(showingHint || expected.isBlank())return false
 return value==expected || (chrome && !expected.endsWith("\n") && value==expected+"\n")
}

fun sendReady(age:Long,controls:Int,enabled:Boolean):String?=when {
 controls>1->"Несколько кнопок отправки"
 age>=10000 && controls==0->"Текст введён. За 10 с кнопка отправки не найдена"
 age>=10000->"Текст введён. Кнопка не стала доступна за 10 с"
 !enabled || controls==0->"Ожидание кнопки отправки"
 else->null
}
