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
 details.Controls.Add(new Label { Text="Интервал, сек." });var interval=new NumericUpDown { Minimum=1,Maximum=3600,Value=profile.IntervalSeconds };details.Controls.Add(interval);
 var limit=new NumericUpDown { Minimum=1,Maximum=1000,Value=profile.MaxIterations };details.Controls.Add(new Label{Text="Лимит итераций"});details.Controls.Add(limit);
 var opacity=new TrackBar { Minimum=20,Maximum=100,Value=profile.Opacity,Width=205 };opacity.ValueChanged+=(_,_)=>Opacity=opacity.Value/100.0;
 details.Controls.Add(new Label { Text="Прозрачность" });details.Controls.Add(opacity);root.Controls.Add(details);Controls.Add(root);
 Opacity=profile.Opacity/100.0;
 var saveTimer=new System.Windows.Forms.Timer{Interval=500};
 void Save(){try{profile=profile with {Command=command.Text,IntervalSeconds=(int)interval.Value,MaxIterations=(int)limit.Value,Opacity=opacity.Value};ProfileStore.Save(profile);}catch(Exception){Text="Project Manager Pro — настройки не сохранены";}}
 void Schedule(){saveTimer.Stop();saveTimer.Start();}
 saveTimer.Tick+=(_,_)=>{saveTimer.Stop();Save();};
 command.TextChanged+=(_,_)=>Schedule();interval.ValueChanged+=(_,_)=>Schedule();limit.ValueChanged+=(_,_)=>Schedule();opacity.ValueChanged+=(_,_)=>Schedule();
 FormClosing+=(_,_)=>{saveTimer.Stop();Save();saveTimer.Dispose();};
 expand.Click+=(_,_)=>{details.Visible=!details.Visible;expand.Text=details.Visible?"▲":"▼";};
 toggle.Click+=(_,_)=>MessageBox.Show("Исполнительный модуль пока не подключён.");
 }
}
