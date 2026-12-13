package com.projectmanagerpro

/** Local evidence in a completed reply, never independent verification of CI. */
internal object ProgressSignals {
 data class Report(val reason:String="",val evidence:Set<String> = emptySet())
 private val inlineHash=Regex("`[a-fA-F0-9]{7,40}`")
 private val quoted=Regex("```[\\s\\S]*?```|`[^`\\n]*`|«[^»]*»|\"[^\"\\n]*\"")
 private val spaces=Regex("""[\s\p{Z}]+""")
 private val clauses=Regex("""[.!?;\n,]+|\s+(?:но|зато|однако|but)\s+""")
 private val absent=Regex("""(?<![\p{L}\p{N}])(?:нет|без|никаких|ни одного|не было|не появилось|не сделано|отсутствуют|ноль|0) (?:[а-я]+ ){0,3}(?:изменений|коммитов|коммита|правок|результатов|прогресса|продвижения|доработок|сдвигов)|(?<![\p{L}\p{N}])(?:изменений|изменения|коммитов|правок|прогресса|результатов|продвижения|сдвигов|доработок) (?:в коде |в проекте |в репозитории |по-прежнему |пока |еще )?(?:нет|отсутствуют|не было|не появилось|не внесено|не сделано|по-прежнему нет|0)(?![\p{L}\p{N}])|(?:пока |все еще )?(?:только план|на этапе планирования|жду доступа|жду ответа ci)|(?:файлы|код|репозиторий) (?:остались |остался )?без изменений|с места не сдвинул|ничего (?:пока )?не (?:измен|сдел|добав|реализ|выполн)|(?<![\p{L}\p{N}])no (?:new )?(?:changes|progress|commits)(?![\p{L}\p{N}])""")
 // Scope a negation to a development outcome. "Кнопка не запускает"
 // and "счётчик не изменяется" describe behavior, not a stalled turn.
 private val outcome=Regex("""(?:^не |^я не |(?:^| )(?:тесты|тестирование|сборка|разработка|работа|задача|проверки|изменения|правки|коммит|код|проект|apk|ci|прогресс|ничего|тестов|коммитов|команда разработки) (?:пока |еще )?не |(?:^| )не (?:смог|удалось|получилось|могу) |(?:tests?|build|development) (?:were |was )?not )""")
 private val negative=Regex("""(?<![\p{L}\p{N}])(?:не (?:были? |была |было |удалось |получилось |смог |могу |вышло |удалось пока )?(?:выполн|запус|запущ|запуска|прош|прове|сдел|реализ|продвин|измен|добав|исправ|созда|созд[ао]н|собра|внес|разработ|нача|вел[аи]?|ведется|состоял|появил|продвинул|написа|менял|обновлял|заверш|провод|достиг)|(?:tests?|build|development) (?:were |was )?not (?:run|executed|performed|done|started))""")
 private val stalled=Regex("""(?:без |не вижу |не добился )(?:реального |заметного )?(?:прогресса|продвижения)|(?:прогресс|изменения|разработка|работа) (?:отсутствует|остановил|стоит на месте)|(?:код|репозиторий) не (?:измен|тронут)|(?:коммитов|тестов|изменений|правок|новых коммитов)\s*[:—-]?\s*(?:0|ноль)(?!\d)|(?:прошли|пройдено) 0 тест|(?:нет|без) результата|(?:tests?|build) (?:skipped|not run)|nothing (?:changed|implemented)""")
 private val blocked=Regex("""(?:задача|сборка|разработка|работа) заблокирована|блокировк[аи] (?:ci|сборки|github)|нет доступа к (?:репозиторию|github|сети|инструментам)|(?:репозиторий|сеть|github|ci|инструменты|сервис) недоступ|ошибка (?:сети|сборки|компиляции|подключения)|истекло время ожидания|(?:получен |истек )тайм[ -]?аут|connection timed out|build failed|network error|rate limit exceeded|(?:исчерпан|превышен) лимит|лимит (?:запросов )?исчерпан|проблема с биллингом|http (?:429|503)""")
 private val plans=Regex("""^(?:я |сейчас |далее |затем |сначала |теперь |в следующем шаге )*(?:буду|приступлю|внесу|запущу|подготовлю|перейду|продолжаю работу|приступаю|намерен|обещаю|план работ|следующий шаг|i will|i plan to|проверю|сделаю|начну|продолжу|попробую|исправлю|реализую|собираюсь|планирую)(?![\p{L}\p{N}])""")
 private val positive=Regex("""(?<![\p{L}\p{N}])(?:обновил[аи]?|устранил[аи]?|перенес[лаи]*|настроил[аи]?|исправил[аи]?|реализовал[аи]?|добавил[аи]?|собрал[аи]?|внес[лаи]* изменения|создал[аи]? коммит|отправил[аи]? (?:два |\d+ )?коммита?|тесты прошли|прош(?:ли|ел) (?:все )?\d+ (?:локальных )?тест\p{L}*|\d+ (?:локальных )?тест\p{L}* (?:прошли|пройдено|пройдены)|пройдено \d+ тестов|apk (?:опубликован|собран)|сборка (?:успешна|прошла)|ошибка исправлена|tests passed|build successful)(?![\p{L}\p{N}])""")
 private val commit=Regex("""(?<![\p{L}\p{N}])(?:commit|коммит)\s*[:—-]?\s+([a-f0-9]{7,40})(?![\p{L}\p{N}])""")
 private val hypothetical=Regex("""(?<![\p{L}\p{N}])(?:если|пример|фраза|формулировка|ранее|вчера|в прошлом|при условии|допустим|чтобы|когда|старая версия)(?![\p{L}\p{N}])""")
 fun read(raw:String):Report {
  val evidence=mutableSetOf<String>()
  var reason=""
  // Preserve only fenced commit identifiers, never example code blocks.
  val clean=quoted.replace(raw.takeLast(32000)){
   if(inlineHash.matches(it.value))it.value.trim('`') else " "
  }.lowercase().replace('ё','е').replace(Regex("[*_#]"),"")
  for(part in clauses.split(clean)){
   val line=spaces.replace(part," ").trim().trimStart('•','-',' ')
   if(line.isEmpty() || hypothetical.containsMatchIn(line))continue
   val hash=commit.find(line)?.groupValues?.get(1)
   when {
    line.startsWith("не требуется") || line.startsWith("не нужно") -> continue
    Regex("^(?:итоговое |итоговый |новые |новый |последние )?(?:тестирование|тест|тесты|сборка|изменения|проверка|ci) (?:еще |пока )?(?:не подтвержден[аоы]?|не завершен[аоы]?|ожидает проверки|выполняется)").containsMatchIn(line) -> continue
    absent.containsMatchIn(line) || (negative.containsMatchIn(line) && outcome.containsMatchIn(line)) || stalled.containsMatchIn(line) -> reason="нет прогресса"
    blocked.containsMatchIn(line) -> reason="техническая блокировка"
    line.startsWith("не ") || " не " in line -> continue
    listOf("последний коммит","последний известный","предыдущий коммит","тот же коммит","старая сборка","прошлый коммит").any{it in line} -> continue
    plans.containsMatchIn(line) -> if(reason.isEmpty())reason="только планы"
    hash!=null -> {
     evidence.add("commit "+hash)
     // A shared revision may accompany a different completed task.
     if(positive.containsMatchIn(line))evidence.add(line.take(180))
    }
    positive.containsMatchIn(line) -> evidence.add(line.take(180))
   }
  }
  // A future plan does not invalidate a completed action in the same report.
  if(reason=="только планы" && evidence.isNotEmpty())reason=""
  return Report(reason,evidence)
 }
}
