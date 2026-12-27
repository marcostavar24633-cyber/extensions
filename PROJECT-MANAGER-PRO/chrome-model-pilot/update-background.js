"use strict";
chrome.runtime.onMessage.addListener((message,sender,respond)=>{
  if(message?.type!=="open-update-page"||Object.keys(message).length!==1||sender.id!==chrome.runtime.id||sender.frameId!==0)return false;
  try{if(new URL(sender.url).origin!=="https://chatgpt.com")return false;}catch{return false;}
  chrome.runtime.openOptionsPage().then(()=>respond({ok:true}),()=>respond({ok:false}));
  return true;
});
chrome.action.onClicked.addListener(()=>{void chrome.runtime.openOptionsPage();});
