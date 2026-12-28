/* Dependency-free unit fixture. It does NOT validate a browser's actual DOM. */
const assert = require("node:assert/strict");
const vm = require("node:vm");
const fs = require("node:fs");
const path = require("node:path");
const source = fs.readFileSync(path.resolve(__dirname,"../../shared/model-picker.js"),"utf8");
const INPUT = "#prompt-textarea,[data-testid='prompt-textarea']";
const BUTTON = "button,[role='button']", CONTROLS = BUTTON+",[role='menuitemradio'],[role='option']";
const MENUS = "[role='menu'],[role='listbox'],[role='dialog']";
function scenario(config={}) {
  const events={menu:0,option:0};
  let menuOpen=false, now=0, center=null;
  const location={origin:"https://chatgpt.com",pathname:"/c/test",href:"https://chatgpt.com/c/test"};
  function el(name="", attrs={}) {
    return {innerText:name,isConnected:true,disabled:false,
      getAttribute:k=>attrs[k]??null,closest:()=>null,matches:()=>false,
      getBoundingClientRect:()=>({left:0,top:0,width:20,height:20}),
      contains:h=>h===center,querySelector:()=>null,querySelectorAll:()=>[],
      setAttribute:(k,v)=>attrs[k]=v};
  }
  if(config.path) location.pathname=config.path;
  const input=el(config.draft || ""), opener=el("6.2 Sol Instant",{"aria-controls":"model-menu"});
  const instant=el("6.2 Sol Instant",{"aria-checked":"true"});
  const medium=el("6.2 Sol Средний"), high=el("6.2 Sol High"), menu=el();
  menu.id="model-menu";
  menu.querySelectorAll=s=>s===CONTROLS?(config.slider?[el("6.2 Sol")]:[instant,medium,...(config.highOption?[high]:[])]):[];
  opener.click=()=>{events.menu++;menuOpen=true;center=config.highTarget?high:medium;if(config.navigate)location.href+="2";};
  medium.click=()=>{events.option++;menuOpen=false;if(!config.unconfirmed)opener.innerText=medium.innerText;};
  high.click=()=>{events.option++;menuOpen=false;opener.innerText=high.innerText;};
  const composer=el();
  composer.querySelectorAll=s=>s===BUTTON?(config.duplicate?[opener,el("6.2 Sol Instant")]:[opener]):[];
  input.parentElement=composer;
  center=opener;
  const document={visibilityState:config.hidden?"hidden":"visible",hasFocus:()=>!config.noFocus && !(config.loseFocus && menuOpen),
    querySelectorAll:s=>s===INPUT?(config.noEditor?[]:[input]):s===MENUS?(menuOpen?[menu]:[]):config.busy?[el("Stop")]:[],
    elementFromPoint:()=>center,addEventListener(){},removeEventListener(){}};
  const context={PMProPickerConfig:{high:config.highEnabled===true},document,location,window:{addEventListener(){},removeEventListener(){}},
    getComputedStyle:()=>({visibility:"visible",display:"block"}),
    performance:{now:()=>now},setTimeout:f=>{now+=80;f();}};
  vm.createContext(context);
  vm.runInContext(source,context);
  return {picker:context.PMProModelPicker,events};
}
(async()=>{
  const tests=[
    [{},/Подтверждено: medium/,1,1],
    [{draft:"draft"},/Редактор содержит текст/,0,0],
    [{busy:true},/Ответ генерируется/,0,0],
    [{noEditor:true},/Редактор не распознан/,0,0],
    [{noFocus:true},/Чат не в фокусе/,0,0],
    [{loseFocus:true},/не подтверждены/,1,0],
    [{hidden:true},/Чат не виден/,0,0],
    [{path:"/"},/Не распознан адрес/,0,0],
    [{duplicate:true},/не распознана/,0,0],
    [{slider:true},/не подтверждены/,1,0],
    [{unconfirmed:true},/Результат не подтверждён/,1,1],
    [{navigate:true},/не подтверждены/,1,0]
  ];
  for (const [cfg,pattern,menu,option] of tests) {
    const {picker,events}=scenario(cfg);
    assert.match(await picker.choose("medium"),pattern);
    assert.deepEqual(events,{menu,option});
  }
  const {picker,events}=scenario();
  assert.match(await picker.choose("instant"),/Уже выбрана/);
  assert.deepEqual(events,{menu:0,option:0});
  const cancelled=scenario();
  assert.match(await cancelled.picker.choose("medium",()=>false),/Действие недоступно/);
  assert.deepEqual(cancelled.events,{menu:0,option:0});
  assert.equal(cancelled.picker.diagnose(),"DOM: меню=0; ползунки=0; варианты=0; модель=instant");
  assert.deepEqual(cancelled.events,{menu:0,option:0});
  let h=scenario({highEnabled:true,highOption:true,highTarget:true});
  assert.match(await h.picker.choose("high"),/Подтверждено: high/);assert.deepEqual(h.events,{menu:1,option:1});
  h=scenario({highEnabled:false,highOption:true,highTarget:true});
  assert.match(await h.picker.choose("high"),/Действие недоступно/);assert.deepEqual(h.events,{menu:0,option:0});
  h=scenario({highEnabled:true,highTarget:true});
  assert.match(await h.picker.choose("high"),/High не подтверждён/);assert.deepEqual(h.events,{menu:1,option:0});
  h=scenario({highEnabled:true,highTarget:true,slider:true});
  assert.match(await h.picker.choose("high"),/не подтверждены/);assert.deepEqual(h.events,{menu:1,option:0});
  console.log("PASS: 19 simulated decision/diagnostic cases (including 4 WebView High gates; not real browser)");
})().catch(err=>{console.error(err);process.exitCode=1;});

