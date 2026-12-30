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
 fun conversation(raw:String?):Boolean=chat(raw)&&parsed(raw)?.rawPath?.matches(Regex("/(?:g/[^/]+/)?c/[a-zA-Z0-9-]+/?"))==true
 // Release gate: observation and explicit application only until real-device acceptance.
 const val AUTO_APPLY_VERIFIED=false
 enum class Command(val wire:String,val quickIndex:Int?=null){
  INSTANT("instant"), MEDIUM("medium"), HIGH("high"), CHECK("check"), REPORT("report"), READ_NEXT("read-next"), APPLY_NEXT("apply-next"),
  CONTINUE("continue",0), ACT("act",1), STATUS("status",2), VERIFY("verify",3), PLAN("plan",4),
  HANDOFF("handoff",5)
 }
 private val results=setOf(
  "Откройте активный чат ChatGPT.","Действие недоступно.","Нужен открытый чат с пустым редактором.",
  "Не распознан адрес открытого чата.","Чат не виден.","Чат не в фокусе.",
  "Редактор не распознан.","Редактор содержит текст.","Ответ генерируется.",
  "Кнопка выбора модели не распознана. Выберите вручную.","Уже выбрана: instant","Уже выбрана: medium","Уже выбрана: high",
  "Закройте открытое меню или освободите кнопку.","Действие отменено.",
  "Меню или обе точные метки не подтверждены. Выберите вручную.",
  "Выбор неоднозначен или перекрыт. Выберите вручную.",
  "Подтверждено: instant","Подтверждено: medium","Подтверждено: high","High не подтверждён: выберите вручную.","Результат не подтверждён. Проверьте вручную.",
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
 private val diagnostic=Regex("DOM: меню=[0-9]{1,2}; ползунки=[0-9]{1,2}; варианты=[0-9]{1,2}; модель=(instant|medium|high|unknown)")
 private val responseDiagnostic=Regex("RESPONSE: (inactive|waiting|generating|unconfirmed|completed); source=(none|semantic|manual|structure|assistant-only); reason=(assistant-panel-missing|assistant-panel-budget|assistant-panel-count|assistant-transcript-boundary|assistant-competing-panels|assistant-unconfirmed-tail|assistant-external-content|assistant-local-body-unconfirmed|assistant-generating|assistant-empty-body|ambiguous-main|ambiguous-order|ambiguous-semantic-turns|anchor-after-toolbar-text|anchor-assistant-body|anchor-body-overlap|anchor-budget|anchor-direct-pair-text|anchor-extra-pair-content|anchor-extra-transcript-row|anchor-inner-no-body|anchor-inner-not-repeated|anchor-inner-unbounded-text|anchor-inner-user-body|anchor-inner-user-endpoints|anchor-inner-user-overlap|anchor-lifted-after-toolbar|anchor-lifted-before-user|anchor-lifted-endpoints|anchor-lifted-no-text-box|anchor-lifted-not-repeated|anchor-lifted-overlap|anchor-missing|anchor-order-conflict|anchor-outside-pair-content|anchor-pair-boundary|anchor-pair-order|anchor-row-boundary|anchor-too-few-pairs|anchor-transcript-boundary|anchor-unbounded-text|anchor-user-body|anchor-user-overlap|assistant-action-anchor-missing|assistant-turn-not-visible|between|completion-marker-missing|directive-in-quote-code-or-control|grouped-transcript-ambiguous|no-confirmed-transcript|none|not-scanned|ok|other|structure-budget|tab-not-active|transcript-boundary-not-found|turn-role-not-recognized|unknown-sibling|unknown-streaming-tail); anchor=(ambiguous-main|ambiguous-order|ambiguous-semantic-turns|anchor-after-toolbar-text|anchor-assistant-body|anchor-body-overlap|anchor-budget|anchor-direct-pair-text|anchor-extra-pair-content|anchor-extra-transcript-row|anchor-inner-no-body|anchor-inner-not-repeated|anchor-inner-unbounded-text|anchor-inner-user-body|anchor-inner-user-endpoints|anchor-inner-user-overlap|anchor-lifted-after-toolbar|anchor-lifted-before-user|anchor-lifted-endpoints|anchor-lifted-no-text-box|anchor-lifted-not-repeated|anchor-lifted-overlap|anchor-missing|anchor-order-conflict|anchor-outside-pair-content|anchor-pair-boundary|anchor-pair-order|anchor-row-boundary|anchor-too-few-pairs|anchor-transcript-boundary|anchor-unbounded-text|anchor-user-body|anchor-user-overlap|assistant-action-anchor-missing|assistant-turn-not-visible|between|completion-marker-missing|directive-in-quote-code-or-control|grouped-transcript-ambiguous|no-confirmed-transcript|none|not-scanned|ok|other|structure-budget|tab-not-active|transcript-boundary-not-found|turn-role-not-recognized|unknown-sibling|unknown-streaming-tail); user=[01]; reply=[01]; complete=[01]; main=[0-9]{1,2}; article=[0-9]{1,2}; role=[0-9]{1,2}; copy=[0-9]{1,2}; edit=[0-9]{1,2}; stop=[0-9]{1,2}")
 fun safeReport(s:String?):String? {
  if(s==null||s.length>1200)return null
  val lines=s.split('\n')
  return s.takeIf{lines.size==2&&diagnostic.matches(lines[0])&&responseDiagnostic.matches(lines[1])}
 }
 private val nextStatuses=mapOf(
  "next-inactive" to "MODEL_NEXT: чат не активен",
  "next-no-transcript" to "MODEL_NEXT: сообщения не распознаны",
  "next-await-reply" to "MODEL_NEXT: ожидаю ответ",
  "next-generating" to "MODEL_NEXT: ответ генерируется",
  "next-unconfirmed" to "MODEL_NEXT: завершение не подтверждено",
  "next-composer-busy" to "MODEL_NEXT: редактор занят",
  "next-baseline" to "MODEL_NEXT: ожидаю новый запрос",
  "next-rebased" to "MODEL_NEXT: структура обновилась, ожидаю новый запрос",
  "next-no-new-request" to "MODEL_NEXT: новый запрос не подтверждён",
  "next-stabilizing" to "MODEL_NEXT: проверяю стабильность",
  "next-unsafe" to "MODEL_NEXT в цитате/коде: пропущен",
  "next-none" to "Ответ завершён; MODEL_NEXT отсутствует",
  "next-stop" to "MODEL_NEXT: STOP — остановлено наблюдение",
  "next-unsupported" to "MODEL_NEXT: режим не поддерживается",
  "next-instant" to "MODEL_NEXT: INSTANT — рекомендовано",
  "next-medium" to "MODEL_NEXT: MEDIUM — рекомендовано",
  "next-high" to "MODEL_NEXT: HIGH — рекомендовано"
 )
 fun safeStatus(s:String?):String?=s?.takeIf{it.length<=1200}?.let{value->value.takeIf{it in results || diagnostic.matches(it)} ?: safeReport(value) ?: nextStatuses[value]}
 private fun validKey(key:String):String=key.also{require(it.matches(Regex("__pmp_[0-9a-f]{32}")))}
 fun script(source:String,command:Command,key:String):String {
  validKey(key)
  return """(() => {
    if(window.top!==window || location.origin!=='https://chatgpt.com') return 'Откройте активный чат ChatGPT.';
    const globalThis = Object.create(null);
    globalThis.PMProPickerConfig=Object.freeze({high:true});
    $source
    const api=globalThis.PMProModelPicker;
    if('${command.wire}'==='check') return api.diagnose();
    if('${command.wire}'==='report')return globalThis.PMProWebViewNext.report(globalThis.PMProResponseWatcher,api);
    const box={result:null,cancelled:false};
    window['$key']=box;
    const allowed=()=>!box.cancelled&&window['$key']===box;
    const run=${when{
     command.quickIndex!=null -> "globalThis.PMProNativeQuick.sendNative(${command.quickIndex},allowed)"
     command==Command.READ_NEXT||command==Command.APPLY_NEXT -> "globalThis.PMProWebViewNext.manual(globalThis.PMProResponseWatcher,api,allowed,${command==Command.APPLY_NEXT})"
     else -> "api.choose('${command.wire}',allowed)"
    }};
    run
      .then(value=>{if(!box.cancelled)box.result=value;},()=>{box.result='${if(command.quickIndex!=null) "Команда не подтверждена. Проверьте редактор и чат; повторной отправки нет." else "Выбор не подтверждён. Проверьте вручную."}';});
    return 'pending';
   })()"""
 }
 fun nextSource(picker:String,recommendation:String,watcher:String,session:String)=
  "const module=undefined;\n$picker\n$recommendation\nconst PMProRecommendation=globalThis.PMProRecommendation;\n$watcher\n$session"
 fun installObservation(source:String,key:String,autoApply:Boolean=AUTO_APPLY_VERIFIED):String {
  validKey(key)
  return """(() => {
    if(window.top!==window||location.origin!=='https://chatgpt.com')return 'next-inactive';
    const globalThis=Object.create(null);
    globalThis.PMProPickerConfig=Object.freeze({high:true});
    $source
    const box={result:'next-baseline',cancelled:false,running:false};
    window['$key']=box;
    const allowed=()=>!box.cancelled&&window['$key']===box;
    const session=globalThis.PMProWebViewNext.createSession(globalThis.PMProResponseWatcher,globalThis.PMProModelPicker,allowed,$autoApply);
    box.step=()=>{
     if(!allowed()||box.running)return box.result;
     box.running=true;
     session.step().then(s=>{if(allowed())box.result=s;},()=>{box.result='next-unconfirmed';}).finally(()=>{box.running=false;});
     return box.result;
    };
    return 'next-baseline';
   })()"""
 }
 fun observationScript(key:String):String {
  validKey(key)
  return "(() => location.origin==='https://chatgpt.com' && typeof window['$key']?.step==='function' ? window['$key'].step() : 'next-missing')()"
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
