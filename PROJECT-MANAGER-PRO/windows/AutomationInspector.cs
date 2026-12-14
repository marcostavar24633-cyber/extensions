using System.Windows.Automation;
namespace ProjectManagerPro;
public sealed class AutomationInspector {
 public record Inspection(bool Ready,string Reason);
 private long? pending;
 public SessionEngine.Outcome Prepare(WindowDiscovery.Target target,string command,CancellationToken token){
  try{
   token.ThrowIfCancellationRequested();
   if(pending is long started){
    var observation=Inspect(target);
    if(observation.Reason=="Ответ генерируется"){pending=null;return SessionEngine.Outcome.Confirmed;}
    if(System.Diagnostics.Stopwatch.GetElapsedTime(started).TotalSeconds>=15||observation.Reason=="Окно изменилось"){pending=null;return SessionEngine.Outcome.Uncertain;}
    return SessionEngine.Outcome.Wait;
   }
   var inspection=Inspect(target);
   if(!inspection.Ready)return inspection.Reason=="Ответ генерируется"?SessionEngine.Outcome.Wait:SessionEngine.Outcome.Blocked;
   var root=AutomationElement.FromHandle(target.Handle);
   if(root.Current.ProcessId!=target.ProcessId)return SessionEngine.Outcome.Blocked;
   var edits=root.FindAll(TreeScope.Descendants,new PropertyCondition(AutomationElement.ControlTypeProperty,ControlType.Edit)).Cast<AutomationElement>().Where(x=>x.Current.IsEnabled&&!x.Current.IsOffscreen&&!x.Current.IsPassword&&x.TryGetCurrentPattern(ValuePattern.Pattern,out _)).ToArray();
   if(edits.Length!=1)return SessionEngine.Outcome.Blocked;
   var value=(ValuePattern)edits[0].GetCurrentPattern(ValuePattern.Pattern);
   if(value.Current.IsReadOnly||!string.IsNullOrWhiteSpace(value.Current.Value))return SessionEngine.Outcome.Blocked;
   token.ThrowIfCancellationRequested();
   value.SetValue(command);
   var updated=AutomationElement.FromHandle(target.Handle);
   if(updated.Current.ProcessId!=target.ProcessId)return SessionEngine.Outcome.Uncertain;
   if(value.Current.Value!=command)return SessionEngine.Outcome.Uncertain;
   string[] labels={"send","send message","отправить","отправить сообщение"};
   var sends=updated.FindAll(TreeScope.Descendants,new PropertyCondition(AutomationElement.ControlTypeProperty,ControlType.Button)).Cast<AutomationElement>().Where(x=>x.Current.IsEnabled&&!x.Current.IsOffscreen&&labels.Contains(x.Current.Name.Trim(),StringComparer.OrdinalIgnoreCase)&&x.TryGetCurrentPattern(InvokePattern.Pattern,out _)).ToArray();
   if(sends.Length!=1)return SessionEngine.Outcome.Uncertain;
   token.ThrowIfCancellationRequested();
   ((InvokePattern)sends[0].GetCurrentPattern(InvokePattern.Pattern)).Invoke();
   pending=System.Diagnostics.Stopwatch.GetTimestamp();
   return SessionEngine.Outcome.Wait;
  }catch(Exception){return SessionEngine.Outcome.Uncertain;}
 }
 public static Inspection Inspect(WindowDiscovery.Target target){
  try{
   var root=AutomationElement.FromHandle(target.Handle);
   if(root==null||root.Current.ProcessId!=target.ProcessId)return new(false,"Окно изменилось");
   if(!string.Equals(target.Name,"ChatGPT",StringComparison.OrdinalIgnoreCase))return new(false,"Автоматизация этого приложения пока не поддерживается");
   var buttons=root.FindAll(TreeScope.Descendants,new PropertyCondition(AutomationElement.ControlTypeProperty,ControlType.Button)).Cast<AutomationElement>().Where(x=>!x.Current.IsOffscreen).ToArray();
   string[] busy={"stop generating","stop response","остановить генерацию","остановить ответ"};
   if(buttons.Any(x=>busy.Contains(x.Current.Name.Trim(),StringComparer.OrdinalIgnoreCase)))return new(false,"Ответ генерируется");
   var edits=root.FindAll(TreeScope.Descendants,new PropertyCondition(AutomationElement.ControlTypeProperty,ControlType.Edit));
   var candidates=edits.Cast<AutomationElement>().Where(x=>x.Current.IsEnabled&&!x.Current.IsOffscreen&&!x.Current.IsPassword&&x.TryGetCurrentPattern(ValuePattern.Pattern,out _)).ToArray();
   if(candidates.Length!=1)return new(false,"Поле ввода не определено однозначно");
   var value=(ValuePattern)candidates[0].GetCurrentPattern(ValuePattern.Pattern);
   if(value.Current.IsReadOnly||!string.IsNullOrWhiteSpace(value.Current.Value))return new(false,"Поле занято или недоступно");
   string[] send={"send","send message","отправить","отправить сообщение"};
   return buttons.Count(x=>send.Contains(x.Current.Name.Trim(),StringComparer.OrdinalIgnoreCase)&&x.TryGetCurrentPattern(InvokePattern.Pattern,out _))==1?new(true,"Интерфейс распознан"):new(false,"Кнопка отправки не определена");
  }catch(Exception){return new(false,"Интерфейс недоступен");}
 }
}
