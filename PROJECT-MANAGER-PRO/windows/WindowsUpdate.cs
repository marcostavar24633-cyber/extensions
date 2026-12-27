using System.IO;
using System.Net;
using System.Net.Http;
using System.Reflection;
using System.Security.Cryptography;
using System.Diagnostics;
using System.Text;
namespace ProjectManagerPro;
public static class WindowsUpdate {
 static readonly HttpClient Http=new(new HttpClientHandler{AllowAutoRedirect=false}){Timeout=TimeSpan.FromSeconds(20)};
 static WindowsUpdate(){Http.DefaultRequestHeaders.UserAgent.ParseAdd("AutoClickPro-Windows/1.0");}
 public static Version Current {
  get{
   var v=Assembly.GetExecutingAssembly().GetName().Version??new Version(0,0,0);
   return new(v.Major,v.Minor,Math.Max(v.Build,0));
  }
 }
 public static async Task<UpdatePolicy.Release?> CheckAsync(CancellationToken token){
  using var deadline=CancellationTokenSource.CreateLinkedTokenSource(token);deadline.CancelAfter(TimeSpan.FromSeconds(25));token=deadline.Token;
  using var response=await Http.GetAsync($"https://api.github.com/repos/{UpdatePolicy.Repository}/releases?per_page=100",HttpCompletionOption.ResponseHeadersRead,token);
  response.EnsureSuccessStatusCode();
  using var input=await response.Content.ReadAsStreamAsync(token);
  using var memory=new MemoryStream();
  var buffer=new byte[32768];int n;
  while((n=await input.ReadAsync(buffer,token))>0){
   if(memory.Length+n>4_000_000)throw new InvalidDataException("Слишком большой ответ GitHub");
   memory.Write(buffer,0,n);
  }
  return UpdatePolicy.Select(System.Text.Encoding.UTF8.GetString(memory.ToArray()),Current);
 }
 static async Task<HttpResponseMessage> OpenAsset(Uri uri,CancellationToken token){
  for(int i=0;i<5;i++){
   if(!UpdatePolicy.AllowedRedirect(uri))throw new InvalidDataException("Недопустимый адрес обновления");
   var r=await Http.GetAsync(uri,HttpCompletionOption.ResponseHeadersRead,token);
   if((int)r.StatusCode is 301 or 302 or 303 or 307 or 308){
    var next=r.Headers.Location;r.Dispose();
    if(next==null)throw new InvalidDataException("Нет адреса файла");
    uri=new Uri(uri,next);continue;
   }
   if(r.StatusCode!=HttpStatusCode.OK){r.Dispose();throw new InvalidDataException("Файл обновления недоступен");}
   return r;
  }
  throw new InvalidDataException("Слишком много перенаправлений");
 }
 static string InstalledSigner(){
  var exe=Environment.ProcessPath??throw new InvalidDataException("Не определён текущий EXE");
  return TrustedSigner(exe,"Текущая сборка не имеет проверенной подписи. Автоустановка недоступна.");
 }
 static string TrustedSigner(string path,string error){
  // PowerShell returns the certificate associated with its Windows Authenticode verification result.
  // The path is data (environment variable), never interpolated in a command or shell.
  string machine=Environment.GetFolderPath(Environment.SpecialFolder.System);
  string shell=Path.Combine(machine,"WindowsPowerShell","v1.0","powershell.exe");
  const string command="$ErrorActionPreference='Stop'; $s=Get-AuthenticodeSignature -LiteralPath $env:AUTOCLICK_SIGNATURE_FILE; if($s.Status -ne 'Valid' -or $null -eq $s.SignerCertificate){exit 3}; $sha=[System.Security.Cryptography.SHA256]::Create(); try{[BitConverter]::ToString($sha.ComputeHash($s.SignerCertificate.RawData)).Replace('-','')} finally{$sha.Dispose()}";
  var psi=new ProcessStartInfo(shell){UseShellExecute=false,CreateNoWindow=true,RedirectStandardOutput=true,RedirectStandardError=true};
  foreach(var arg in new[]{"-NoProfile","-NonInteractive","-EncodedCommand",Convert.ToBase64String(Encoding.Unicode.GetBytes(command))})psi.ArgumentList.Add(arg);
  psi.Environment["AUTOCLICK_SIGNATURE_FILE"]=Path.GetFullPath(path);
  using var proc=Process.Start(psi)??throw new InvalidDataException(error);
  var stdout=proc.StandardOutput.ReadToEndAsync();
  var stderr=proc.StandardError.ReadToEndAsync();
  if(!proc.WaitForExit(45000)){try{proc.Kill(true);}catch{}throw new InvalidDataException("Проверка подписи не завершилась");}
  var signer=stdout.GetAwaiter().GetResult().Trim();
  _=stderr.GetAwaiter().GetResult();
  if(proc.ExitCode!=0||signer.Length!=64||!signer.All(Uri.IsHexDigit))throw new InvalidDataException(error);
  return signer;
 }
 public static async Task<string> DownloadVerifiedAsync(UpdatePolicy.Release release,CancellationToken token){
  // Refuse before downloading if the installed copy is unsigned.
  await Task.Run(InstalledSigner,token);
  using var deadline=CancellationTokenSource.CreateLinkedTokenSource(token);deadline.CancelAfter(TimeSpan.FromMinutes(5));token=deadline.Token;
  string folder=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"ProjectManagerPro","updates",Guid.NewGuid().ToString("N"));
  Directory.CreateDirectory(folder);
  string path=Path.Combine(folder,"ProjectManagerPro-setup.exe");
  try{
   using var response=await OpenAsset(release.Url,token);
   if(response.Content.Headers.ContentLength is long length&&length!=release.Size)throw new InvalidDataException("Размер файла не совпадает");
   using(var input=await response.Content.ReadAsStreamAsync(token))
   using(var output=new FileStream(path,FileMode.CreateNew,FileAccess.Write,FileShare.None,65536,true)){
    byte[] buf=new byte[65536];long total=0;int n;
    while((n=await input.ReadAsync(buf,token))>0){
     total+=n;if(total>release.Size||total>UpdatePolicy.MaximumBytes)throw new InvalidDataException("Размер обновления превышен");
     await output.WriteAsync(buf.AsMemory(0,n),token);
    }
    if(total!=release.Size)throw new InvalidDataException("Файл загружен не полностью");
   }
   await VerifyAsync(path,release,token);
   return path;
  }catch{try{Directory.Delete(folder,true);}catch{}throw;}
 }
 public static async Task VerifyAsync(string path,UpdatePolicy.Release release,CancellationToken token){
  if(release.Version<=Current)throw new InvalidDataException("Установлена не более ранняя версия");
  using(var stream=new FileStream(path,FileMode.Open,FileAccess.Read,FileShare.Read)){
   if(stream.Length!=release.Size)throw new InvalidDataException("Размер файла не совпадает");
   var hash=Convert.ToHexString(await SHA256.HashDataAsync(stream,token)).ToLowerInvariant();
   if(hash!=release.Sha256)throw new InvalidDataException("SHA-256 не совпадает");
  }
  await Task.Run(()=>{
   token.ThrowIfCancellationRequested();
   string installed=InstalledSigner();
   var signer=TrustedSigner(path,"Подпись установщика не прошла проверку Windows");
   if(!string.Equals(installed,signer,StringComparison.Ordinal))throw new InvalidDataException("Подпись издателя отличается. Установка отменена.");
  },token);
 }
}
