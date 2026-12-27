using System;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Reflection;
using System.Collections.Generic;
using System.Security.Cryptography;

internal static class Install {
    internal sealed class Entry {
        public string Name,Hash;
        public long Size;
        public string At(string folder) {
            var full=Path.GetFullPath(Path.Combine(folder,Name));
            if(!full.StartsWith(folder+"\\",StringComparison.OrdinalIgnoreCase))throw new InvalidDataException();
            return full;
        }
        public void Verify(string folder) {
            var target=At(folder);
            Layout.CheckPath(Path.GetDirectoryName(target));
            if((File.GetAttributes(target)&FileAttributes.ReparsePoint)!=0)throw new IOException();
            using(var src=File.OpenRead(target))
            using(var sha=SHA256.Create()){
                if(src.Length!=Size || Hash!=BitConverter.ToString(sha.ComputeHash(src)).Replace("-",""))
                    throw new InvalidDataException("Le fichier ne correspond pas au paquet.");
            }
        }
    }
    static Assembly Package {
        get {
#if FIXTURE
            return Tests.Package;
#else
            return Assembly.GetExecutingAssembly();
#endif
        }
    }
    static List<Entry> Contents() {
        var entries=new List<Entry>();
        var paths=new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        using(var reader=new StreamReader(Package.GetManifestResourceStream("setup-list"))){
            string line;
            while((line=reader.ReadLine())!=null){
                var row=line.Split('\t');
                var name=row[2];
                if(row.Length!=3 || !paths.Add(name) || name.IndexOfAny(new[]{':','/','*','?'})>=0 ||
                   !(name.StartsWith("app\\") || name.StartsWith("runtime\\") || name==Layout.Marker || name=="Lounge.exe")
                   || name.Split('\\').Any(part=>part=="" || part=="." || part==".." || part.EndsWith(".") || part.EndsWith(" ")))
                    throw new InvalidDataException();
                entries.Add(new Entry{Name=name,Hash=row[0],Size=long.Parse(row[1])});
            }
        }
        if(!new[]{"Lounge.exe",Layout.Marker,@"app\Lounge.cfg",Layout.Component,@"runtime\bin\server\jvm.dll"}.All(paths.Contains))
            throw new InvalidDataException();
        return entries;
    }
    public static bool VerifyExisting() {
        Layout.CheckPath(Layout.Target);
        if(File.Exists(Layout.Target))throw new IOException("Un fichier occupe le dossier prévu.");
        if(!Directory.Exists(Layout.Target))return false;
        foreach(var e in Contents())e.Verify(Layout.Target);
        return true;
    }
    public static bool Run(Action<double> progress) {
        var entries=Contents();
        var total=entries.Sum(x=>x.Size);
        if(VerifyExisting())return Layout.Register(total);
        if(new DriveInfo(Path.GetPathRoot(Layout.Target)).AvailableFreeSpace<total+64*1024*1024)
            throw new InvalidOperationException("Espace disque insuffisant. Libère au moins "+(total/1000000+70)+" Mo.");
        Directory.CreateDirectory(Layout.Parent);
        var stage=Path.Combine(Layout.Parent,"setup-"+Guid.NewGuid().ToString("N"));
        if(Directory.Exists(stage))throw new IOException();
        Layout.CheckPath(stage);
        Directory.CreateDirectory(stage);
        var written=new List<Entry>();
        var directories=new HashSet<string>{stage};
        try {
            using(var payload=Package.GetManifestResourceStream("package"))
            using(var zip=new ZipArchive(payload,ZipArchiveMode.Read,false)){
                if (zip.Entries.Count!=entries.Count) throw new InvalidDataException();
                var buffer=new byte[131072];
                long completed=0;
                foreach(var e in entries){
                    var part=zip.GetEntry(e.Name.Replace('\\','/'));
                    if(part==null || part.Length!=e.Size)throw new InvalidDataException();
                    var path=e.At(stage);
                    var folder=Path.GetDirectoryName(path);
                    Layout.CheckPath(folder);
                    Directory.CreateDirectory(folder);
                    for(var dir=folder;dir!=stage;dir=Path.GetDirectoryName(dir))directories.Add(dir);
                    using(var input=part.Open())
                    using(var output=new FileStream(path,FileMode.CreateNew,FileAccess.Write,FileShare.None)){
                        int n;
                        while((n=input.Read(buffer,0,buffer.Length))>0){
                            if(output.Position+n>e.Size)throw new InvalidDataException();
                            output.Write(buffer,0,n);
                            progress(.96*(completed+output.Position*.84)/total);
                        }
                    }
                    e.Verify(stage);
                    written.Add(e);
                    completed+=e.Size;
                    progress(.96*completed/total);
                }
            }
            Layout.CheckPath(stage);
            // Same volume, exclusive destination. Never merge with a shared folder.
            Directory.Move(stage,Layout.Target);
        } catch {
            foreach(var e in written)try{e.Verify(stage); File.Delete(e.At(stage));}catch{}
            foreach(var dir in directories.OrderByDescending(x=>x.Length))
                try{Layout.CheckPath(dir);Directory.Delete(dir,false);}catch{}
            throw;
        }
        var result=Layout.Register(total);
        progress(1);
        return result;
    }
}
