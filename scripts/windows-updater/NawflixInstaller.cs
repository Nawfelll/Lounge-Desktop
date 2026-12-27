// Partie sans interface : ferme Nawflix, sort le MSI du .exe et l'installe en suivant la vraie progression de Windows.
using System;
using System.Diagnostics;
using System.IO;
using System.Security.AccessControl;
using System.Security.Cryptography;
using System.Security.Principal;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Text.RegularExpressions;
using Microsoft.Win32;

static partial class Installer
{
    public static volatile string Step = "Préparation";
    public static string Diagnostic { get; private set; }
    public static string ErrorTitle { get; private set; }
    static double progress;
    public static double Progress { get { lock (gate) return progress; } }
    static readonly object gate = new object();

    static void Report(double value) { lock (gate) if (value > progress) progress = Math.Min(value, 1); }

    delegate int UiHandler(IntPtr context, uint type, [MarshalAs(UnmanagedType.LPWStr)] string message);
    [DllImport("msi.dll", CharSet = CharSet.Unicode)] static extern IntPtr MsiSetExternalUIW(UiHandler handler, uint filter, IntPtr context);
    [DllImport("msi.dll")] static extern int MsiSetInternalUI(int level, IntPtr window);
    [DllImport("msi.dll", CharSet = CharSet.Unicode)] static extern int MsiInstallProductW(string package, string command);

    static readonly UiHandler handler = OnMessage;
    static double from, to, total, ticks, step;
    static bool executing, backward, perAction;

    static void Phase(double a, double b, string text) { from = a; to = b; total = ticks = step = 0; executing = false; Step = text; Report(a); }

    static int OnMessage(IntPtr context, uint type, string message)
    {
        try
        {
            var kind = type & 0xFF000000;
#if DEMO
            Raw.Add(kind.ToString("X") + " " + message);
#endif
            if (message == null) return 1;
            if (kind == 0x08000000)
            {
                perAction = false;
                if (message.Contains("RemoveExistingProducts")) Phase(.12, .32, "Retrait de l'ancienne version");
                else if (message.Contains(" CostInitialize")) { if (from >= .12 && from < .32) Phase(.32, .97, "Vérification des dossiers"); }
                else if (message.Contains(" InstallValidate")) Step = "Vérification des fichiers";
                else if (message.Contains(" InstallFiles")) Step = "Copie de Lounge";
                else if (message.Contains(" CreateShortcuts")) Step = "Création des raccourcis";
                else if (message.Contains(" InstallFinalize")) { if (executing) Step = "Derniers réglages"; }
            }
            else if (kind == 0x09000000) { if (perAction && executing) Add(step); }
            // Windows envoie aussi des messages vides : ce ne sont pas des remises a zero.
            else if (kind == 0x0A000000 && message.Contains("1: "))
            {
                var f = new int[5];
                foreach (Match m in Regex.Matches(message, @"(\d): (-?\d+)")) { var i = int.Parse(m.Groups[1].Value); if (i < 5) f[i] = int.Parse(m.Groups[2].Value); }
                if (f[1] == 0) { total = f[2]; backward = f[3] == 1; executing = f[4] == 0; ticks = 0; }
                else if (f[1] == 1) { step = f[2]; perAction = f[3] == 1; }
                else if (f[1] == 2 && executing) Add(f[2]);
                else if (f[1] == 3) total += f[2];
            }
        }
        catch (FormatException) { }
        catch (OverflowException) { }
        return 1;
    }

    static void Add(double amount)
    {
        ticks += amount;
        if (total > 0 && !backward) Report(from + (to - from) * Math.Min(1, ticks / total));
    }

    static int Msi(Func<int> call)
    {
        MsiSetInternalUI(2, IntPtr.Zero);
        MsiSetExternalUIW(handler, (1 << 8) | (1 << 9) | (1 << 10), IntPtr.Zero);
        try { return call(); }
        finally { MsiSetExternalUIW(null, 0, IntPtr.Zero); }
    }

    public static Stream Resource(string name) { return Assembly.GetExecutingAssembly().GetManifestResourceStream(name); }

    // Isolate the source from other local accounts.
    static DirectorySecurity StagingAccess()
    {
        var acl = new DirectorySecurity();
        acl.SetAccessRuleProtection(true, false);
        foreach (var sid in new[] { WellKnownSidType.BuiltinAdministratorsSid, WellKnownSidType.LocalSystemSid })
            acl.AddAccessRule(new FileSystemAccessRule(new SecurityIdentifier(sid, null),
                FileSystemRights.FullControl, InheritanceFlags.ContainerInherit | InheritanceFlags.ObjectInherit,
                PropagationFlags.None, AccessControlType.Allow));
        // The Windows Installer client can read the source as the split-token user.
        // Keep write permissions restricted to administrators and LocalSystem.
        using (var identity = WindowsIdentity.GetCurrent())
            acl.AddAccessRule(new FileSystemAccessRule(identity.User, FileSystemRights.Read,
                InheritanceFlags.ContainerInherit | InheritanceFlags.ObjectInherit,
                PropagationFlags.None, AccessControlType.Allow));
        return acl;
    }

