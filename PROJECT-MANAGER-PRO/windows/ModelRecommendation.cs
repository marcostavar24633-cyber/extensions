namespace ProjectManagerPro;

public static class ModelRecommendation {
 public enum Level { Instant, Low, Medium, High, ExtraHigh, Stop }
 public static Level? Parse(string completedAssistantReply) {
  if(string.IsNullOrWhiteSpace(completedAssistantReply)||completedAssistantReply.Length>100000)return null;
  var lines=completedAssistantReply.Replace("\r\n","\n").Replace('\r','\n').Split('\n');
  var last=Array.FindLastIndex(lines,x=>!string.IsNullOrWhiteSpace(x));
  if(last<0)return null;
  char fence='\0';int fenceWidth=0,directives=0;
  for(int i=0;i<=last;i++){
   var line=lines[i].TrimStart();
   if(line.Length>=3&&(line[0]=='`'||line[0]=='~')){
    int width=0;while(width<line.Length&&line[width]==line[0])width++;
    if(width>=3){
     if(fence=='\0'){fence=line[0];fenceWidth=width;continue;}
     if(fence==line[0]&&width>=fenceWidth&&string.IsNullOrWhiteSpace(line[width..])){fence='\0';fenceWidth=0;continue;}
    }
   }
   if(fence=='\0'&&line.StartsWith("MODEL_NEXT:",StringComparison.Ordinal))directives++;
  }
  if(fence!='\0'||directives!=1)return null;
  return lines[last] switch {
   "MODEL_NEXT: INSTANT"=>Level.Instant, "MODEL_NEXT: LOW"=>Level.Low,
   "MODEL_NEXT: MEDIUM"=>Level.Medium, "MODEL_NEXT: HIGH"=>Level.High,
   "MODEL_NEXT: EXTRA_HIGH"=>Level.ExtraHigh, "MODEL_NEXT: STOP"=>Level.Stop,
   _=>null
  };
 }
 // Exact, explicitly supported visible model labels only. Never infer a slider position.
 public static Level? Label(string? name) {
  if(name is null)return null;
  foreach(var prefix in new[]{"6.2 Sol ","GPT-6.2 Sol "})
   if(name.StartsWith(prefix,StringComparison.OrdinalIgnoreCase))
    return name[prefix.Length..].ToLowerInvariant() switch {
     "instant" or "мгновенный"=>Level.Instant,
     "low" or "низкий"=>Level.Low,
     "medium" or "средний"=>Level.Medium,
     "high" or "высокий"=>Level.High,
     "extra high" or "extra_high" or "очень высокий"=>Level.ExtraHigh,
     _=>null
    };
  return null;
 }
}
