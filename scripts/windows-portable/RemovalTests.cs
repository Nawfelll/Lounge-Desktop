using System;
using System.IO;
using System.Linq;
using System.Runtime.InteropServices;
using System.Collections.Generic;

// This test executable is built only in a fresh scratch directory.
class RemovalTests {
    [DllImport("kernel32.dll",CharSet=CharSet.Unicode,SetLastError=true)]
    static extern bool CreateHardLink(string link,string source,IntPtr security);
    static void Check(bool success,string what) {
        if(!success)throw new Exception(what);
        Console.WriteLine("OK "+what);
    }
    static void Denied(string label) {
        try { PortableScope.Run(true, x=>{}); }
        catch(IOException) { Check(true,label);return; }
        throw new Exception(label);
    }
    static void Main(){
        string path=PortableScope.Target;
        if(!File.Exists("fixture-only") || File.ReadAllText("fixture-only")!="test-lounge" ||
            !Directory.GetParent(path).Name.StartsWith("fixture-") ||
            !Path.GetFullPath(".").Equals(Directory.GetParent(path).FullName,StringComparison.OrdinalIgnoreCase))
            throw new Exception("Test directory required");
        string launcher=Path.Combine(path,"Lounge.exe");
        string marker=Path.Combine(path,".lounge-portable");
        string cfg=Path.Combine(path,@"app\Lounge.cfg");
        var witnesses=new []{"OBS Studio\\bin\\obs64.exe","VLC\\vlc.exe","Git\\git.exe","Lounge\\Films\\Film.mp4","Lounge\\app\\mon-fichier.txt","Lounge\\runtime\\autre.dll","Lounge\\ma-note.txt","Lounge\\app\\temp\\important.ini"};
        foreach(string w in witnesses) {
            Directory.CreateDirectory(Path.GetDirectoryName(w));
            using(var file=File.Open(w,FileMode.CreateNew,FileAccess.Write))file.WriteByte(47);
        }
        try {
            var scan=PortableScope.Run(false,p=>{});
            Check(scan.Count>290 && scan.Kept==0 && scan.Missing==0,"dry run "+scan.Count);
            var correct=File.ReadAllText(marker);
            File.WriteAllText(marker,"autre");
            Denied("invalid marker refused");
            File.WriteAllText(marker,correct);
            File.Move(marker,marker+".away");
            Denied("missing marker refused");
            File.Move(marker+".away",marker);
            using(var locked=File.Open(launcher,FileMode.Open,FileAccess.Read,FileShare.None))
                Denied("locked launcher refused");
            Check(File.Exists(cfg),"preflight leaves files in place");
            if(CreateHardLink("untouched-link",cfg,IntPtr.Zero)){
                Denied("hard link refused");
                File.Delete("untouched-link");
            }
            var attributes=File.GetAttributes(launcher);
            File.SetAttributes(launcher,attributes|FileAttributes.ReadOnly);
            Denied("read-only file refused before removal");
            File.SetAttributes(launcher,attributes);
            File.AppendAllText(cfg,"\r\n# changed");
            var result=PortableScope.Run(true,p=>{});
            Console.WriteLine("Removed "+result.Removed+" kept "+result.Kept+" blocked "+result.Blocked);
            Check(result.Removed==scan.Count-1 && result.Kept==1 && result.Blocked==0,"exact package only");
            Check(!File.Exists(launcher) && !File.Exists(marker) && File.ReadAllText(cfg).EndsWith("# changed"),"modified configuration survives");
            Check(witnesses.All(w=>File.Exists(w) && File.ReadAllBytes(w).SequenceEqual(new byte[]{47})),witnesses.Length+" foreign files survive");
            Denied("second removal refused");
        } catch(Exception ex) {Console.WriteLine(ex.ToString());Environment.ExitCode=1;}
    }
}
