package com.projectmanagerpro

import org.junit.Test

class TraceExportTest {
 @Test fun clearAndRestart(){
  val trace=SessionTrace("0.1.403")
  trace.begin(0,"Авто")
  val first=trace.title()
  trace.record(11000,"Ожидаем конец ответа")
  check(trace.export().contains("0.1.403 · сеанс №"))
  check(trace.export().contains("отчёт 2"))
  trace.clear()
  check(trace.title()==first && trace.report().isEmpty())
  check(trace.export().endsWith("Нет событий"))
  trace.record(31000,"Ожидаем конец ответа")
  check(trace.report()=="31 с · Ожидаем конец ответа")
  trace.begin(32000,"Авто")
  check(trace.title()!=first)
  check(trace.export().endsWith("отчёт 1\n0 с · Старт · Авто"))
 }
 @Test fun longSessionRetainsHeader(){
  val trace=SessionTrace("0.1.403")
  trace.record(100,"нет сессии")
  check(trace.report().isEmpty())
  trace.begin(100,"Авто")
  repeat(250){trace.record(1000L*it+100,"шаг $it")}
  check(trace.export().startsWith(trace.title()))
  check(trace.report().lines().size==200)
 }
}
