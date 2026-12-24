using System.Diagnostics;
using System.Runtime.InteropServices;
namespace ProjectManagerPro;
public static class WindowDiscovery {
 public record Target(int ProcessId,IntPtr Handle,string Name,string Title);
 [DllImport("user32.dll")] static extern bool IsWindowVisible(IntPtr hwnd);
 public static IReadOnlyList<Target> Scan(){
  var targets=new List<Target>();
  foreach(var process in Process.GetProcesses()){
   using(process){
    try{
     if(process.Id==Environment.ProcessId)continue;
     var handle=process.MainWindowHandle;
     if(handle==IntPtr.Zero||!IsWindowVisible(handle))continue;
     var title=process.MainWindowTitle;
     if(string.IsNullOrWhiteSpace(title))continue;
     targets.Add(new(process.Id,handle,process.ProcessName,title));
    }catch(System.ComponentModel.Win32Exception){}catch(InvalidOperationException){}
   }
  }
  return targets.OrderBy(x=>x.Name,StringComparer.OrdinalIgnoreCase).ThenBy(x=>x.Title).ToArray();
 }
}
