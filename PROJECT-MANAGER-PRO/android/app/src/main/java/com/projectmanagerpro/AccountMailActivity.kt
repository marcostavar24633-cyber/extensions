package com.projectmanagerpro

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.WindowManager
import android.widget.*

/** Private, explicit mailbox label editor; a Gmail launch never claims mailbox selection. */
class AccountMailActivity: Activity(){
 companion object { const val EXTRA_SLOT="account_slot" }
 private fun dp(value:Int)=(value*resources.displayMetrics.density+0.5f).toInt()
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
  val mail=AccountMailStore(this)
  val slots=AccountSwitchPolicy.Slot.values()
  val labels=mapOf(AccountSwitchPolicy.Slot.PWA to "1 · PWA",AccountSwitchPolicy.Slot.CHROME to "2 · Chrome",AccountSwitchPolicy.Slot.FIREFOX to "3 · Firefox")
  val column=LinearLayout(this).apply{
   orientation=LinearLayout.VERTICAL;setPadding(dp(16),dp(14),dp(16),dp(16));setBackgroundColor(ProTheme.bg)
   isFocusableInTouchMode=true
  }
  setContentView(ScrollView(this).apply{isFillViewport=true;addView(column)})
  column.addView(TextView(this).apply{text="Почта аккаунтов";textSize=22f;setTextColor(ProTheme.amber)},-1,-2)
  column.addView(TextView(this).apply{text="Адреса хранятся только на телефоне. В Gmail выберите нужный ящик вручную.";textSize=13f;setTextColor(ProTheme.muted)},-1,-2)
  val fields=linkedMapOf<AccountSwitchPolicy.Slot,EditText>()
  val radio=RadioGroup(this).apply{orientation=LinearLayout.HORIZONTAL}
  val ids=mutableMapOf<Int,AccountSwitchPolicy.Slot>()
  for(slot in slots){
   val option=RadioButton(this).apply{
    id=View.generateViewId();text=labels[slot];textSize=12f;minHeight=dp(48);setTextColor(ProTheme.text)
    buttonTintList=android.content.res.ColorStateList.valueOf(ProTheme.amber)
   }
   ids[option.id]=slot
   radio.addView(option,RadioGroup.LayoutParams(0,dp(48),1f))
  }
  column.addView(radio)
  for(slot in slots){
   column.addView(TextView(this).apply{text=labels[slot]+" · почта";setTextColor(ProTheme.muted);textSize=13f;setPadding(0,dp(8),0,0)})
   val field=EditText(this).apply{
    setSingleLine(true);inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
    setTextColor(ProTheme.text);setHintTextColor(ProTheme.muted);hint="example@gmail.com"
    setText(mail.address(slot));isSaveEnabled=false;importantForAutofill=View.IMPORTANT_FOR_AUTOFILL_NO
    background=ProTheme.box(ProTheme.raised,dp(10),ProTheme.line)
    setPadding(dp(10),0,dp(10),0);minHeight=dp(48);contentDescription=labels[slot]+" · адрес почты"
   }
   fields[slot]=field;column.addView(field,LinearLayout.LayoutParams(-1,dp(48)))
  }
  val status=TextView(this).apply{text=mail.statusReport();textSize=12f;setTextColor(ProTheme.muted);setPadding(0,dp(8),0,0)}
  fun addButton(label:String,primary:Boolean=false,onClick:()->Unit){
   column.addView(Button(this).apply{
    text=label;isAllCaps=false;minHeight=dp(48);minimumHeight=dp(48)
    setTextColor(if(primary)ProTheme.ink else ProTheme.amber)
    background=ProTheme.box(if(primary)ProTheme.amber else ProTheme.raised,dp(10),ProTheme.line)
    backgroundTintList=null;setOnClickListener{onClick()}
   },LinearLayout.LayoutParams(-1,dp(48)).apply{topMargin=dp(6)})
  }
  fun save():Boolean{
   val values=fields.mapValues{it.value.text.toString()}
   val invalid=values.keys.firstOrNull{AccountMailPolicy.normalize(values[it])==null}
   if(invalid!=null){fields[invalid]?.error="Проверьте формат адреса";status.text="Настройки не изменены";return false}
   if(!mail.save(values)){status.text="Не удалось сохранить адреса";return false}
   status.text=mail.statusReport()+" · сохранено";return true
  }
  val incoming=runCatching{AccountSwitchPolicy.Slot.valueOf(intent.getStringExtra(EXTRA_SLOT).orEmpty())}.getOrNull()
  ids.entries.firstOrNull{it.value==incoming}?.let{radio.check(it.key)}
  column.addView(status)
  addButton("Сохранить привязки"){save()}
  addButton("Сохранить и открыть Gmail",true){
   val selected=ids[radio.checkedRadioButtonId]
   if(selected==null){status.text="Выберите профиль";return@addButton}
   if(!save())return@addButton
   if(!AccountMailPolicy.configured(mail.address(selected))){status.text="Введите адрес выбранного профиля";return@addButton}
   Toast.makeText(this,"В Gmail выберите почту выбранного профиля вручную",Toast.LENGTH_LONG).show()
   if(mail.openGmail(selected)){finish()}else status.text="Gmail недоступен · проверьте установку"
  }
  addButton("Закрыть"){finish()}
  column.requestFocus()
 }
}
