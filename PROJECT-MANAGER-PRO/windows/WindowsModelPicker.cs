using System.Runtime.InteropServices;
using System.Windows.Automation;
namespace ProjectManagerPro;

public static class WindowsModelPicker {
 [DllImport("user32.dll")] static extern IntPtr GetForegroundWindow();
 [DllImport("user32.dll")] static extern bool IsWindow(IntPtr hwnd);
 [DllImport("user32.dll")] static extern uint GetWindowThreadProcessId(IntPtr hwnd,out uint processId);
 public record Result(bool Confirmed,string Message);
 static bool Bound(WindowDiscovery.Target target) {
  if(!string.Equals(target.Name,"ChatGPT",StringComparison.OrdinalIgnoreCase)||!IsWindow(target.Handle)||GetForegroundWindow()!=target.Handle)return false;
  GetWindowThreadProcessId(target.Handle,out var pid);
  if(pid!=(uint)target.ProcessId)return false;
  try{using var process=System.Diagnostics.Process.GetProcessById(target.ProcessId);
   return string.Equals(process.ProcessName,"ChatGPT",StringComparison.OrdinalIgnoreCase)&&process.MainWindowHandle==target.Handle;
  }catch{return false;}
 }
 static AutomationElement[] Visible(WindowDiscovery.Target target) {
  if(!Bound(target))throw new InvalidOperationException("Bound ChatGPT window is not foreground");
  var root=AutomationElement.FromHandle(target.Handle);
  if(root.Current.ProcessId!=target.ProcessId)throw new InvalidOperationException("Window changed");
  var nodes=root.FindAll(TreeScope.Descendants,Condition.TrueCondition);
  if(nodes.Count>3000)throw new InvalidOperationException("Ambiguous hierarchy");
  return nodes.Cast<AutomationElement>().Where(e=>e.Current.ProcessId==target.ProcessId&&!e.Current.IsOffscreen).ToArray();
 }
 static bool Safe(AutomationElement[] nodes) {
  string[] busy={"stop generating","stop response","остановить генерацию","остановить ответ"};
  if(nodes.Any(e=>busy.Contains(e.Current.Name.Trim(),StringComparer.OrdinalIgnoreCase)))return false;
  var editors=nodes.Where(e=>e.Current.ControlType==ControlType.Edit&&e.Current.IsEnabled&&!e.Current.IsPassword&&e.TryGetCurrentPattern(ValuePattern.Pattern,out _)).ToArray();
  return editors.Length==1&&((ValuePattern)editors[0].GetCurrentPattern(ValuePattern.Pattern)).Current.Value.Length==0;
 }
 static AutomationElement[] Selectors(AutomationElement[] nodes)=>nodes.Where(e=>e.Current.ControlType==ControlType.Button&&e.Current.IsEnabled&&ModelRecommendation.Label(e.Current.Name.Trim())!=null&&e.TryGetCurrentPattern(InvokePattern.Pattern,out _)).ToArray();
 static AutomationElement[] Choices(AutomationElement[] nodes,ModelRecommendation.Level wanted)=>nodes.Where(e=>e.Current.IsEnabled&&(e.Current.ControlType==ControlType.MenuItem||e.Current.ControlType==ControlType.RadioButton)&&ModelRecommendation.Label(e.Current.Name.Trim())==wanted&&(e.TryGetCurrentPattern(SelectionItemPattern.Pattern,out _)||e.TryGetCurrentPattern(InvokePattern.Pattern,out _))).ToArray();
 public static async Task<Result> ApplyAsync(WindowDiscovery.Target target,ModelRecommendation.Level wanted,CancellationToken token) {
  if(wanted==ModelRecommendation.Level.Stop)return new(false,"STOP: действие запрещено");
  try {
   // Explicit user action from panel: allow 8 seconds to return focus. Never activate or click other windows.
   for(int i=0;i<32&&!Bound(target);i++)await Task.Delay(250,token);
   token.ThrowIfCancellationRequested();
   var nodes=Visible(target);
   if(!Safe(nodes))return new(false,"Черновик, генерация или редактор не подтверждён");
   var selectors=Selectors(nodes);
   if(selectors.Length!=1)return new(false,"Кнопка модели не подтверждена однозначно");
   if(ModelRecommendation.Label(selectors[0].Current.Name.Trim())==wanted)return new(true,"Выбранный режим подтверждён");
   // Do not open an already visible/ambiguous menu.
   if(nodes.Any(e=>(e.Current.ControlType==ControlType.MenuItem||e.Current.ControlType==ControlType.RadioButton)&&ModelRecommendation.Label(e.Current.Name.Trim())!=null))return new(false,"Меню уже открыто; закройте его вручную");
   token.ThrowIfCancellationRequested();
   if(!Bound(target))return new(false,"Потеря фокуса");
   ((InvokePattern)selectors[0].GetCurrentPattern(InvokePattern.Pattern)).Invoke();
   // Read-only wait; no retries of the menu click or choice.
   for(int i=0;i<20;i++){
    await Task.Delay(250,token);
    nodes=Visible(target);
    if(!Safe(nodes))return new(false,"Не удалось подтвердить отсутствие черновика/генерации");
    var choices=Choices(nodes,wanted);
    if(choices.Length>1)return new(false,"Неоднозначный режим");
    if(choices.Length!=1)continue;
    token.ThrowIfCancellationRequested();
    if(!Bound(target))return new(false,"Потеря фокуса");
    if(choices[0].TryGetCurrentPattern(SelectionItemPattern.Pattern,out var selection))((SelectionItemPattern)selection).Select();
    else ((InvokePattern)choices[0].GetCurrentPattern(InvokePattern.Pattern)).Invoke();
    for(int j=0;j<20;j++){
     await Task.Delay(250,token);
     nodes=Visible(target);
     if(!Safe(nodes))return new(false,"Состояние чата изменилось");
     selectors=Selectors(nodes);
     if(selectors.Length==1&&ModelRecommendation.Label(selectors[0].Current.Name.Trim())==wanted&&Choices(nodes,wanted).Length==0)return new(true,"Переключение подтверждено");
    }
    return new(false,"Выбор не подтверждён; повтор запрещён");
   }
   return new(false,"Режим не найден; выберите вручную");
  }catch(OperationCanceledException){return new(false,"Отменено");}catch(Exception){return new(false,"Интерфейс или фокус недоступен; повтор запрещён");}
 }
}
