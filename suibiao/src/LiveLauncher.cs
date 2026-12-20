using System;
using System.Linq;
using System.IO;
using System.Diagnostics;
using System.Windows.Forms;
using System.Drawing;
using System.Collections.Generic;
using System.Text;
using System.Text.RegularExpressions;
using System.Xml.Linq;
using System.Reflection;

class LiveLauncher:Form {
    ComboBox loc=new ComboBox();
    TextBox doc=new TextBox();
    string bridge=Path.Combine(ElanPaths.Root,"SuiBiaoPanel.jar");
    void TextAt(string text,int y,int size=10){
        Controls.Add(new Label{Left=22,Top=y,Width=540,Height=30,Text=text,Font=new Font("Microsoft YaHei UI",size),ForeColor=Color.FromArgb(35,60,85)});
    }
    void Btn(string name,int x,int y,int w,Action act,bool main=false){
        var b=new Button{Text=name,Left=x,Top=y,Width=w,Height=36,FlatStyle=FlatStyle.Flat,BackColor=main?Color.FromArgb(12,113,98):Color.FromArgb(229,237,245),ForeColor=main?Color.White:Color.FromArgb(31,52,74)};
        b.FlatAppearance.BorderSize=0;b.Click+=(s,e)=>{try{act();}catch(Exception ex){MessageBox.Show(this,ex.Message,"随标联动");}};
        Controls.Add(b);if(main)AcceptButton=b;
    }
    void Pick(bool exe){
        using(var d=new OpenFileDialog{Title=exe?"选择安装目录里的 ELAN 主程序":"打开项目或从 MP4 新建",Filter=exe?"ELAN|ELAN*.exe":"ELAN 标注或 MP4 视频|*.eaf;*.mp4"}){
            if(d.ShowDialog(this)!=DialogResult.OK)return;
            if(exe)loc.Text=d.FileName;else doc.Text=d.FileName;
        }
    }
    public LiveLauncher(string[] args){
        Font=new Font("Microsoft YaHei UI",10);AutoScaleMode=AutoScaleMode.Dpi;
        Text="随标联动  ·  启动 ELAN";BackColor=Color.White;FormBorderStyle=FormBorderStyle.FixedDialog;MaximizeBox=false;
        StartPosition=FormStartPosition.CenterScreen;ClientSize=new Size(590,345);
        TextAt("随标  ×  ELAN",22,15);
        TextAt("ELAN 主程序    ·    自动查找，也可手动选择",70);
        loc.SetBounds(22,100,448,30);loc.Items.AddRange(ElanPaths.Candidates().Cast<object>().ToArray());
        if(loc.Items.Count>0)loc.SelectedIndex=0;
        Controls.Add(loc);Btn("浏览",480,95,86,()=>Pick(true));
        TextAt("打开 EAF，或选 MP4 新建 16 层项目    ·    也可留空",151);
        doc.SetBounds(22,182,448,30);if(args.Length>0)doc.Text=Path.GetFullPath(args[0]);
        Controls.Add(doc);Btn("选择",480,177,86,()=>Pick(false));
        TextAt("同一项目只在一个窗口编辑。改动由 ELAN 保存。",226);
        Btn("启动联动",410,280,156,Launch,true);Btn("取消",22,280,84,Close);
        AllowDrop=true;DragEnter+=(s,e)=>{if(e.Data.GetDataPresent(DataFormats.FileDrop))e.Effect=DragDropEffects.Copy;};
        DragDrop+=(s,e)=>{var f=((string[])e.Data.GetData(DataFormats.FileDrop))[0];if(ElanPaths.Valid(f))loc.Text=f;else doc.Text=f;};
    }
    static string Q(string s){if(s.Contains("\""))throw new Exception("路径格式有误。");return "\""+s+"\"";}
    static XElement Asset(string name){
        using(var f=Assembly.GetExecutingAssembly().GetManifestResourceStream(name))return XElement.Load(f);
    }
    static string NewProject(string video){
        string stem=Path.Combine(Path.GetDirectoryName(video),Path.GetFileNameWithoutExtension(video)+"_联动");
        string file=stem+".eaf";
        for(int i=2;File.Exists(file)||File.Exists(Path.ChangeExtension(file,".pfsx"));i++)file=stem+"_"+i+".eaf";
        XNamespace xsi="http://www.w3.org/2001/XMLSchema-instance";
        var root=new XElement("ANNOTATION_DOCUMENT",new XAttribute("AUTHOR",""),new XAttribute("DATE",DateTimeOffset.Now.ToString("yyyy-MM-ddTHH:mm:sszzz")),
          new XAttribute("FORMAT","3.0"),new XAttribute("VERSION","3.0"),new XAttribute(XNamespace.Xmlns+"xsi",xsi),
          new XAttribute(xsi+"noNamespaceSchemaLocation","http://www.mpi.nl/tools/elan/EAFv3.0.xsd"),
          new XElement("HEADER",new XAttribute("MEDIA_FILE",""),new XAttribute("TIME_UNITS","milliseconds"),
            new XElement("MEDIA_DESCRIPTOR",new XAttribute("MEDIA_URL",new Uri(video).AbsoluteUri),new XAttribute("MIME_TYPE","video/mp4"),new XAttribute("RELATIVE_MEDIA_URL","./"+Path.GetFileName(video))),
            new XElement("PROPERTY",new XAttribute("NAME","URN"),"urn:nl-mpi-tools-elan-eaf:"+Guid.NewGuid()),
            new XElement("PROPERTY",new XAttribute("NAME","lastUsedAnnotationId"),"0")),new XElement("TIME_ORDER"));
        foreach(var t in Asset("defaults.xml").Elements("Tier"))
            root.Add(new XElement("TIER",new XAttribute("TIER_ID",(string)t.Attribute("name")),new XAttribute("LINGUISTIC_TYPE_REF",(string)t.Attribute("type"))));
        root.Add(Asset("types.xml").Elements());
        using(var f=new FileStream(file,FileMode.CreateNew,FileAccess.Write))root.Save(f);
        using(var f=new FileStream(Path.ChangeExtension(file,".pfsx"),FileMode.CreateNew,FileAccess.Write))Asset("prefs.xml").Save(f);
        return file;
    }
    void Launch(){
        string exe=loc.Text.Trim().Trim('"'),file=doc.Text.Trim().Trim('"');
        if(!ElanPaths.Valid(exe))throw new Exception("请选择带有 app、runtime 目录的 ELAN 主程序。已测试 ELAN 7.1。");
        if(!File.Exists(bridge))throw new Exception("随标联动程序旁缺少 SuiBiaoPanel.jar。");
        if(file.Length>0){
            if(!File.Exists(file)||!Regex.IsMatch(file,@"\.(mp4|eaf)$",RegexOptions.IgnoreCase))throw new Exception("请选择存在的 EAF 或 MP4 文件。");
            file=Path.GetFullPath(file);
            if(Process.GetProcesses().Any(p=>{try{return p.MainWindowTitle.StartsWith("ELAN ")&&p.MainWindowTitle.EndsWith(Path.GetFileName(file),StringComparison.OrdinalIgnoreCase);}catch{return false;}}))
                throw new Exception("已有 ELAN 窗口打开同名项目。请先保存并关闭该项目，或选择另外一份副本。");
        }
        exe=Path.GetFullPath(exe);
        var root=Path.GetDirectoryName(exe);var app=Path.Combine(root,"app");
        var java=Path.Combine(root,"runtime","bin","javaw.exe");
        var cp=new List<string>{bridge};
        var options=new List<string>();
        foreach(string row in File.ReadAllLines(ElanPaths.Cfg(exe))){
            string s=row.Trim().Replace("$APPDIR",app);
            if(s.StartsWith("app.classpath="))cp.Add(s.Substring("app.classpath=".Length));
            if(s.StartsWith("java-options=")){
                string value=s.Substring("java-options=".Length);
                if(value.StartsWith("-D")||value.StartsWith("-Xms")||value.StartsWith("-Xmx")||value.StartsWith("--add-opens="))options.Add(value);
            }
        }
        if(!cp.Any(x=>File.Exists(x)&&Regex.IsMatch(Path.GetFileName(x),@"^elan-[\d.]+\.jar$",RegexOptions.IgnoreCase)))throw new Exception("ELAN 配置中的主 JAR 不存在。");
        if(file.EndsWith(".mp4",StringComparison.OrdinalIgnoreCase)){file=NewProject(file);doc.Text=file;}
        Directory.CreateDirectory(ElanPaths.Home);
        options.Add("-Dsuibiao.home="+ElanPaths.Home);
        options.Add("-Dsuibiao.root="+ElanPaths.Root.TrimEnd('\\'));
        options.Add("-cp");options.Add(string.Join(";",cp));options.Add("SuiBiaoLive");
        if(file!="")options.Add(file);
        var info=new ProcessStartInfo(java,string.Join(" ",options.Select(Q))){UseShellExecute=false,WorkingDirectory=root};
        using(var p=Process.Start(info)){
            if(p.WaitForExit(850))throw new Exception("启动失败，请核对 ELAN 版本、主程序路径及随附的 Java 运行时。");
        }
        ElanPaths.Remember(exe);Close();
    }
    [STAThread]static void Main(string[] args){
        Application.EnableVisualStyles();Application.SetCompatibleTextRenderingDefault(false);
        Application.Run(new LiveLauncher(args));
    }
}
