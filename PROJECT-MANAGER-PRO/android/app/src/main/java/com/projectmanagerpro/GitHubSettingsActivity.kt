package com.projectmanagerpro

import android.app.Activity
import android.content.*
import android.os.Bundle
import android.text.InputType
import android.widget.*

class GitHubSettingsActivity:Activity(){
 private var ticket=0
 override fun onCreate(savedInstanceState:Bundle?){
  super.onCreate(savedInstanceState)
  window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
  val projects=Projects(this)
  val create=intent.getBooleanExtra("create",false)
  val prefs=projects.settings("github_monitor")
  val credentials=GitHubCredentialStore(this)
  val column=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(32,40,32,32)}
  fun title(label:String)=TextView(this).apply{text=label;textSize=18f;column.addView(this)}
  fun field(h:String,v:String="")=EditText(this).apply{hint=h;setText(v);setSingleLine(true);column.addView(this)}
  fun button(label:String,action:()->Unit)=Button(this).apply{text=label;isAllCaps=false;setOnClickListener{action()};column.addView(this)}
  title(if(create)"Новый проект" else "Проект · "+projects.name)
  val name=field("Название проекта",if(create)"" else projects.name)
  title("GitHub · необязательно")
  val repo=field("owner/repository",if(create)"" else prefs.getString("repository","").orEmpty())
  val branch=field("Ветка",if(create)"main" else prefs.getString("branch","main").orEmpty())
  val enabled=Switch(this).apply{text="Мониторинг во время сеанса";isChecked=!create && prefs.getBoolean("enabled",false);column.addView(this)}
  title("Общий токен для всех проектов")
  val token=field("Оставьте пустым, чтобы сохранить текущий").apply{
   inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
   isSaveEnabled=false;importantForAutofill=android.view.View.IMPORTANT_FOR_AUTOFILL_NO
  }
  val status=TextView(this).apply{text="Выдайте доступ к выбранным репозиториям. Contents и Actions — только чтение.";column.addView(this)}
  var report=""
  val copy=button("Скопировать результат проверки"){
   getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("GitHub",report))
   Toast.makeText(this,"Результат скопирован",Toast.LENGTH_SHORT).show()
  }.apply{isEnabled=false}
  fun invalidateCheck(){ticket++;copy.isEnabled=false;report="";status.text=""}
  for(field in listOf(repo,branch,token))field.addTextChangedListener(object:android.text.TextWatcher{
   override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
   override fun onTextChanged(s:CharSequence?,start:Int,before:Int,count:Int){invalidateCheck()}
   override fun afterTextChanged(s:android.text.Editable?){}
  })
  button("Проверить подключение"){
   invalidateCheck()
   val current=ticket
   val r=repo.text.toString().trim();val b=branch.text.toString().trim()
   val entered=token.text.toString()
   status.text="Проверка…"
   Thread{
    val result=runCatching{GitHubProgressReader().read(r,b,entered.ifEmpty{credentials.read()})}.getOrNull()
    runOnUiThread{if(current==ticket && !isFinishing && !isDestroyed){
     report=safeCheck(result);status.text=report;copy.isEnabled=true
    }}
   }.start()
  }
  button("Сохранить проект"){
   val r=repo.text.toString().trim();val b=branch.text.toString().trim()
   val label=name.text.toString().trim()
   if(Projects(this).id!=projects.id){status.text="Проект уже переключён. Откройте настройки заново.";return@button}
   if((enabled.isChecked || r.isNotEmpty()) && !validTarget(r,b)){status.text="Проверьте репозиторий и ветку";return@button}
   if(label.isBlank() || label.length>48 || projects.entries().any{(create || it.first!=projects.id) && it.second.equals(label,true)}){
    status.text="Нужно уникальное название до 48 символов";return@button
   }
   if(token.text.isNotEmpty()&&!credentials.save(token.text.toString())){status.text="Не удалось сохранить токен";return@button}
   if(!projects.save(label,create))return@button
   Projects(this).settings("github_monitor").edit().putString("repository",r).putString("branch",b).putBoolean("enabled",enabled.isChecked).apply()
   token.text.clear()
   if(OverlayService.panelAvailable)startService(Intent(this,OverlayService::class.java).setAction("PROJECT_REFRESH"))
   finish()
  }
  button("Удалить общий токен"){
   android.app.AlertDialog.Builder(this).setMessage("Удалить токен для всех проектов? Приватные репозитории станут недоступны.")
    .setNegativeButton("Отмена",null).setPositiveButton("Удалить"){_,_->
     token.text.clear();invalidateCheck();status.text=if(credentials.clear())"Токен удалён" else "Ошибка удаления"
    }.show()
  }
  setContentView(ScrollView(this).apply{addView(column)})
 }
}
