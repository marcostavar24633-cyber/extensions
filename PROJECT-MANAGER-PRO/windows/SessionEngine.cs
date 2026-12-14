using System.Diagnostics;
namespace ProjectManagerPro;
public sealed class SessionEngine {
 public record Config(string Command,int IntervalSeconds,int MaxIterations);
 public enum Outcome { Confirmed, Wait, Blocked, Uncertain }
 public record State(bool Running,int Completed,string Reason,int RemainingSeconds=0);
 private int active;
 public async Task RunAsync(Func<Config> config, Func<string,CancellationToken,Task<Outcome>> attempt, Action<State> report,CancellationToken token) {
  if(Interlocked.CompareExchange(ref active,1,0)!=0)return;
  int count=0; string reason="Остановлено";
  var wait=Stopwatch.StartNew();
  Stopwatch? interval=null;
  try {
   report(new(true,0,""));
   while(true){
    token.ThrowIfCancellationRequested();
    var c=config();
    if(string.IsNullOrWhiteSpace(c.Command)||count>=Math.Clamp(c.MaxIterations,1,1000)){reason="Лимит или пустая команда";break;}
    if(interval!=null && interval.Elapsed.TotalSeconds<Math.Clamp(c.IntervalSeconds,1,3600)){report(new(true,count,"Интервал",(int)Math.Ceiling(Math.Clamp(c.IntervalSeconds,1,3600)-interval.Elapsed.TotalSeconds)));await Task.Delay(500,token);continue;}
    var outcome=await attempt(c.Command,token);
    if(outcome==Outcome.Confirmed){count++;interval=Stopwatch.StartNew();wait.Restart();report(new(true,count,""));}
    else if(outcome==Outcome.Wait){if(wait.Elapsed.TotalMinutes>=15){reason="Истекло время ожидания";break;}}
    else {reason=outcome==Outcome.Blocked?"Требуется вмешательство":"Отправка не подтверждена";break;}
    await Task.Delay(1000,token);
   }
  } catch(OperationCanceledException) when(token.IsCancellationRequested) {} catch(Exception){reason="Ошибка; повторная отправка запрещена";}
  finally {Interlocked.Exchange(ref active,0);report(new(false,count,reason));}
 }
}
