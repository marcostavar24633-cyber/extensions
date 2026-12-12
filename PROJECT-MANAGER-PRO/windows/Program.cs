using System.Drawing;
using System.Windows.Forms;
using System;
ApplicationConfiguration.Initialize();
Application.Run(new PanelWindow());
class PanelWindow : Form {
 readonly Button toggle = new() { Text="СТОП", BackColor=Color.Firebrick, ForeColor=Color.White, Width=160 };
 readonly Button expand = new() { Text="▼", Width=45 };
 readonly FlowLayoutPanel details = new() { FlowDirection=FlowDirection.TopDown, AutoSize=true, Visible=false };
 public PanelWindow() {
 Text="Project Manager Pro"; TopMost=true; FormBorderStyle=FormBorderStyle.FixedToolWindow; AutoSize=true; AutoSizeMode=AutoSizeMode.GrowAndShrink;
 var root=new FlowLayoutPanel { FlowDirection=FlowDirection.TopDown, AutoSize=true, Dock=DockStyle.Fill, WrapContents=false };
 var bar=new FlowLayoutPanel { AutoSize=true }; bar.Controls.Add(toggle);bar.Controls.Add(expand);root.Controls.Add(bar);
 details.Controls.Add(new Label { Text="Команда" });details.Controls.Add(new TextBox { Text="Продолжай разработку", Width=205 });
 details.Controls.Add(new Label { Text="Интервал, сек." });details.Controls.Add(new NumericUpDown { Minimum=1,Maximum=3600,Value=10 });
 var opacity=new TrackBar { Minimum=20,Maximum=100,Value=100,Width=205 };opacity.ValueChanged+=(_,_)=>Opacity=opacity.Value/100.0;
 details.Controls.Add(new Label { Text="Прозрачность" });details.Controls.Add(opacity);root.Controls.Add(details);Controls.Add(root);
 expand.Click+=(_,_)=>{details.Visible=!details.Visible;expand.Text=details.Visible?"▲":"▼";};
 toggle.Click+=(_,_)=>MessageBox.Show("Исполнительный модуль пока не подключён.");
 }
}
