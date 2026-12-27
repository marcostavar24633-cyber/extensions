"use strict";
const $=id=>document.getElementById(id),current=chrome.runtime.getManifest().version,origin={origins:["https://api.github.com/*"]};
$("current").textContent=current;
$("check").addEventListener("click",async e=>{
  if(!e.isTrusted||$("check").disabled)return;
  $("check").disabled=true;$("download").hidden=true;$("ci").hidden=true;$("available").textContent="—";
  try{
    const granted=await chrome.permissions.request(origin);
    if(!granted){$("status").textContent="Доступ к GitHub не предоставлен. Расширение продолжает работать без проверки обновлений.";return;}
    $("status").textContent="Проверка опубликованных результатов CI…";
    const result=await PMProUpdate.check(current);
    $("available").textContent=result.version;
    $("ci").href=result.runUrl;$("ci").hidden=false;
    if(result.order>0){$("status").textContent="Доступна новая тестовая сборка. Скачайте ZIP и замените файлы в прежней папке."; $("download").href=result.downloadUrl;$("download").hidden=false;}
    else $("status").textContent=result.order===0?"Установлена последняя подтверждённая тестовая версия.":"Установленная версия новее проверенного канала. Понижение не предлагается.";
  }catch(err){$("status").textContent="Не удалось проверить обновления. "+(err?.message||"Повторите позже.");}
  finally{$("check").disabled=false;}
});
$("reload").addEventListener("click",e=>{if(e.isTrusted&&confirm("Файлы новой версии уже распакованы в прежнюю папку? Перезагрузить расширение?"))chrome.runtime.reload();});
