using System.Diagnostics;
using System.IO;
using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Threading;
using System.Windows.Input;
using Forms=System.Windows.Forms;

namespace ProjectManagerPro;
public partial class PanelWindow : Window {
 readonly SessionEngine engine=new();
 readonly DispatcherTimer saveTimer=new(){Interval=TimeSpan.FromMilliseconds(500)};
 readonly CancellationTokenSource lifetime=new();
 readonly Forms.NotifyIcon tray;
 Profile profile=new();
 CancellationTokenSource? session,modelAction;
 bool initialized,closing,updateBusy;
 UpdatePolicy.Release? available;
 string? prepared;
 public PanelWindow(){
  InitializeComponent();
  try{profile=ProfileStore.Load();}catch{Summary.Text="Профиль недоступен; стандартные настройки";}
  ApplyProfile(profile);
  RefreshTargets();RefreshFavorites();
  Details.MaxHeight=Math.Max(120,SystemParameters.WorkArea.Height-140);
  SaveEvents();
  DragHandle.MouseLeftButtonDown+=(_,e)=>{if(e.ButtonState==MouseButtonState.Pressed)try{DragMove();}catch(InvalidOperationException){}};
  Expand.Click+=(_,_)=>ShowDetails(Details.Visibility!=Visibility.Visible);
  AlwaysOnTop.Checked+=(_,_)=>Topmost=true;
  AlwaysOnTop.Unchecked+=(_,_)=>Topmost=false;
  Refresh.Click+=(_,_)=>RefreshTargets();
  Targets.SelectionChanged+=(_,_)=>{if(session==null&&modelAction==null){Summary.Text=Targets.SelectedItem is WindowDiscovery.Target t?"Привязано · "+t.Name:"Выберите окно ChatGPT";UpdateRecommendation();}};
  AddFavorite.Click+=(_,_)=>ChangeFavorites(false);
  DeleteFavorite.Click+=(_,_)=>ChangeFavorites(true);
  UseFavorite.Click+=(_,_)=>{if(Favorites.SelectedItem is string value)CommandBox.Text=value;};
  Import.Click+=(_,_)=>{var d=new Microsoft.Win32.OpenFileDialog{Filter="JSON (*.json)|*.json"};if(d.ShowDialog(this)==true)try{profile=ProfileStore.Import(d.FileName);ApplyProfile(profile);SaveProfile();}catch{MessageBox.Show("Некорректный профиль");}};
  Export.Click+=(_,_)=>{var d=new Microsoft.Win32.SaveFileDialog{Filter="JSON (*.json)|*.json",FileName="profile.json"};if(d.ShowDialog(this)==true)try{ProfileStore.Export(d.FileName,ReadProfile());}catch{MessageBox.Show("Не удалось экспортировать профиль");}};
  Recommendation.TextChanged+=(_,_)=>UpdateRecommendation();
  ApplyModel.Click+=async (_,_)=>await PickModel();
  Toggle.Click+=async (_,_)=>await RunSession();
  Update.Click+=async (_,_)=>{if(available==null)await CheckUpdate();else await PrepareUpdate();};
  InstallUpdate.Click+=async (_,_)=>await InstallPrepared();
  HidePanel.Click+=(_,_)=>Hide();
  tray=new Forms.NotifyIcon{Icon=System.Drawing.SystemIcons.Application,Text="AutoClick Pro",Visible=true};
  var menu=new Forms.ContextMenuStrip();
  menu.Items.Add("Показать панель",null,(_,_)=>Dispatcher.Invoke(()=>{Show();Activate();}));
  menu.Items.Add("Скрыть панель",null,(_,_)=>Dispatcher.Invoke(Hide));
  menu.Items.Add("Остановить сессию",null,(_,_)=>Dispatcher.Invoke(()=>{session?.Cancel();modelAction?.Cancel();}));
  menu.Items.Add("Выход",null,(_,_)=>Dispatcher.Invoke(Close));
  tray.ContextMenuStrip=menu;
  tray.DoubleClick+=(_,_)=>Dispatcher.Invoke(()=>{Show();Activate();});
  Closing+=(_,_)=>{
   closing=true;lifetime.Cancel();session?.Cancel();modelAction?.Cancel();
   saveTimer.Stop();SaveProfile();
  };
  Closed+=(_,_)=>{tray.Visible=false;tray.Dispose();menu.Dispose();};
  initialized=true;
  UpdateRecommendation();
  Loaded+=async (_,_)=>await CheckUpdate();
 }
 void ShowDetails(bool show){
  Details.Visibility=show?Visibility.Visible:Visibility.Collapsed;
  Expand.Content=show?"⌃":"⌄";
  if(show){Details.BeginAnimation(UIElement.OpacityProperty,new DoubleAnimation(0,1,TimeSpan.FromMilliseconds(170)));}
  else Details.BeginAnimation(UIElement.OpacityProperty,null);
 }
 void RefreshTargets(){
  var previous=Targets.SelectedItem as WindowDiscovery.Target;
  var all=WindowDiscovery.Scan().ToArray();
  Targets.ItemsSource=all;
  Targets.SelectedIndex=previous==null?-1:Array.FindIndex(all,x=>x.Handle==previous.Handle&&x.ProcessId==previous.ProcessId);
 }
 void RefreshFavorites(){
  try{Favorites.ItemsSource=FavoritesStore.Load();Favorites.SelectedIndex=-1;}
  catch{Summary.Text="Не удалось загрузить избранное";}
 }
 void ChangeFavorites(bool remove){
  try{var items=FavoritesStore.Load();
   if(remove){if(Favorites.SelectedItem is string selected)FavoritesStore.Save(items.Where(x=>x!=selected));}
   else FavoritesStore.Save(new[]{CommandBox.Text.Trim()}.Concat(items));
   RefreshFavorites();
  }catch{MessageBox.Show("Не удалось сохранить избранное");}
 }
 void ApplyProfile(Profile p){
  CommandBox.Text=p.Command;Interval.Text=p.IntervalSeconds.ToString();Limit.Text=p.MaxIterations.ToString();
  OpacitySlider.Value=p.Opacity;SizeSlider.Value=p.Size;ApplySize();
 }
 void ApplySize(){Opacity=OpacitySlider.Value/100;Width=Math.Clamp(340*SizeSlider.Value/100,300,450);}
 int ReadNumber(string source,int min,int max){
  if(!int.TryParse(source,out var value)||value<min||value>max)throw new InvalidDataException("Некорректный интервал или лимит");
  return value;
 }
 Profile ReadProfile()=>ProfileStore.Validate(profile with{Command=CommandBox.Text,IntervalSeconds=ReadNumber(Interval.Text,1,3600),MaxIterations=ReadNumber(Limit.Text,1,1000),Opacity=(int)OpacitySlider.Value,Size=(int)SizeSlider.Value});
 void SaveProfile(){try{var next=ReadProfile();ProfileStore.Save(next);profile=next;}catch{if(!closing)Summary.Text="Настройки не сохранены; проверьте поля";}}
 void SaveEvents(){
  void Schedule(){if(!initialized)return;saveTimer.Stop();saveTimer.Start();}
  CommandBox.TextChanged+=(_,_)=>Schedule();Interval.TextChanged+=(_,_)=>Schedule();Limit.TextChanged+=(_,_)=>Schedule();
  OpacitySlider.ValueChanged+=(_,_)=>{ApplySize();Schedule();};SizeSlider.ValueChanged+=(_,_)=>{ApplySize();Schedule();};
  saveTimer.Tick+=(_,_)=>{saveTimer.Stop();SaveProfile();};
 }
 void ControlsState(){
  bool idle=session==null&&modelAction==null&&!updateBusy;
  Targets.IsEnabled=Refresh.IsEnabled=Import.IsEnabled=idle;
  Recommendation.IsEnabled=modelAction==null;
  Toggle.IsEnabled=modelAction==null&&!updateBusy;
  Update.IsEnabled=idle;
  InstallUpdate.IsEnabled=idle&&prepared!=null;
  ApplyModel.IsEnabled=idle&&Targets.SelectedItem is WindowDiscovery.Target&&ModelRecommendation.Parse(Recommendation.Text) is ModelRecommendation.Level next&&next!=ModelRecommendation.Level.Stop;
 }
 void UpdateRecommendation(){
  var next=ModelRecommendation.Parse(Recommendation.Text);
  ModelStatus.Text=next switch{null=>"Нет однозначной рекомендации",ModelRecommendation.Level.Stop=>"STOP: автоматическое действие запрещено",_=>"Следующий режим: "+next};
  if(next==ModelRecommendation.Level.Stop)session?.Cancel();
  ControlsState();
 }
 async Task PickModel(){
  if(session!=null||modelAction!=null||updateBusy||Targets.SelectedItem is not WindowDiscovery.Target target)return;
  if(ModelRecommendation.Parse(Recommendation.Text) is not ModelRecommendation.Level wanted||wanted==ModelRecommendation.Level.Stop)return;
  using var cts=new CancellationTokenSource();modelAction=cts;ControlsState();
  ModelStatus.Text="Вернитесь в выбранное окно ChatGPT (8 сек.)";
  try{
   var result=await Task.Run(()=>WindowsModelPicker.ApplyAsync(target,wanted,cts.Token),cts.Token);
   if(!closing)ModelStatus.Text=result.Message;
  }catch(OperationCanceledException){if(!closing)ModelStatus.Text="Отменено";}
  finally{modelAction=null;if(!closing){ControlsState();ApplyModel.IsEnabled=false;}}
 }
 async Task RunSession(){
  if(session!=null){session.Cancel();return;}
  if(modelAction!=null||updateBusy)return;
  if(!string.IsNullOrWhiteSpace(Recommendation.Text)){MessageBox.Show("MODEL_NEXT проверяется отдельно. Очистите поле только после ручной проверки режима.");return;}
  if(Targets.SelectedItem is not WindowDiscovery.Target target||!string.Equals(target.Name,"ChatGPT",StringComparison.OrdinalIgnoreCase)){MessageBox.Show("Выберите окно ChatGPT");return;}
  try{ReadProfile();}catch{MessageBox.Show("Проверьте команду, интервал и лимит");return;}
  using var cts=new CancellationTokenSource();session=cts;ControlsState();ShowDetails(false);
  var inspector=new AutomationInspector();
  try{
   await engine.RunAsync(()=>{var p=ReadProfile();return new(p.Command,p.IntervalSeconds,p.MaxIterations);},
    (command,token)=>Task.Run(()=>{token.ThrowIfCancellationRequested();return inspector.Prepare(target,command,token);},token),
    state=>{
     if(closing)return;
     Toggle.Content=state.Running?"СТОП":"ПУСК";
     Toggle.Background=(Brush)FindResource(state.Running?"Green":"Red");
     Summary.Text=$"Отправлено: {state.Completed} · {state.Reason}"+(state.RemainingSeconds>0?$" · {state.RemainingSeconds} с":"");
    },cts.Token);
  }finally{session=null;if(!closing){UpdateRecommendation();ControlsState();}}
 }
 async Task CheckUpdate(){
  if(closing||updateBusy||session!=null||modelAction!=null)return;
  updateBusy=true;ControlsState();UpdateStatus.Text="Проверяю Windows-канал…";
  try{
   available=await WindowsUpdate.CheckAsync(lifetime.Token);
   if(closing)return;
   UpdateStatus.Text=available==null?$"Версия {WindowsUpdate.Current} · новых выпусков не найдено":$"Доступна версия {available.Version}";
   Update.Content=available==null?"Проверить обновление":"Скачать и проверить";
  }catch(OperationCanceledException){}catch{if(!closing)UpdateStatus.Text="Канал недоступен. Повторите проверку.";}
  finally{updateBusy=false;if(!closing)ControlsState();}
 }
 async Task PrepareUpdate(){
  if(closing||available==null||updateBusy||session!=null||modelAction!=null)return;
  updateBusy=true;ControlsState();UpdateStatus.Text="Скачиваю и проверяю подпись…";
  try{
   prepared=await WindowsUpdate.DownloadVerifiedAsync(available,lifetime.Token);
   if(closing)return;
   UpdateStatus.Text="SHA-256 и подпись проверены";
   InstallUpdate.Visibility=Visibility.Visible;
  }catch(OperationCanceledException){}catch(Exception ex){if(!closing){prepared=null;InstallUpdate.Visibility=Visibility.Collapsed;UpdateStatus.Text=ex is InvalidDataException?ex.Message:"Не удалось подготовить обновление";}}
  finally{updateBusy=false;if(!closing)ControlsState();}
 }
 async Task InstallPrepared(){
  if(closing||prepared==null||available==null||session!=null||modelAction!=null||updateBusy)return;
  if(MessageBox.Show("Закрыть AutoClick Pro и запустить проверенный установщик?","Обновление",MessageBoxButton.YesNo)!=MessageBoxResult.Yes)return;
  updateBusy=true;ControlsState();
  try{
   await WindowsUpdate.VerifyAsync(prepared,available,lifetime.Token);
   if(closing)return;
   Process.Start(new ProcessStartInfo(prepared){UseShellExecute=true});
   Close();
  }catch(OperationCanceledException){}catch{if(!closing)UpdateStatus.Text="Установка отменена: проверка или запуск не удались.";}
  finally{updateBusy=false;if(!closing)ControlsState();}
 }
}