    // Detect a damaged or swapped payload before closing Lounge. This is separate from signing.
    internal static void VerifyPackage(Stream file, string expected)
    {
        using (var sha = SHA256.Create())
        {
            var actual = BitConverter.ToString(sha.ComputeHash(file)).Replace("-", "");
            if (!String.Equals(actual, expected, StringComparison.OrdinalIgnoreCase))
                throw new InvalidDataException("Le paquet Windows ne correspond pas à la version prévue. Installation annulée.");
        }
    }

    public static void Extract(string target)
    {
        using (var source = Resource("Nawflix.msi"))
        using (var file = new FileStream(target, FileMode.CreateNew, FileAccess.Write, FileShare.None))
        {
            var buffer = new byte[1 << 20];
            long done = 0; int read;
            while ((read = source.Read(buffer, 0, buffer.Length)) > 0) { file.Write(buffer, 0, read); done += read; Report(.02 + .10 * done / source.Length); }
        }
    }

    public static Version Installed(out string productCode)
    {
        productCode = null;
        using (var root = RegistryKey.OpenBaseKey(RegistryHive.LocalMachine, RegistryView.Registry64))
        using (var list = root.OpenSubKey(@"SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall"))
            foreach (var name in list.GetSubKeyNames())
                using (var entry = list.OpenSubKey(name))
                {
                    Version version;
                    if (entry == null) continue;
                    var label=entry.GetValue("DisplayName") as string;
                    if(label!="Nawflix" && label!="Lounge")continue;
                    if (!Version.TryParse(entry.GetValue("DisplayVersion") as string, out version)) continue;
                    productCode = name;
                    return version;
                }
        return null;
    }

