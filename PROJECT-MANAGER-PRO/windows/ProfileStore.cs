using System.Text.Json;
namespace ProjectManagerPro;
public sealed record Profile(int Version=1,string Name="Default",string Command="Продолжай разработку",int IntervalSeconds=10,string Target="chatgpt",int MaxIterations=100,int Opacity=100,int Size=100);
public static class ProfileStore {
 static readonly string Folder=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"ProjectManagerPro");
 static readonly string FilePath=Path.Combine(Folder,"profile.json");
 static readonly JsonSerializerOptions Options=new(){PropertyNamingPolicy=JsonNamingPolicy.CamelCase,WriteIndented=true};
 public static Profile Validate(Profile p){
  if(p.Version!=1 || string.IsNullOrWhiteSpace(p.Name)||p.Name.Length>120||string.IsNullOrWhiteSpace(p.Command)||p.Command.Length>16000||p.Target is not ("chatgpt" or "chrome" or "browser"))throw new InvalidDataException("Invalid profile");
  return p with {IntervalSeconds=Math.Clamp(p.IntervalSeconds,1,3600),MaxIterations=Math.Clamp(p.MaxIterations,1,1000),Opacity=Math.Clamp(p.Opacity,20,100),Size=Math.Clamp(p.Size,70,130)};
 }
 public static Profile Import(string path)=>Validate(JsonSerializer.Deserialize<Profile>(File.ReadAllText(path),Options)??throw new InvalidDataException("Empty profile"));
 public static void Export(string path,Profile profile)=>File.WriteAllText(path,JsonSerializer.Serialize(Validate(profile),Options));
 public static Profile Load()=>File.Exists(FilePath)?Validate(JsonSerializer.Deserialize<Profile>(File.ReadAllText(FilePath),Options)??throw new InvalidDataException("Empty profile")):new();
 public static void Save(Profile p){
  Directory.CreateDirectory(Folder);
  var temp=Path.Combine(Folder,Guid.NewGuid()+".tmp");
  try{File.WriteAllText(temp,JsonSerializer.Serialize(Validate(p),Options));File.Move(temp,FilePath,true);}
  finally{if(File.Exists(temp))File.Delete(temp);}
 }
}
