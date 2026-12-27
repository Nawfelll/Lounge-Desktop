using System;
using System.IO;
using System.Linq;
using System.Text;
using System.Collections.Generic;
using System.Security.Cryptography;
using System.Reflection;
using System.Runtime.InteropServices;
using Microsoft.Win32.SafeHandles;

// The resource is compiled into this specific build. There is no target argument,
// external manifest, recursive deletion, registry cleanup or legacy MSI fallback.
internal static class PortableScope {
#if INSTALLED
    internal const string Marker = Layout.Marker;
#else
    internal const string Marker = ".lounge-portable";
#endif
    internal sealed class Result {
        public int Removed, Kept, Missing, Blocked, Count;
        public long Bytes;
    }
    sealed class Entry {
        public string Name, Hash;
        public long Length;
    }
    [StructLayout(LayoutKind.Sequential)] struct FileInfoNative {
        public uint Attributes;
        public System.Runtime.InteropServices.ComTypes.FILETIME Created, Access, Write;
        public uint Volume, High, Low, Links, IndexHigh, IndexLow;
    }
    [DllImport("kernel32.dll",CharSet=CharSet.Unicode,SetLastError=true)]
    static extern SafeFileHandle CreateFile(string path,uint access,uint share,IntPtr security,uint creation,uint flags,IntPtr template);
    [DllImport("kernel32.dll",CharSet=CharSet.Unicode,SetLastError=true)]
    static extern uint GetFinalPathNameByHandle(SafeFileHandle h,StringBuilder name,uint size,uint flags);
    [DllImport("kernel32.dll",SetLastError=true)]
    static extern bool GetFileInformationByHandle(SafeFileHandle h,out FileInfoNative info);
    [DllImport("kernel32.dll",SetLastError=true)]
    static extern bool SetFileInformationByHandle(SafeFileHandle h,int kind,ref int flag,uint length);
    static string Full(string path) { return Path.GetFullPath(path).TrimEnd('\\'); }
    static bool Same(string x,string y){return String.Equals(x,y,StringComparison.OrdinalIgnoreCase);}
#if INSTALLED
    public static string Target { get {return Full(Layout.Target);} }
#else
    public static string Target { get {return Full(Path.Combine(AppDomain.CurrentDomain.BaseDirectory,"Lounge"));} }
#endif
    static List<Entry> Contents() {
        var list=new List<Entry>();
        using(var reader=new StreamReader(Assembly.GetExecutingAssembly().GetManifestResourceStream("contents"),Encoding.UTF8,true)){
            string line;
            while((line=reader.ReadLine())!=null) {
                var a=line.Split('\t');
                if(a.Length!=3 || a[0].Length!=64 || a[2].IndexOfAny(new[]{':','/','*','?'})>=0 ||
                    a[2].Split('\\').Any(part=>part=="" || part=="." || part==".." || part.EndsWith(".") || part.EndsWith(" ")))
                    throw new InvalidDataException();
                var f=new Entry {Name=a[2],Length=long.Parse(a[1]),Hash=a[0]};
                if(!Full(Path.Combine(Target,f.Name)).StartsWith(Target+"\\",StringComparison.OrdinalIgnoreCase))throw new InvalidDataException();
                list.Add(f);
            }
        }
        if(list.Count<3 || !list.Any(x=>x.Name=="Lounge.exe") || !list.Any(x=>x.Name==@"app\Lounge.cfg") ||
            list.Count(x=>x.Name==Marker)!=1) throw new InvalidDataException();
#if INSTALLED
        // The helper runs from a private temporary copy and can verify its installed twin.
        using (var input=File.OpenRead(Assembly.GetExecutingAssembly().Location))
        using (var sha=SHA256.Create()) {
            list.Add(new Entry { Name=Layout.Component, Length=input.Length,
                Hash=BitConverter.ToString(sha.ComputeHash(input)).Replace("-","") });
        }
#endif
        return list.OrderBy(x=>x.Name==Marker?2:(x.Name=="Lounge.exe"?1:0)).ToList();
    }
    static void CheckRoot(){
        var dir=new DirectoryInfo(Target);
        if (!dir.Exists || dir.Parent==null || dir.Parent.Parent==null ||
            new DriveInfo(dir.Root.FullName).DriveType!=DriveType.Fixed)throw new IOException("Dossier de Lounge introuvable sur ce disque local.");
        for(var d=dir;d!=null;d=d.Parent)
            if ((d.Attributes&FileAttributes.ReparsePoint)!=0) throw new IOException("Dossier lié. Rien ne sera retiré.");
    }
    // Hash and delete through the same non-shared handle. A renamed file cannot
    // be substituted in the interval between verification and deletion.
    static SafeFileHandle Open(string path,bool remove,bool directory) {
        uint flags=0x00200000u | (directory?0x02000000u:0u);
        var h=CreateFile(path,(directory?0x80u:0x80000000u)|(remove?0x10000u:0u),
            directory?7u:(remove?0u:1u), IntPtr.Zero,3,flags,IntPtr.Zero);
        if(h.IsInvalid){
            int code=Marshal.GetLastWin32Error();h.Dispose();
            if(code==2||code==3)return null;
            throw new IOException("Un fichier est occupé ou inaccessible.");
        }
        var name=new StringBuilder(2048);
        var size=GetFinalPathNameByHandle(h,name,2048,0);
        FileInfoNative info;
        if(size==0 || size>=2048 || !Same(name.ToString(),@"\\?\"+path) ||
           !GetFileInformationByHandle(h,out info) || (info.Attributes&0x400)!=0 || (!directory && (info.Attributes&1)!=0) ||
           directory!=((info.Attributes&16)!=0) || (!directory && info.Links!=1)){
            h.Dispose();throw new IOException("Lien ou emplacement non reconnu.");
        }
        return h;
    }
    static void Mark(SafeFileHandle file) {
        int flag=1;
        if (!SetFileInformationByHandle(file,4,ref flag,4)) throw new IOException("Fichier verrouillé.");
    }
    static bool Match(FileStream file, Entry e) {
        if(file.Length!=e.Length)return false;
        using(var algo=SHA256.Create()){
            return Same(BitConverter.ToString(algo.ComputeHash(file)).Replace("-",""),e.Hash);
        }
    }
    static void CloseEmpty(string dir){
        try {
            using(var h=Open(dir,true,true)){ if(h!=null)Mark(h); }
        } catch(IOException) { /* Windows keeps non-empty directories. */ }
    }
    internal static Result Run(bool remove,Action<double> report) {
        CheckRoot();
        var entries=Contents();
        var result=new Result();
        var candidates=new List<Tuple<Entry,FileStream>>();
        var folders=new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        int done=0;
        try {
            // Validate every entry before touching a single file. Changed files
            // stay. A locked file, reparse point or missing marker aborts the pass.
            foreach(var e in entries){
                var path=Path.Combine(Target,e.Name);
                var h=Open(path,remove,false);
                if(h==null){
                    if(e.Name==Marker)throw new IOException("Ce dossier ne correspond pas à cette version de Lounge.");
                    result.Missing++;
                } else {
                    FileStream input;
                    try {input=new FileStream(h,FileAccess.Read,128*1024,false);} catch {h.Dispose();throw;}
                    bool keep=false;
                    try {
                        if(Match(input,e)){
                            candidates.Add(Tuple.Create(e,input));
                            result.Count++;
                            result.Bytes+=e.Length;
                            keep=true;
                        } else {
                            if(e.Name==Marker)throw new IOException("Ce dossier ne correspond pas à cette version de Lounge.");
                            result.Kept++;
                        }
                    } finally { if(!keep)input.Dispose(); }
                }
                report((remove?.72:1.0)*++done/entries.Count);
            }
            if(!remove)return result;
            done=0;
            foreach(var item in candidates){
                if(item.Item1.Name==Marker && result.Blocked!=0)break;
                try {
                    Mark(item.Item2.SafeFileHandle);
                    result.Removed++;
                    var dir=Path.GetDirectoryName(Path.Combine(Target,item.Item1.Name));
                    while(!Same(dir,Target) && dir.StartsWith(Target+"\\",StringComparison.OrdinalIgnoreCase)) {
                        folders.Add(dir);dir=Path.GetDirectoryName(dir);
                    }
                } catch(IOException) {result.Blocked++;}
                finally {item.Item2.Dispose();}
                report(.72+.28*++done/candidates.Count);
            }
        } finally {foreach(var item in candidates)item.Item2.Dispose();}
        foreach(var dir in folders.OrderByDescending(x=>x.Length))CloseEmpty(dir);
        if(result.Blocked==0)CloseEmpty(Target);
        return result;
    }
}