    static readonly string AppPath = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), "Nawflix", "Nawflix.exe");
    public static bool RestartRequired { get; private set; }

    // Le lanceur jpackage reste en vie tant que sa fenêtre enfant n'est pas fermée.
    // Envoyer d'abord la demande à toutes les fenêtres de la session courante.
    static bool FindRunning(bool close)
    {
        bool running = false;
        int session;
        using (var current = Process.GetCurrentProcess()) session = current.SessionId;
        foreach (var process in Process.GetProcessesByName("Nawflix"))
            using (process)
                try
                {
                    if (!String.Equals(process.MainModule.FileName, AppPath, StringComparison.OrdinalIgnoreCase)) continue;
                    if (process.SessionId != session) { if (close) running = true; continue; }
                    running = true;
                    if (process.MainWindowHandle == IntPtr.Zero) continue;
                    if (close) process.CloseMainWindow();
                    else UpdaterWindow.BringForward(process.MainWindowHandle);
                }
                catch (InvalidOperationException) { }
                catch (System.ComponentModel.Win32Exception) { if (close) running = true; }
        return running;
    }

    static bool CloseNawflix()
    {
        if (!FindRunning(true)) return true;
        var timer = Stopwatch.StartNew();
        do
        {
            System.Threading.Thread.Sleep(200);
            // Ne pas renvoyer de demande de fermeture pendant l'enregistrement de la session.
            bool running = false;
            foreach (var p in Process.GetProcessesByName("Nawflix"))
                using (p)
                    try { if (String.Equals(p.MainModule.FileName, AppPath, StringComparison.OrdinalIgnoreCase)) running = true; }
                    catch (InvalidOperationException) { }
                    catch (System.ComponentModel.Win32Exception) { running = true; }
            if (!running) return true;
        } while (timer.ElapsedMilliseconds < 12000);
        return false;
    }

    /// Null quand tout s'est bien passe, sinon ce qu'il faut afficher.
    public static string Run()
    {
        lock (gate) progress = 0;
        from = to = 0;
        Diagnostic = ErrorTitle = null;
        RestartRequired = false;
        string priorCode;
        var prior = Installed(out priorCode);
        var target = new Version(App.PackageNumber);
        if (prior != null && prior < new Version(3, 6, 3))
            return "Ancienne installation détectée. Ne la désinstalle pas. La mise à jour est suspendue.";
        if (prior == null && Directory.Exists(Path.GetDirectoryName(AppPath)))
            return "Le dossier de destination existe déjà. Installation annulée pour protéger tes fichiers.";
        if (prior != null && prior > target) return "Une version plus récente est déjà installée.";
        if (prior == target && File.Exists(AppPath)) { Report(1); return null; }
        var windows = Environment.GetFolderPath(Environment.SpecialFolder.Windows);
        if (new DriveInfo(Path.GetPathRoot(windows)).AvailableFreeSpace < 1500L << 20) return "Libère au moins 1,5 Go sur le disque, puis réessaie.";
        Step = "Préparation des fichiers";
        var folder = Path.Combine(windows, "Temp", "nawflix-" + Guid.NewGuid().ToString("N"));
        var package = Path.Combine(folder, "Nawflix.msi");
        var log = Path.Combine(folder, "WindowsInstaller.log");
        var diagnostics = new InstallDiagnostics(prior != null);
        try
        {
            Directory.CreateDirectory(folder, StagingAccess());
            Extract(package);
            // Lock out writers and deletion through verification and the MSI transaction.
            using (var locked = new FileStream(package, FileMode.Open, FileAccess.Read, FileShare.Read))
            {
                VerifyPackage(locked, App.ExpectedMsi);
                if (prior != null || File.Exists(AppPath))
                {
                    Step = "Fermeture de Lounge";
                    if (!CloseNawflix()) return "Lounge est encore ouvert. Ferme-le, puis clique sur Réessayer.";
                }
                Phase(.12, .97, "Installation de Lounge");
                // No legacy uninstall is permitted, including inside the MSI transaction.
                var code = diagnostics.Monitor(log, delegate {
                    return Msi(delegate {
                        return MsiInstallProductW(package, "REBOOT=ReallySuppress JP_INSTALL_STARTMENU_SHORTCUT=1 JP_INSTALL_DESKTOP_SHORTCUT=1");
                    });
                });
                if (code != 0 && code != 3010)
                {
                    diagnostics.LastProgress = (int)Math.Floor(Progress * 100);
                    Diagnostic = diagnostics.Report(code);
                    ErrorTitle = "Installation interrompue · " + code +
                        (diagnostics.Detail > 0 ? " / " + diagnostics.Detail : "");
                    return diagnostics.Help(code);
                }
                RestartRequired = code == 3010;
            }
            Step = "Vérification de l’installation";
            if (!RestartRequired && (Installed(out priorCode) != target || !File.Exists(AppPath)))
                return "Windows n’a pas confirmé l’installation. Réessaie depuis cet ordinateur.";
            Report(1);
            return null;
        }
        catch (Exception error) { return "L'installation n'a pas marché : " + error.Message; }
        finally
        {
            foreach (var file in new[] { log, package })
                try { File.Delete(file); }
                catch (IOException) { }
                catch (UnauthorizedAccessException) { }
            try { Directory.Delete(folder); }
            catch (IOException) { }
            catch (UnauthorizedAccessException) { }
        }
    }

    public static void Launch()
    {
        if (FindRunning(false)) return;
        if (!File.Exists(AppPath)) throw new FileNotFoundException("Nawflix.exe");
        // L'application est relancée dans la session de l'utilisateur.
        using (var started = UpdaterWindow.Elevated
            ? Process.Start(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Windows), "explorer.exe"), "\"" + AppPath + "\"")
            : Process.Start(new ProcessStartInfo(AppPath) { UseShellExecute = false, WorkingDirectory = Path.GetDirectoryName(AppPath) }))
            if (started == null) throw new InvalidOperationException();
    }

#if DEMO
    static readonly System.Collections.Generic.List<string> Raw = new System.Collections.Generic.List<string>();
    /// Fausse installation, pour regler les animations.
    public static string Fake()
    {
        lock (gate) progress = 0;
        for (var i = 0; i <= 100; i++) { Step = i < 12 ? "Préparation des fichiers" : i < 32 ? "Retrait de l'ancienne version" : "Installation de la nouvelle version"; Report(i / 100.0); System.Threading.Thread.Sleep(80); }
        return null;
    }
    /// Vraie copie des fichiers dans un dossier a part, sans rien installer : verifie le paquet et la progression.
    public static int Probe(string folder)
    {
        Directory.CreateDirectory(folder);
        var package = Path.Combine(folder, "paquet.msi");
        Extract(package);
        Phase(.32, .97, "Copie");
        var log = new System.Collections.Generic.List<string>();
        var stop = false;
        var watch = new System.Threading.Thread(delegate() { var last = -1.0; while (!stop) { var p = Progress; if (p != last) log.Add(p.ToString("0.000")); last = p; System.Threading.Thread.Sleep(100); } });
        watch.Start();
        var code = Msi(delegate { return MsiInstallProductW(package, "ACTION=ADMIN TARGETDIR=\"" + Path.Combine(folder, "image") + "\""); });
        stop = true; watch.Join();
        File.WriteAllText(Path.Combine(folder, "progression.txt"), "code " + code + ", fin " + Progress.ToString("0.000") + "\r\n" + string.Join(" ", log));
        File.WriteAllLines(Path.Combine(folder, "messages.txt"), Raw);
        return code;
    }
#endif
}
