package com.projectmanagerpro

internal object Recovery {
 val commands=listOf(
  "Реши конкретную незавершённую задачу иначе, используй другой разрешённый способ. Внеси изменения и проверь результат. Не повторяй неудачный подход. Подтверди результат тестами или артефактом, не ограничивайся планом.",
  "Проведи диагностику блокировки и переключись на другое направление разработки. Реализуй и проверь изменение. Самостоятельно найди полезное независимое направление в рамках исходной цели. Исключи заблокированные задачи и сразу приступи к реализации.",
  "Повтори аудит проекта, найди независимую задачу и реализуй новый пакет исправлений с тестами. Изучи исходники, незавершённые модули и оставшиеся задачи. Сформируй выполнимый пакет независимых улучшений и подтверди реальные изменения.",
  "Найди альтернативные инструменты разработки или способы реализации. Примени разрешённый вариант и проверь результат. Проверь доступные ресурсы и инструменты. Рассмотри архитектуру, интерфейс, производительность, безопасность и тестирование. Не обходи ограничения.",
  "Расширь поиск по ранее не проработанным частям проекта. Выбери независимую задачу вне прежних направлений, выполни её и проверь. Исключи уже испробованные сочетания задачи и метода. Если найден безопасный вариант, реализуй его. Если вариантов действительно нет, укажи конкретную блокировку и необходимое участие пользователя."
 )
 // Old 'first' and 'second' are additions to levels two and three.
 val keys=listOf("alternative","first","second","tools","extended")
 private val scopes=listOf("граничные случаи","обработка ошибок","совместимость","доступность","сохранение данных","производительность","тестовое покрытие","устойчивость к прерываниям")
 private val methods=listOf("минимальный воспроизводимый пример","регрессионный тест","анализ истории изменений","статический анализ","сравнение с документацией","проверка инвариантов","изоляция зависимостей","проверка на тестовых данных","анализ потока данных","проверка контрактов API","проверка конфигурации","интеграционный тест","анализ журналов без секретов","проверка жизненного цикла","проверка миграции","модульный тест","проверка отказов","проверка конкурентных операций","проверка обратимости","анализ зависимостей","проверка локализации","проверка пограничных значений","проверка восстановления состояния","проверка ресурсных ограничений","проверка разрешений без их изменения")
 // Only trusted, locally generated approaches are inserted into a prompt.
 private val extraAreas=listOf("наблюдаемость","восстановление после отказа","границы модулей","автоматизация проверок","сборка и доставка")
 private val areas=listOf("основной сценарий","точки входа","интерфейсы между компонентами","настройки","нештатные сценарии")
 // Traverse the product without repetition, even after progress or chat rollover.
 class Search {
  private var used=0L
  data class Attempt(val number:Long,val level:Int,val area:String,val scope:String,val method:String,val outcome:String)
  private val attempts=ArrayDeque<Attempt>()
  private val resolved=mutableMapOf<Triple<String,String,String>,Attempt>()
  private fun key(a:Attempt)=Triple(a.area,a.scope,a.method)
  fun recentAttempts():List<Attempt> = attempts.toList()
  fun recordOutcome(verified:Boolean){
   val last=attempts.lastOrNull()?.takeIf{it.outcome=="suggested"} ?: return
   attempts.removeLast()
   val result=last.copy(outcome=if(verified)"verified" else "unverified")
   attempts.addLast(result)
   resolved[key(result)]=result
  }
  private val capacity=(areas.size+extraAreas.size)*scopes.size*methods.size
  private var order=(0 until capacity).toList()
  fun clear(){used=0L;attempts.clear();resolved.clear();order=(0 until capacity).toList()}
  fun guidance(level:Int):String {
   val index=used++
   val position=(index%capacity).toInt()
   if(position==0 && index>0){
    val failed=resolved.filterValues{it.outcome=="unverified"}.keys
    order=(0 until capacity).sortedBy{candidate->
     val pass=candidate/(scopes.size*methods.size)
     val area=(areas+extraAreas)[pass]
     val scope=scopes[candidate%scopes.size]
     val method=methods[(candidate/scopes.size+candidate%scopes.size)%methods.size]
     if(Triple(area,scope,method) in failed)1 else 0
    }
   }
   val candidate=order[position]
   val pass=candidate/(scopes.size*methods.size)
   val batch=index/(areas.size*scopes.size*methods.size)+1
   val areaIndex=(pass%areas.size).toInt()
   val area=if(pass>=areas.size)extraAreas[areaIndex] else areas[areaIndex]
   val scope=scopes[candidate%scopes.size]
   val method=methods[(candidate/scopes.size+candidate%scopes.size)%methods.size]
   val previousFailure=resolved[Triple(area,scope,method)]?.takeIf{it.outcome=="unverified"}
   val retryHint=if(previousFailure!=null) " Комбинация уже не дала подтверждённого результата (поиск №${previousFailure.number}). Выбери другую конкретную задачу или иной способ реализации в этом направлении." else ""
   if(attempts.size>=(areas.size+extraAreas.size)*scopes.size*methods.size)attempts.removeFirst()
   attempts.addLast(Attempt(index+1,level,area,scope,method,"suggested"))
   return "Уровень $level, поиск №${index+1}. Пакет $batch, $area. Проверь направление «$scope». Метод — $method. Сверься со всеми предыдущими попытками сеанса. Исключи уже испробованные сочетания задачи и способа решения. Укажи выбранный подход в отчёте. Если безопасных вариантов не осталось, заверши ответ строкой ПРОГРЕСС НЕВОЗМОЖЕН.$retryHint"
  }
 }
}
