using System.Windows.Automation;
namespace ProjectManagerPro;
public static class ChatInspector {
 public record Inspection(bool Ready,string Reason);
 public static Inspection Inspect(WindowDiscovery.Target target){
  try{
   if(!string.Equals(target.Name,"ChatGPT",StringComparison.OrdinalIgnoreCase))return new(false,"Поддерживается только приложение ChatGPT");
   var root=AutomationElement.FromHandle(target.Handle);
   if(root.Current.ProcessId!=target.ProcessId)return new(false,"Окно изменилось");
   var elements=root.FindAll(TreeScope.Descendants,Condition.TrueCondition);
   if(elements.Count>3000)return new(false,"Слишком сложный интерфейс");
   int editors=0,sends=0;bool busy=false,draft=false;
   foreach(AutomationElement e in elements){
    if(e.Current.IsOffscreen)continue;
    var name=e.Current.Name.Trim().ToLowerInvariant();
    if(name is "stop generating" or "stop response" or "остановить генерацию" or "остановить ответ")busy=true;
    if(e.Current.ControlType==ControlType.Edit && e.Current.IsEnabled && !e.Current.IsPassword && e.TryGetCurrentPattern(ValuePattern.Pattern,out var value)){
     editors++;if(!string.IsNullOrEmpty(((ValuePattern)value).Current.Value))draft=true;
    }
    if(e.Current.ControlType==ControlType.Button && e.Current.IsEnabled && name is ("send" or "send message" or "отправить" or "отправить сообщение"))sends++;
   }
   if(busy)return new(false,"Ответ генерируется");
   if(draft)return new(false,"Обнаружен черновик");
   return editors==1&&sends==1?new(true,"Интерфейс распознан"):new(false,"Элементы не определены однозначно");
  }catch(Exception){return new(false,"Интерфейс недоступен");}
 }
}
