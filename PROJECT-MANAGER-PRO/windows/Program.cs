using ProjectManagerPro;
using System.Drawing;
using System.Windows.Forms;
using System;
ApplicationConfiguration.Initialize();
Application.Run(new PanelWindow());
class PanelWindow : Form {
 readonly Button toggle = new() { Text="СТОП", BackColor=Color.Firebrick, ForeColor=Color.White, Width=160 };
 readonly Button expand = new() { Text="▼", Width=45 };
 readonly FlowLayoutPanel details = new() { FlowDirection=FlowDirection.TopDown, AutoSize=true, Visible=false };
 Profile profile=new();
 public PanelWindow() {
 try{profile=ProfileStore.Load();}catch(Exception){MessageBox.Show("Не удалось загрузить профиль. Используются стандартные настройки.");}
 Text="Project Manager Pro"; TopMost=true; FormBorderStyle=FormBorderStyle.FixedToolWindow; AutoSize=true; AutoSizeMode=AutoSizeMode.GrowAndShrink;
 var root=new FlowLayoutPanel { FlowDirection=FlowDirection.TopDown, AutoSize=true, Dock=DockStyle.Fill, WrapContents=false };
 var bar=new FlowLayoutPanel { AutoSize=true }; bar.Controls.Add(toggle);bar.Controls.Add(expand);root.Controls.Add(bar);
 var targets=new ComboBox{DropDownStyle=ComboBoxStyle.DropDownList,Width=205,DisplayMember="Title"};
 void RefreshTargets(){
  var previous=targets.SelectedItem as WindowDiscovery.Target;
  var items=WindowDiscovery.Scan().ToArray();
  targets.DataSource=items;
  targets.SelectedIndex=previous==null?-1:Array.FindIndex(items,x=>x.Handle==previous.Handle&&x.ProcessId==previous.ProcessId);
 }
 details.Controls.Add(new Label{Text="Открытые приложения"});details.Controls.Add(targets);
 var refresh=new Button{Text="Обновить список",AutoSize=true};refresh.Click+=(_,_)=>RefreshTargets();details.Controls.Add(refresh);
 RefreshTargets();
 details.Controls.Add(new Label { Text="Команда" });var command=new TextBox { Text=profile.Command, Width=205 };details.Controls.Add(command);
 var favorites=new ComboBox{DropDownStyle=ComboBoxStyle.DropDownList,Width=205};details.Controls.Add(favorites);
 void RefreshFavorites(){try{favorites.DataSource=FavoritesStore.Load();favorites.SelectedIndex=-1;}catch(Exception){Text="Не удалось загрузить избранное";}}
 void ChangeFavorites(bool remove){try{var items=FavoritesStore.Load();if(remove){if(favorites.SelectedItem is string selected)FavoritesStore.Save(items.Where(x=>x!=selected));}else FavoritesStore.Save(new[]{command.Text.Trim()}.Concat(items));RefreshFavorites();}catch(Exception){MessageBox.Show("Не удалось сохранить избранное");}}
 var favoriteBar=new FlowLayoutPanel{AutoSize=true};
 var addFavorite=new Button{Text="Сохранить"};addFavorite.Click+=(_,_)=>ChangeFavorites(false);
 var useFavorite=new Button{Text="Применить"};useFavorite.Click+=(_,_)=>{if(favorites.SelectedItem is string selected)command.Text=selected;};
 var deleteFavorite=new Button{Text="Удалить"};deleteFavorite.Click+=(_,_)=>ChangeFavorites(true);
 favoriteBar.Controls.AddRange(new Control[]{addFavorite,useFavorite,deleteFavorite});details.Controls.Add(favoriteBar);RefreshFavorites();
 details.Controls.Add(new Label { Text="Интервал, сек." });var interval=new NumericUpDown { Minimum=1,Maximum=3600,Value=profile.IntervalSeconds };details.Controls.Add(interval);
 var limit=new NumericUpDown { Minimum=1,Maximum=1000,Value=profile.MaxIterations };details.Controls.Add(new Label{Text="Лимит итераций"});details.Controls.Add(limit);
 var opacity=new TrackBar { Minimum=20,Maximum=100,Value=profile.Opacity,Width=205 };opacity.ValueChanged+=(_,_)=>Opacity=opacity.Value/100.0;
 details.Controls.Add(new Label { Text="Прозрачность" });details.Controls.Add(opacity);root.Controls.Add(details);Controls.Add(root);
 Opacity=profile.Opacity/100.0;
 var size=new TrackBar{Minimum=70,Maximum=130,Value=profile.Size,Width=205};details.Controls.Add(new Label{Text="Размер панели"});details.Controls.Add(size);
 void ApplySize(){toggle.Width=160*size.Value/100;expand.Width=45*size.Value/100;}
 ApplySize();size.ValueChanged+=(_,_)=>ApplySize();
 var saveTimer=new System.Windows.Forms.Timer{Interval=500};
 void Save(){try{profile=profile with {Command=command.Text,IntervalSeconds=(int)interval.Value,MaxIterations=(int)limit.Value,Opacity=opacity.Value,Size=size.Value};ProfileStore.Save(profile);}catch(Exception){Text="Project Manager Pro — настройки не сохранены";}}
 var transfer=new FlowLayoutPanel{AutoSize=true};
 var import=new Button{Text="Импорт"};var export=new Button{Text="Экспорт"};
 import.Click+=(_,_)=>{using var dialog=new OpenFileDialog{Filter="JSON (*.json)|*.json"};if(dialog.ShowDialog()!=DialogResult.OK)return;try{var loaded=ProfileStore.Import(dialog.FileName);profile=loaded;command.Text=loaded.Command;interval.Value=loaded.IntervalSeconds;limit.Value=loaded.MaxIterations;opacity.Value=loaded.Opacity;size.Value=loaded.Size;Save();}catch(Exception){MessageBox.Show("Некорректный профиль");}};
 export.Click+=(_,_)=>{using var dialog=new SaveFileDialog{Filter="JSON (*.json)|*.json",FileName="profile.json"};if(dialog.ShowDialog()!=DialogResult.OK)return;try{ProfileStore.Export(dialog.FileName,profile with{Command=command.Text,IntervalSeconds=(int)interval.Value,MaxIterations=(int)limit.Value,Opacity=opacity.Value,Size=size.Value});}catch(Exception){MessageBox.Show("Не удалось экспортировать профиль");}};
 transfer.Controls.AddRange(new Control[]{import,export});details.Controls.Add(transfer);
 void Schedule(){saveTimer.Stop();saveTimer.Start();}
 saveTimer.Tick+=(_,_)=>{saveTimer.Stop();Save();};
 command.TextChanged+=(_,_)=>Schedule();interval.ValueChanged+=(_,_)=>Schedule();limit.ValueChanged+=(_,_)=>Schedule();opacity.ValueChanged+=(_,_)=>Schedule();size.ValueChanged+=(_,_)=>Schedule();
 FormClosing+=(_,_)=>{saveTimer.Stop();Save();saveTimer.Dispose();};
 expand.Click+=(_,_)=>{details.Visible=!details.Visible;expand.Text=details.Visible?"▲":"▼";};
 var tray=new NotifyIcon{Icon=SystemIcons.Application,Text="Project Manager Pro",Visible=true};
 var trayMenu=new ContextMenuStrip();
 trayMenu.Items.Add("Показать панель",null,(_,_)=>{Show();WindowState=FormWindowState.Normal;Activate();});
 trayMenu.Items.Add("Скрыть панель",null,(_,_)=>Hide());
 trayMenu.Items.Add("Выход",null,(_,_)=>Close());
 tray.ContextMenuStrip=trayMenu;
 tray.DoubleClick+=(_,_)=>{Show();WindowState=FormWindowState.Normal;Activate();};
 FormClosed+=(_,_)=>{tray.Visible=false;tray.Dispose();trayMenu.Dispose();};
 var engine=new SessionEngine();
 CancellationTokenSource? session=null;
 var diagnostic=new Label{AutoSize=true,Text="Остановлено"};details.Controls.Add(diagnostic);
 var recommendationBox=new TextBox{Multiline=true,Width=205,Height=65,ScrollBars=ScrollBars.Vertical};
 details.Controls.Add(new Label{Text="MODEL_NEXT: вставьте завершённый ответ",AutoSize=true});
 details.Controls.Add(recommendationBox);
 var modelStatus=new Label{AutoSize=true,MaximumSize=new Size(240,0),Text="Нет рекомендации"};details.Controls.Add(modelStatus);
 var applyModel=new Button{Text="Выбрать рекомендованную модель",AutoSize=true,Enabled=false};details.Controls.Add(applyModel);
 CancellationTokenSource? modelAction=null;
 void UpdateRecommendation(){
  var next=ModelRecommendation.Parse(recommendationBox.Text);
  modelStatus.Text=next switch {null=>"Нет однозначной рекомендации",ModelRecommendation.Level.Stop=>"STOP: автоматическое действие запрещено",_=>"Следующий режим: "+next};
  if(next==ModelRecommendation.Level.Stop)session?.Cancel();
  applyModel.Enabled=next!=null&&next!=ModelRecommendation.Level.Stop&&session==null&&modelAction==null;
 }
 recommendationBox.TextChanged+=(_,_)=>UpdateRecommendation();
 applyModel.Click+=async (_,_)=>{
  if(session!=null||modelAction!=null||targets.SelectedItem is not WindowDiscovery.Target target)return;
  if(ModelRecommendation.Parse(recommendationBox.Text) is not ModelRecommendation.Level wanted||wanted==ModelRecommendation.Level.Stop)return;
  using var cts=new CancellationTokenSource();modelAction=cts;
  applyModel.Enabled=false;toggle.Enabled=false;targets.Enabled=false;refresh.Enabled=false;recommendationBox.Enabled=false;
  modelStatus.Text="Вернитесь в выбранное окно ChatGPT (8 сек.)";
  try{
   var result=await Task.Run(()=>WindowsModelPicker.ApplyAsync(target,wanted,cts.Token),cts.Token);
   if(!IsDisposed&&!Disposing)modelStatus.Text=result.Message;
  }catch(OperationCanceledException){}
  finally{
   modelAction=null;
   if(!IsDisposed&&!Disposing){targets.Enabled=true;refresh.Enabled=true;toggle.Enabled=true;recommendationBox.Enabled=true;applyModel.Enabled=false;}
  }
 };
 FormClosing+=(_,_)=>modelAction?.Cancel();

 toggle.Click+=async (_,_)=>{
  if(session!=null){session.Cancel();return;}
  if(modelAction!=null)return;
  if(!string.IsNullOrWhiteSpace(recommendationBox.Text)){MessageBox.Show("MODEL_NEXT: выбор модели тестируется отдельно. Очистите поле только после ручной проверки режима и решения о запуске обычной сессии.");return;}
  if(targets.SelectedItem is not WindowDiscovery.Target target){MessageBox.Show("Выберите окно ChatGPT");return;}
  if(!string.Equals(target.Name,"ChatGPT",StringComparison.OrdinalIgnoreCase)){MessageBox.Show("Поддерживается только ChatGPT");return;}
  using var cts=new CancellationTokenSource();session=cts;
  var inspector=new AutomationInspector();
  targets.Enabled=false;refresh.Enabled=false;applyModel.Enabled=false;
  details.Visible=false;expand.Text="▼";
  try{
   await engine.RunAsync(()=>new SessionEngine.Config(command.Text,(int)interval.Value,(int)limit.Value),
    (text,token)=>Task.Run(()=>{token.ThrowIfCancellationRequested();return inspector.Prepare(target,text,token);},token),
    state=>{if(IsDisposed||Disposing)return;toggle.Text=state.Running?"РАБОТАЕТ":"СТОП";toggle.BackColor=state.Running?Color.ForestGreen:Color.Firebrick;diagnostic.Text=$"Отправлено: {state.Completed} {state.Reason}"+(state.RemainingSeconds>0?$" · {state.RemainingSeconds} с":"");},cts.Token);
  }finally{session=null;if(!IsDisposed&&!Disposing){targets.Enabled=true;refresh.Enabled=true;UpdateRecommendation();}}
 };
 trayMenu.Items.Insert(2,new ToolStripMenuItem("Остановить сессию",null,(_,_)=>{session?.Cancel();modelAction?.Cancel();}));
 FormClosing+=(_,_)=>session?.Cancel();
 }
}
