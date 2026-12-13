package com.projectmanagerpro

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.widget.*

class GitHubSettingsActivity:Activity(){
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  val prefs=getSharedPreferences("github_monitor",MODE_PRIVATE)
  val credentials=GitHubCredentialStore(this)
  val column=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(24,24,24,24)}
  fun field(h:String,v:String="")=EditText(this).apply{hint=h;setText(v);setSingleLine(true);column.addView(this)}
  val repo=field("owner/repository",prefs.getString("repository","") ?: "")
  val branch=field("Ветка",prefs.getString("branch","main") ?: "main")
  val token=field("Токен только для чтения").apply{inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD;isSaveEnabled=false}
  val status=TextView(this).apply{text="Contents: Read, Actions: Read. Токен вводится только здесь.";column.addView(this)}
  fun button(label:String,action:()->Unit)=Button(this).apply{text=label;setOnClickListener{action()};column.addView(this)}
  val enabled=Switch(this).apply{text="Мониторинг во время сеанса";isChecked=prefs.getBoolean("enabled",false);column.addView(this)}
  button("Сохранить"){
   val r=repo.text.toString().trim();val b=branch.text.toString().trim()
   if(!Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+").matches(r)||r.split('/').any{it=="."||it==".."}||b.isBlank()||b.length>255||b=="."||b==".."||b.any{it.isISOControl()}){status.text="Проверьте репозиторий и ветку";return@button}
   if(token.text.isNotEmpty()&&!credentials.save(token.text.toString())){status.text="Не удалось сохранить токен";return@button}
   token.text.clear();prefs.edit().putString("repository",r).putString("branch",b).putBoolean("enabled",enabled.isChecked).apply();status.text="Настройки сохранены"
  }
  button("Удалить токен"){token.text.clear();status.text=if(credentials.clear()){enabled.isChecked=false;prefs.edit().putBoolean("enabled",false).apply();"Токен удалён · мониторинг выключен"} else "Ошибка удаления"}
  button("Проверить подключение"){
   val r=prefs.getString("repository","") ?: "";val b=prefs.getString("branch","") ?: ""
   status.text="Проверка сохранённых настроек…"
   Thread{
    val result=GitHubProgressReader().read(r,b,credentials.read())
    runOnUiThread{if(!isFinishing&&!isDestroyed)status.text=if(result==null)"Данные недоступны. Проверьте настройки и права чтения." else "Подключено · SHA "+result.sha.take(12)}
   }.start()
  }
  setContentView(ScrollView(this).apply{addView(column)})
 }
}
