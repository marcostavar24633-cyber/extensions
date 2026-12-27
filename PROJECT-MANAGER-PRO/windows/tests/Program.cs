using ProjectManagerPro;
using static ProjectManagerPro.ModelRecommendation;
var cases = new (string Reply, Level? Expected)[] {
 ("Готово.\nMODEL_NEXT: INSTANT",Level.Instant),
 ("MODEL_NEXT: LOW\r\n",Level.Low),
 ("MODEL_NEXT: MEDIUM",Level.Medium),
 ("MODEL_NEXT: HIGH",Level.High),
 ("MODEL_NEXT: EXTRA_HIGH",Level.ExtraHigh),
 ("MODEL_NEXT: STOP",Level.Stop),
 ("MODEL_NEXT: MEDIUM\nПродолжай",null),
 ("MODEL_NEXT: INSTANT\nMODEL_NEXT: HIGH",null),
 ("> MODEL_NEXT: INSTANT",null),
 ("```\nMODEL_NEXT: INSTANT\n```",null),
 ("```\nMODEL_NEXT: INSTANT",null),
 ("model_next: instant",null),
 ("MODEL_NEXT: UNKNOWN",null),
 ("MODEL_NEXT: INSTANT extra",null),
 ("```\n~~~\nMODEL_NEXT: INSTANT",null),
 ("```\nMODEL_NEXT: HIGH\n```\nMODEL_NEXT: INSTANT",Level.Instant),
 ("",null)
};
foreach(var (reply,expected) in cases)if(Parse(reply)!=expected)throw new Exception("Unexpected recommendation result");
var labels=new (string LabelText,Level? Expected)[]{
 ("6.2 Sol Instant",Level.Instant),("6.2 Sol Средний",Level.Medium),
 ("GPT-6.2 Sol High",Level.High),("Средний",null),("6.2 Sol Medium extra",null),("gpt-6.2-sol",null)
};
foreach(var (label,expected) in labels)if(Label(label)!=expected)throw new Exception("Unexpected label result");
Console.WriteLine($"Passed {cases.Length+labels.Length} recommendation cases.");

string release(string version="0.2.1",string? url=null,string? digest=null,long size=1000,bool draft=false,bool prerelease=false,string? tag=null,string? name=null){
 var asset=name??$"ProjectManagerPro-{version}-win-x64-setup.exe";
 return System.Text.Json.JsonSerializer.Serialize(new{
  tag_name=tag??"windows-"+version,draft,prerelease,
  assets=new[]{new{name=asset,browser_download_url=url??$"https://github.com/{UpdatePolicy.Repository}/releases/download/windows-{version}/{asset}",
   digest=digest??"sha256:"+new string('a',64),size}}
 });
}
UpdatePolicy.Release? select(params string[] releases)=>UpdatePolicy.Select("["+string.Join(",",releases)+"]",new Version(0,2,0));
void reject(string r){try{select(r);throw new Exception("Malformed release accepted");}catch(InvalidDataException){}}
if(select(release())?.Version!=new Version(0,2,1))throw new Exception("Windows update not discovered");
if(select(release(tag:"android-689"))!=null||select(release("0.2.0"))!=null||select(release(draft:true))!=null||select(release(prerelease:true))!=null)throw new Exception("Wrong channel or version accepted");
if(select(release("0.3.0"),release("0.2.1"))?.Version!=new Version(0,3,0))throw new Exception("Newest version not selected");
reject(release(url:"https://evil.example/setup.exe"));reject(release(digest:"sha256:bad"));reject(release(size:0));reject(release(size:UpdatePolicy.MaximumBytes+1));reject(release(name:"file.apk"));
try{select(release(),release());throw new Exception("Duplicate version accepted");}catch(InvalidDataException){}
if(!UpdatePolicy.AllowedRedirect(new Uri("https://release-assets.githubusercontent.com/a"))||UpdatePolicy.AllowedRedirect(new Uri("http://github.com/a"))||UpdatePolicy.AllowedRedirect(new Uri("https://github.com.evil.example/a"))||UpdatePolicy.AllowedRedirect(new Uri("https://other@github.com/a")))throw new Exception("Redirect policy mismatch");
Console.WriteLine("Passed Windows update policy cases.");
