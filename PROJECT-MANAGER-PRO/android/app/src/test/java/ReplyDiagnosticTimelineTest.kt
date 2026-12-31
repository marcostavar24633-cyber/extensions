package com.projectmanagerpro

import org.junit.Test

class ReplyDiagnosticTimelineTest {
 @Test fun physicalReportUsesRelativeTimeNotLargeUptime(){
  val trace=ReplyDiagnosticTimeline()
  trace.record(1079804994L,"Ответ найден")
  trace.record(1079805494L,"Ожидание")
  check(trace.report()=="+0 ms · Ответ найден\n---\n+500 ms · Ожидание")
 }
 @Test fun duplicateDoesNotResetOriginOrAddSnapshot(){
  val trace=ReplyDiagnosticTimeline()
  trace.record(1000L,"A")
  trace.record(1500L,"A")
  trace.record(2100L,"B")
  check(trace.report()=="+0 ms · A\n---\n+1100 ms · B")
 }
 @Test fun clearRestartsAtZeroEvenWithSameStatus(){
  val trace=ReplyDiagnosticTimeline()
  trace.record(1000L,"A")
  trace.clear()
  check(trace.report().isEmpty())
  trace.record(9000L,"A")
  check(trace.report()=="+0 ms · A")
 }
 @Test fun boundedHistoryKeepsOriginalOrigin(){
  val trace=ReplyDiagnosticTimeline()
  repeat(41){trace.record(10000L+it*100L,"event $it")}
  val lines=trace.report().split("\n---\n")
  check(lines.size==40)
  check(lines.first()=="+100 ms · event 1")
  check(lines.last()=="+4000 ms · event 40")
 }
 @Test fun blankFirstSnapshotAndZeroClockAreHandled(){
  val trace=ReplyDiagnosticTimeline()
  trace.record(0L,"")
  check(trace.report().isEmpty())
  trace.record(0L,"A")
  trace.record(50L,"B")
  check(trace.report()=="+0 ms · A\n---\n+50 ms · B")
 }
}
