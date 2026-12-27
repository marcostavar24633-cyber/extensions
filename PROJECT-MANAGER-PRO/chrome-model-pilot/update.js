"use strict";
const $=id=>document.getElementById(id),current=chrome.runtime.getManifest().version,origin={origins:["https://api.github.com/*"]};
const host="com.autoclickpro.chrome_updater",nativePermission={permissions:["nativeMessaging","downloads"],origins:origin.origins};
$("current").textContent=current;
$("extension-id").textContent=chrome.runtime.id||"—";
let busy=false;
function working(on){busy=on;for(const id of ["auto","check","reload"])$(id).disabled=on;}
function showCandidate(result){
  $("available").textContent=result.version;$("ci").href=result.runUrl;$("ci").hidden=false;
  if(result.order>0){$("download").href=result.downloadUrl;$("download").hidden=false;}
  $("helper").href=result.runUrl;$("helper").hidden=false;
}
function reset(){for(const id of ["download","ci","helper"])$(id).hidden=true;$("available").textContent="—";}
function status(text){$("status").textContent=text;}
function msg(err){return typeof err?.message==="string"?err.message.slice(0,180):"Повторите позже.";}
const native=async m=>chrome.runtime.sendNativeMessage(host,m);
const codes={
  "binding-mismatch":"Папка не совпадает с привязанной.",
  "binding-or-version-mismatch":"Папка или установленная версия изменились.",
  "untrusted-ci":"Не подтверждён успешный CI.",
  "untrusted-artifact":"Не подтверждён архив GitHub.",
  "zip-digest":"Контрольная сумма архива не совпала.",
  "zip-files":"Состав архива не совпал.",
  "zip-size":"Размер архива не совпал.",
  "bad-download":"Архив отсутствует или не полностью скачан.",
  "replace-rolled-back":"Замена не завершилась. Предыдущие файлы восстановлены.",
  "rollback-incomplete":"Не удалось полностью восстановить файлы. Не перезагружайте расширение; проверьте резервную копию рядом с папкой.",
  "update-in-progress":"Другая установка уже выполняется.",
  "update-failed":"Обновлятор остановил операцию. Проверьте доступ к GitHub и папке."
};
function confirmed(reply){if(!reply?.ok)throw Error(codes[reply?.code]||"Обновлятор не подтвердил операцию.");return reply;}
async function readBinding(){
  const res=await fetch(chrome.runtime.getURL("autoclick-updater-binding.json"),{cache:"no-store"});
  if(!res.ok)throw Error("Сначала привяжите папку через Windows-обновлятор.");
  const marker=await res.json();
  if(marker?.extensionId!==chrome.runtime.id||!(/^[a-f0-9]{32}$/).test(marker?.binding||""))throw Error("Папка расширения не подтверждена.");
  return marker.binding;
}
async function download(result){
  if(!result.digest||!Number.isSafeInteger(result.runId)||!Number.isSafeInteger(result.artifactId))throw Error("Нет подтверждённой контрольной суммы.");
  const url="https://github.com/marcostavar24633-cyber/extensions/actions/runs/"+result.runId+"/artifacts/"+result.artifactId;
  if(result.downloadUrl!==url)throw Error("Адрес сборки не подтверждён.");
  const id=await chrome.downloads.download({url,filename:"AutoClickProUpdates/AutoClickPro-"+result.runId+"-"+result.artifactId+".zip",conflictAction:"uniquify"});
  for(let i=0;i<180;i++){
    const rows=await chrome.downloads.search({id});
    const item=rows?.[0];
    if(item?.state==="interrupted")throw Error("Скачивание прервано. Проверьте вход в GitHub.");
    if(item?.state==="complete"){
      if(item.url!==url||!["safe","accepted"].includes(item.danger)||item.exists===false||typeof item.filename!=="string")throw Error("Chrome не подтвердил безопасное скачивание.");
      return item.filename;
    }
    await new Promise(resolve=>setTimeout(resolve,1000));
  }
  throw Error("Скачивание не завершилось. Никакие файлы расширения не изменены.");
}
$("auto").addEventListener("click",async e=>{
  if(!e.isTrusted||busy)return;
  working(true);reset();
  try{
    const granted=await chrome.permissions.request(nativePermission);
    if(!granted){status("Разрешения не предоставлены. Доступно ручное обновление.");return;}
    let binding,local;
    try{binding=await readBinding();local=confirmed(await native({action:"status"}));}
    catch{status("Сначала запустите Windows-обновлятор и привяжите текущую папку. Затем перезагрузите расширение один раз.");return;}
    if(local.binding!==binding||local.version!==current)throw Error("Не совпадает папка или версия. Обновление отменено.");
    status("Проверка опубликованных результатов CI…");
    const result=await PMProUpdate.check(current);showCandidate(result);
    if(result.order<=0){status(result.order===0?"Установлена последняя подтверждённая версия.":"Понижение версии запрещено.");return;}
    status("Скачивание проверенного ZIP. Если GitHub запросит вход, завершите вход обычным способом.");
    const zipPath=await download(result);
    status("Проверка SHA-256, резервное копирование и установка…");
    const applied=confirmed(await native({action:"install",binding,current,runId:result.runId,artifactId:result.artifactId,zipPath}));
    if(applied.binding!==binding||applied.version!==result.version)throw Error("Версия после установки не подтверждена. Не перезагружайте расширение.");
    status("Версия "+applied.version+" установлена. Перезагрузка расширения…");
    chrome.runtime.reload();
  }catch(err){status("Обновление остановлено. "+msg(err));}
  finally{working(false);}
});
$("check").addEventListener("click",async e=>{
  if(!e.isTrusted||busy)return;
  working(true);reset();
  try{
    const granted=await chrome.permissions.request(origin);
    if(!granted){status("Доступ к GitHub не предоставлен. Расширение продолжает работать без проверки обновлений.");return;}
    status("Проверка опубликованных результатов CI…");
    const result=await PMProUpdate.check(current);showCandidate(result);
    if(result.order>0)status("Доступна новая тестовая сборка. Скачайте ZIP и замените файлы в прежней папке или нажмите «Обновить в один клик».");
    else status(result.order===0?"Установлена последняя подтверждённая тестовая версия.":"Установленная версия новее проверенного канала. Понижение не предлагается.");
  }catch(err){status("Не удалось проверить обновления. "+msg(err));}
  finally{working(false);}
});
$("reload").addEventListener("click",e=>{if(e.isTrusted&&!busy&&confirm("Файлы новой версии уже распакованы в прежнюю папку? Перезагрузить расширение?"))chrome.runtime.reload();});
