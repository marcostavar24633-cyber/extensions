package com.projectmanagerpro

import java.net.URI

/** Explicit top-level origins, with no arbitrary intent URLs or credential transfer. */
internal object BrowserModelPolicy {
 const val home = "https://chatgpt.com/"
 private fun parsed(raw:String?):URI? = raw?.let { runCatching { URI(it) }.getOrNull() }
 fun origin(raw:String?):String? {
  val uri=parsed(raw) ?: return null
  if(uri.scheme!="https" || uri.rawUserInfo!=null || uri.port !in listOf(-1,443))return null
  val host=uri.host ?: return null
  if(host !in setOf("chatgpt.com","auth.openai.com"))return null
  // Reject ambiguous authority encoding, backslashes, trailing dots, and other ports.
  if(uri.rawAuthority!=host && uri.rawAuthority!="$host:443")return null
  return host
 }
 fun chat(raw:String?):Boolean = origin(raw)=="chatgpt.com"
 enum class Command(val wire:String,val quickIndex:Int?=null){
  INSTANT("instant"), MEDIUM("medium"), CHECK("check"),
  CONTINUE("continue",0), ACT("act",1), STATUS("status",2), VERIFY("verify",3), PLAN("plan",4),
  HANDOFF("handoff",5)
 }
 private val results=setOf(
  "Откройте активный чат ChatGPT.","Действие недоступно.","Нужен открытый чат с пустым редактором.",
  "Не распознан адрес открытого чата.","Чат не виден.","Чат не в фокусе.",
  "Редактор не распознан.","Редактор содержит текст.","Ответ генерируется.",
  "Кнопка выбора модели не распознана. Выберите вручную.","Уже выбрана: instant","Уже выбрана: medium",
  "Закройте открытое меню или освободите кнопку.","Действие отменено.",
  "Меню или обе точные метки не подтверждены. Выберите вручную.",
  "Выбор неоднозначен или перекрыт. Выберите вручную.",
  "Подтверждено: instant","Подтверждено: medium","Результат не подтверждён. Проверьте вручную.",
  "Выбор не подтверждён. Проверьте вручную.",
  "Редактор не распознан. Несколько полей.",
  "Команда не выполнена: действие не подтверждено.",
  "Повторное нажатие заблокировано. Дождитесь ответа.",
  "Команда отменена: редактор, вложение или меню требуют проверки.",
  "Команда отменена: редактор изменился.",
  "Вставка не подтверждена. Проверьте редактор.",
  "Команда оставлена в редакторе. Отправка не подтверждена; проверьте вручную.",
  "Команда передана кнопке отправки. Проверьте ответ в чате.",
  "Команда не подтверждена. Проверьте редактор и чат; повторной отправки нет."
 )
 private val diagnostic=Regex("DOM: меню=[0-9]{1,2}; ползунки=[0-9]{1,2}; варианты=[0-9]{1,2}; модель=(instant|medium|unknown)")
 fun safeStatus(s:String?):String?=s?.takeIf{it in results || diagnostic.matches(it)}
 private fun validKey(key:String):String=key.also{require(it.matches(Regex("__pmp_[0-9a-f]{32}")))}
 fun script(source:String,command:Command,key:String):String {
  validKey(key)
  return """(() => {
    if(window.top!==window || location.origin!=='https://chatgpt.com') return 'Откройте активный чат ChatGPT.';
    const globalThis = Object.create(null);
    $source
    const api=globalThis.PMProModelPicker;
    if('${command.wire}'==='check') return api.diagnose();
    const box={result:null,cancelled:false};
    window['$key']=box;
    const allowed=()=>!box.cancelled&&window['$key']===box;
    const run=${if(command.quickIndex!=null) "globalThis.PMProNativeQuick.sendNative(${command.quickIndex},allowed)" else "api.choose('${command.wire}',allowed)"};
    run
      .then(value=>{if(!box.cancelled)box.result=value;},()=>{box.result='${if(command.quickIndex!=null) "Команда не подтверждена. Проверьте редактор и чат; повторной отправки нет." else "Выбор не подтверждён. Проверьте вручную."}';});
    return 'pending';
   })()"""
 }
 fun scrollScript(source:String):String = """(() => {
    if(window.top!==window || location.origin!=='https://chatgpt.com') return 'scroll-inactive';
    const globalThis=Object.create(null);
    $source
    return globalThis.PMProChatScroll.jumpOnce();
   })()"""
 fun cancelScript(key:String):String {
  validKey(key)
  return "(() => { if(location.origin==='https://chatgpt.com' && window['$key']) {window['$key'].cancelled=true;delete window['$key'];} })()"
 }
 fun pollScript(key:String):String {
  validKey(key)
  return "(() => location.origin==='https://chatgpt.com' && typeof window['$key']?.result==='string' ? window['$key'].result : 'pending')()"
 }
}
