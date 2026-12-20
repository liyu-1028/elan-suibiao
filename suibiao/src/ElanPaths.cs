using System;
using System.IO;
using System.Linq;
using System.Collections.Generic;
using System.Diagnostics;

static class ElanPaths {
    public static readonly string Root=AppDomain.CurrentDomain.BaseDirectory;
    public static readonly string Home=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"SuiBiao");
    public static readonly string Config=Path.Combine(Home,"elan-path.txt");
    public static string Cfg(string path){
        return Path.Combine(Path.GetDirectoryName(path),"app",Path.GetFileNameWithoutExtension(path)+".cfg");
    }
    public static bool Valid(string exe){
        try{
            var dir=Path.GetDirectoryName(exe);
            return File.Exists(exe) && Path.GetFileName(exe).StartsWith("ELAN",StringComparison.OrdinalIgnoreCase) &&
                File.Exists(Cfg(exe)) && File.Exists(Path.Combine(dir,"runtime","bin","javaw.exe")) &&
                File.ReadAllLines(Cfg(exe)).Any(x=>x.Trim()=="app.mainclass=mpi.eudico.client.annotator.ELAN");
        }catch{return false;}
    }
    public static IEnumerable<string> Candidates(){
        var choices=new List<string>();
        try{if(File.Exists(Config))choices.Add(File.ReadAllText(Config).Trim());}catch(IOException){}
        foreach(var p in Process.GetProcesses()){
            using(p)try{if(p.ProcessName.StartsWith("ELAN",StringComparison.OrdinalIgnoreCase))choices.Add(p.MainModule.FileName);}catch{}
        }
        var roots=new List<string>{Environment.GetEnvironmentVariable("ELAN_HOME"),Root,Path.GetFullPath(Path.Combine(Root,"..")),
            Path.GetFullPath(Path.Combine(Root,"..","..")),Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles),
            Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"Programs")};
        foreach(string dir in roots){
            if(String.IsNullOrWhiteSpace(dir)||!Directory.Exists(dir))continue;
            try{
                choices.AddRange(Directory.GetFiles(dir,"ELAN*.exe"));
                foreach(var sub in Directory.GetDirectories(dir,"ELAN*").OrderByDescending(x=>x))
                    choices.AddRange(Directory.GetFiles(sub,"ELAN*.exe"));
            }catch(IOException){}catch(UnauthorizedAccessException){}
        }
        return choices.Distinct(StringComparer.OrdinalIgnoreCase).Where(Valid);
    }
    public static void Remember(string exe){
        Directory.CreateDirectory(Home);File.WriteAllText(Config,exe);
    }
}
