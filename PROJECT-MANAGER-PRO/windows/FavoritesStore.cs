using System.Text.Json;
namespace ProjectManagerPro;
public static class FavoritesStore {
 static readonly string PathName=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"ProjectManagerPro","favorites.json");
 public static string[] Load()=>File.Exists(PathName)?(JsonSerializer.Deserialize<string[]>(File.ReadAllText(PathName))??Array.Empty<string>()).Where(x=>!string.IsNullOrWhiteSpace(x)&&x.Length<=16000).Distinct().Take(20).ToArray():Array.Empty<string>();
 public static void Save(IEnumerable<string> values){
  Directory.CreateDirectory(Path.GetDirectoryName(PathName)!);
  var temp=PathName+"."+Guid.NewGuid()+".tmp";
  try{File.WriteAllText(temp,JsonSerializer.Serialize(values.Where(x=>!string.IsNullOrWhiteSpace(x)&&x.Length<=16000).Distinct().Take(20)));File.Move(temp,PathName,true);}
  finally{if(File.Exists(temp))File.Delete(temp);}
 }
}
