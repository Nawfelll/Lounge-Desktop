#if FIXTURE
using System;
using System.IO;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Linq;

class Tests {
    [DllImport("kernel32.dll",CharSet=CharSet.Unicode,SetLastError=true)]
    static extern bool CreateHardLink(string link,string source,IntPtr security);
    public static Assembly Package;
    static void Check(bool success,string msg) {
        if(!success)throw new Exception(msg);
        Console.WriteLine("OK "+msg);
    }
    static void ExpectFailure(Action action,string msg) {
        try{action();}catch(IOException){Check(true,msg);return;}
        throw new Exception(msg);
    }
    [STAThread]
    static int Main(string[] args) {
        try {
            Package=Assembly.LoadFrom(args.Single());
            var target=Layout.Target;
            Check(!Directory.Exists(target),"fresh test root");
            Directory.CreateDirectory(target);
            var neighbour=Path.Combine(Layout.Parent,"Autre logiciel.exe");
            var user=Path.Combine(target,"movie.mkv");
            var marker=Path.Combine(target,Layout.Marker);
            var config=Path.Combine(target,@"app\Lounge.cfg");
            var helper=Path.Combine(target,Layout.Component);
            var link=Path.Combine(Environment.CurrentDirectory,"Lounge "+Layout.InstallId+".lnk");
            File.WriteAllText(neighbour,"keep");
            File.WriteAllText(user,"keep");
            ExpectFailure(()=>Install.Run(p=>{}),"refuse occupied directory");
            Check(File.ReadAllText(user)=="keep","existing file intact");
            File.Delete(user);Directory.Delete(target,false);
            Check(Install.Run(p=>{}),"installer creates verified files and Start menu link");
            Check(Install.VerifyExisting() && File.Exists(helper) && File.Exists(link),"actual setup manifest, component and shortcut");
            Check(Install.Run(p=>{}),"repeat install without overwrite");
            // Use this test binary in place of its installed twin, exactly as the production
            // component compares its temporary running copy with the installed one.
            File.Copy(Assembly.GetExecutingAssembly().Location,helper,true);
            var dry=PortableScope.Run(false,p=>{});
            Check(dry.Count>290 && dry.Kept==0 && dry.Missing==0,"verify "+dry.Count+" files before removal");
            Check(File.Exists(Layout.Launcher) && File.Exists(marker),"cancel keeps application");
            var intact=File.ReadAllText(marker);
            File.WriteAllText(marker,"other");
            ExpectFailure(()=>PortableScope.Run(true,p=>{}),"reject bad marker");
            File.WriteAllText(marker,intact);
            using(var h=File.Open(Layout.Launcher,FileMode.Open,FileAccess.Read,FileShare.None))
                ExpectFailure(()=>PortableScope.Run(true,p=>{}),"locked app cancels before removal");
            var hard=neighbour+".link";
            Check(CreateHardLink(hard,config,IntPtr.Zero),"create test hard link");
            ExpectFailure(()=>PortableScope.Run(true,p=>{}),"refuse hard-linked file");
            File.Delete(hard);
            File.AppendAllText(config,"# changed");
            File.WriteAllText(user,"keep");
            var extra=Path.Combine(target,@"app\Autre application.exe");
            File.WriteAllText(extra,"keep");
            var removed=PortableScope.Run(true,p=>{});
            Check(removed.Removed==dry.Count-1 && removed.Kept==1 && removed.Blocked==0 && Layout.Unregister(),"remove only originals");
            Check(!File.Exists(link) && !File.Exists(Layout.Launcher) && !File.Exists(helper),"shortcut, launcher and component removed");
            Check(File.ReadAllText(config).EndsWith("# changed") && new[]{user,neighbour,extra}.All(x=>File.ReadAllText(x)=="keep"),"modified configuration, adjacent app, local media and nested foreign app preserved");
            foreach(var file in new[]{config,user,extra}) File.Delete(file);
            Directory.Delete(Path.Combine(target,"app"),false);
            Directory.Delete(target,false);
            Check(Install.Run(p=>{}),"second clean installation");
            File.Copy(Assembly.GetExecutingAssembly().Location,helper,true);
            removed=PortableScope.Run(true,p=>{});
            Check(removed.Removed==dry.Count && removed.Blocked==0 && Layout.Unregister() && !Directory.Exists(target) && !File.Exists(link),"clean removal with no remaining files");
            Check(File.ReadAllText(neighbour)=="keep","unrelated application still present");
            return 0;
        }catch(Exception e){Console.WriteLine(e);return 1;}
    }
}
#endif
