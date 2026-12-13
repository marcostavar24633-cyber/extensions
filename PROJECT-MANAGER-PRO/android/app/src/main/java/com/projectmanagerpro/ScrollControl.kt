package com.projectmanagerpro

object ScrollControl {
 private val labels=setOf("scroll to bottom","scroll to latest","jump to bottom","scroll down","scroll to end","scroll to latest message","перейти в конец","прокрутить вниз","в конец диалога","к последнему сообщению","прокрутить до конца","перейти к последнему сообщению","прокрутить в конец","прокрутка вниз","scroll to bottom of conversation","jump to latest message","перейти к концу диалога")
 private val arrowIds=setOf("scroll-to-bottom","scroll-to-bottom-button","scroll-to-latest","jump-to-bottom","conversation-scroll-to-bottom")
 fun matches(names:List<String>,id:String?):Boolean =
  id in arrowIds || names.any{it.lowercase(java.util.Locale.ROOT).trim().removeSuffix(", button").removeSuffix(", кнопка") in labels}
}
