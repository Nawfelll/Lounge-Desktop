using System;
using System.IO;
using System.Linq;
using System.Reflection;
using System.Runtime.InteropServices;
using Microsoft.Win32;

internal static class Layout {
    public const string Version = "3.0.9";
#if SYNC_TEST
    public const string InstallId = Version+" - Test synchro";
#else
    public const string InstallId = Version;
#endif
    public const string Component = @"app\Lounge.Maintenance.exe";
    const string KeyName = @"Software\Microsoft\Windows\CurrentVersion\Uninstall\Lounge.Desktop." + InstallId;
    public const string Marker = ".lounge-install";
    public static string Target { get {return Path.Combine(Parent,InstallId);} }
    public static string Launcher {get {return Path.Combine(Target,"Lounge.exe");}}
    public static string Parent { get {
#if FIXTURE
        var root = new DirectoryInfo(AppDomain.CurrentDomain.BaseDirectory);
        if (!root.Name.StartsWith("fixture-") || root.Name.Length<20) throw new InvalidOperationException();
        return Path.Combine(root.FullName,"Programs","Lounge Desktop");
#else
        var local = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
        if (String.IsNullOrEmpty(local) || !Path.IsPathRooted(local)) throw new IOException();
        return Path.Combine(local,"Programs","Lounge Desktop");
#endif
    } }
    public static void CheckPath(string path) {
        var dir = new DirectoryInfo(path);
        if (new DriveInfo(dir.Root.FullName).DriveType!=DriveType.Fixed) throw new IOException("Disque local nécessaire.");
        for (;dir!=null;dir=dir.Parent) {
            try {
                if ((File.GetAttributes(dir.FullName)&FileAttributes.ReparsePoint)!=0)
                    throw new IOException("Ce dossier est un lien.");
            } catch (FileNotFoundException) {} catch (DirectoryNotFoundException) {}
        }
    }
    static string Command {get{return "\""+Launcher+"\" --uninstall";}}
    static string Shortcut {
        get {
#if FIXTURE
            var folder=AppDomain.CurrentDomain.BaseDirectory;
#else
            var folder=Environment.GetFolderPath(Environment.SpecialFolder.Programs);
#endif
            if (String.IsNullOrEmpty(folder)) throw new IOException();
            return Path.Combine(folder,"Lounge "+InstallId+".lnk");
        }
    }
    // Never edit an existing third-party shortcut or one pointing at another installation.
    internal static void Link(bool create) {
        string path=Shortcut;
        CheckPath(Path.GetDirectoryName(path));
        if (create==File.Exists(path)) return;
        if(!create && (File.GetAttributes(path)&FileAttributes.ReparsePoint)!=0)return;
        dynamic shell=Activator.CreateInstance(Type.GetTypeFromProgID("WScript.Shell",true));
        try {
            dynamic link=shell.CreateShortcut(path);
            try {
                if(create) {
                    link.TargetPath=Launcher;link.WorkingDirectory=Target;
                    link.Description="Lounge "+InstallId;link.IconLocation=Launcher+",0";
                    if(!File.Exists(path))link.Save();
                } else if (String.Equals((string)link.TargetPath,Launcher,StringComparison.OrdinalIgnoreCase)
                    && String.IsNullOrEmpty((string)link.Arguments) && (string)link.Description=="Lounge "+InstallId) {
                    File.Delete(path);
                }
            } finally {Marshal.FinalReleaseComObject(link);}
        } finally {Marshal.FinalReleaseComObject(shell);}
    }
    static readonly string[] Fields={"DisplayName","DisplayVersion","Publisher","DisplayIcon","InstallLocation","UninstallString","NoModify","NoRepair","EstimatedSize"};
    public static bool Register(long bytes) {
        bool ok=true;
#if !FIXTURE
        try {
            using(var key=Registry.CurrentUser.CreateSubKey(KeyName)){
                if (key==null || (key.ValueCount!=0 && (string)key.GetValue("UninstallString")!=Command)) return false;
                key.SetValue("UninstallString",Command);
                key.SetValue("InstallLocation",Target);
                key.SetValue("DisplayName","Lounge "+InstallId);
                key.SetValue("DisplayVersion",Version);
                key.SetValue("Publisher","Nawfel");
                key.SetValue("DisplayIcon","\""+Launcher+"\",0");
                key.SetValue("EstimatedSize",checked((int)(bytes/1024)));
                key.SetValue("NoModify",1);
                key.SetValue("NoRepair",1);
            }
        } catch {ok=false;}
#endif
        try {Link(true);} catch {ok=false;}
        return ok;
    }
    public static bool Unregister() {
        bool ok=true;
        try {Link(false);}catch{ok=false;}
#if !FIXTURE
        try {
            bool empty=false;
            using(var key=Registry.CurrentUser.OpenSubKey(KeyName,true)){
                if(key!=null && (string)key.GetValue("UninstallString")==Command &&
                    (string)key.GetValue("InstallLocation")==Target) {
                    foreach(var name in Fields)key.DeleteValue(name,false);
                    empty=key.ValueCount==0 && key.SubKeyCount==0;
                }
            }
            if(empty)Registry.CurrentUser.DeleteSubKey(KeyName,false);
        } catch {ok=false;}
#endif
        // This directory belongs to Lounge. Windows refuses to delete it if not empty.
        try {CheckPath(Parent);Directory.Delete(Parent,false);}catch(IOException){}catch(UnauthorizedAccessException){}
        return ok;
    }
}
