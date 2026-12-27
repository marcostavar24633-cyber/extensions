using System.IO;
using System.Text.Json;
using System.Text.RegularExpressions;
namespace ProjectManagerPro;
public static class UpdatePolicy {
 public const string Repository="marcostavar24633-cyber/extensions";
 public const long MaximumBytes=200_000_000;
 public record Release(Version Version,Uri Url,string Sha256,long Size);
 public static Release? Select(string json,Version installed){
  using var doc=JsonDocument.Parse(json);
  if(doc.RootElement.ValueKind!=JsonValueKind.Array)throw new InvalidDataException("Нет списка выпусков");
  var matches=new List<Release>();
  foreach(var item in doc.RootElement.EnumerateArray()){
   if(!item.TryGetProperty("tag_name",out var tagValue)||tagValue.ValueKind!=JsonValueKind.String)continue;
   var tag=tagValue.GetString()!;
   if(!tag.StartsWith("windows-",StringComparison.Ordinal))continue;
   if(!item.TryGetProperty("draft",out var draft)||draft.ValueKind!=JsonValueKind.False||
      !item.TryGetProperty("prerelease",out var pre)||pre.ValueKind!=JsonValueKind.False)continue;
   var v=tag["windows-".Length..];
   if(!Regex.IsMatch(v,@"^(0|[1-9][0-9]{0,8})\.(0|[1-9][0-9]{0,8})\.(0|[1-9][0-9]{0,8})\z")||!Version.TryParse(v,out var version)||version<=installed)continue;
   var assetName=$"ProjectManagerPro-{v}-win-x64-setup.exe";
   if(!item.TryGetProperty("assets",out var assets)||assets.ValueKind!=JsonValueKind.Array)throw new InvalidDataException("Нет файлов Windows-релиза");
   var files=assets.EnumerateArray().Where(a=>a.TryGetProperty("name",out var n)&&n.ValueKind==JsonValueKind.String&&n.GetString()==assetName).ToArray();
   if(files.Length!=1)throw new InvalidDataException("Установщик Windows отсутствует или неоднозначен");
   var file=files[0];
   string expected=$"https://github.com/{Repository}/releases/download/{tag}/{assetName}";
   if(!file.TryGetProperty("browser_download_url",out var url)||url.ValueKind!=JsonValueKind.String||url.GetString()!=expected||
      !file.TryGetProperty("digest",out var digest)||digest.ValueKind!=JsonValueKind.String||!Regex.IsMatch(digest.GetString()!,@"^sha256:[a-f0-9]{64}\z")||
      !file.TryGetProperty("size",out var sizeEl)||!sizeEl.TryGetInt64(out var size)||size<=0||size>MaximumBytes)
      throw new InvalidDataException("Некорректные данные Windows-релиза");
   matches.Add(new(version,new Uri(expected),digest.GetString()![7..],size));
  }
  if(matches.GroupBy(x=>x.Version).Any(g=>g.Count()>1))throw new InvalidDataException("Неоднозначная версия Windows");
  return matches.OrderByDescending(x=>x.Version).FirstOrDefault();
 }
 public static bool AllowedRedirect(Uri uri)=>uri.IsAbsoluteUri&&uri.Scheme==Uri.UriSchemeHttps&&uri.IsDefaultPort&&string.IsNullOrEmpty(uri.UserInfo)&&
  uri.Host is "github.com" or "release-assets.githubusercontent.com" or "objects.githubusercontent.com" or "github-releases.githubusercontent.com";
}
