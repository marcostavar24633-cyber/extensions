package com.projectmanagerpro

/** Local evidence in a completed reply, never independent verification of CI. */
internal object ProgressSignals {
 data class Report(val reason:String="",val evidence:Set<String> = emptySet())
 private val quoted=Regex("```[\\s\\S]*?```|`[^`\\n]*`|«[^»]*»|\"[^\"\\n]*\"")
 private val spaces=Regex("""[\s\p{Z}]+""")
 private val clauses=Regex("""[.!?;\n,]+|\s+(?:но|зато|однако|but)\s+""")
 private val absent=Regex("""(?<![\p{L}\p{N}])(?:нет|без|никаких|ни одного|не было|не появилось|не сделано|отсутствуют|ноль|0) (?:[а-я]+ ){0,3}(?:изменений|коммитов|коммита|правок|результатов|прогресса|продвижения|доработок|сдвигов)|(?<![\p{L}\p{N}])(?:изменений|изменения|коммитов|правок|прогресса|результатов|продвижения|сдвигов|доработок) (?:пока |по прежнему )?(?:нет|отсутствуют|не было|не появилось|не внесено|не сделано|по-прежнему нет|0)(?![\p{L}\p{N}])|ничего (?:пока )?не (?:измен|сдел|добав|реализ|выполн)|(?<![\p{L}\p{N}])no (?:new )?(?:changes|progress|commits)(?![\p{L}\p{N}])""")
 private val negative=Regex("""(?<![\p{L}\p{N}])(?:не (?:были? |была |было |удалось |получилось |смог |могу |вышло )?(?:выполн|запус|запущ|запуска|прош|прове|сдел|реализ|продвин|измен|добав|исправ|созда|созд[ао]н|собра|внес|разработ|нача|вел[аи]?|ведется|провод|достиг)|(?:tests?|build|development) (?:were |was )?not (?:run|executed|performed|done|started))""")
 private val blocked=Regex("""(?:задача|сборка|разработка|работа) заблокирована|блокировк[аи] (?:ci|сборки|github)|нет доступа к (?:репозиторию|github|сети|инструментам)|(?:репозиторий|сеть|github|ci|инструменты|сервис) недоступ|ошибка (?:сети|сборки|компиляции|подключения)|истекло время ожидания|(?:получен |истек )тайм[ -]?аут|connection timed out|build failed|network error|rate limit exceeded""")
 private val plans=Regex("""^(?:сейчас |далее |затем )?(?:проверю|сделаю|начну|продолжу|попробую|исправлю|реализую|собираюсь|планирую)(?![\p{L}\p{N}])""")
 private val positive=Regex("""(?<![\p{L}\p{N}])(?:исправил[аи]?|реализовал[аи]?|добавил[аи]?|собрал[аи]?|внес[лаи]* изменения|создал[аи]? коммит|отправил[аи]? (?:два |\d+ )?коммита?|тесты прошли|прош(?:ли|ел) (?:все )?\d+ (?:локальных )?тест\p{L}*|\d+ (?:локальных )?тест\p{L}* (?:прошли|пройдено|пройдены)|пройдено \d+ тестов|apk (?:опубликован|собран)|сборка (?:успешна|прошла)|ошибка исправлена|tests passed|build successful)(?![\p{L}\p{N}])""")
 private val commit=Regex("""(?<![\p{L}\p{N}])(?:commit|коммит)\s+([a-f0-9]{7,40})(?![\p{L}\p{N}])""")
 private val hypothetical=Regex("""(?<![\p{L}\p{N}])(?:если|пример|фраза|формулировка|ранее|вчера|в прошлом|при условии|допустим|чтобы|когда|старая версия)(?![\p{L}\p{N}])""")
 fun read(raw:String):Report {
  val evidence=mutableSetOf<String>()
  var reason=""
  val clean=quoted.replace(raw.takeLast(32000)," ").lowercase().replace('ё','е').replace(Regex("[*_#]"),"")
  for(part in clauses.split(clean)){
   val line=spaces.replace(part," ").trim().trimStart('•','-',' ')
   if(line.isEmpty() || hypothetical.containsMatchIn(line))continue
   when {
    line.startsWith("не требуется") || line.startsWith("не нужно") -> continue
    absent.containsMatchIn(line) || negative.containsMatchIn(line) -> reason="нет прогресса"
    blocked.containsMatchIn(line) -> reason="техническая блокировка"
    line.startsWith("не ") || " не " in line -> continue
    commit.containsMatchIn(line) -> evidence.add(commit.find(line)!!.value)
    positive.containsMatchIn(line) -> evidence.add(line.take(180))
    reason.isEmpty() && plans.containsMatchIn(line) -> reason="только планы"
   }
  }
  return Report(reason,evidence)
 }
}
