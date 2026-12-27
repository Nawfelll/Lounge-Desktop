// Un seul fichier a envoyer : installe Nawflix ou le met a jour, sans Internet. Les reglages ne sont pas touches.
using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Reflection;
using System.Threading;
using System.Windows.Forms;
using Microsoft.Win32;

[assembly: AssemblyTitle("Mise à jour de Nawflix")]
[assembly: AssemblyProduct("Nawflix")]
[assembly: AssemblyCompany("Nawfel")]
[assembly: AssemblyVersion(NawflixUpdater.Number + ".0")]
[assembly: AssemblyFileVersion(NawflixUpdater.Number + ".0")]

static partial class NawflixUpdater
{
    const string Package = "Nawflix.msi";
    static readonly Color Background = Color.FromArgb(18, 16, 20);
    static readonly Color Pink = Color.FromArgb(244, 184, 206);

    [STAThread]
    static int Main(string[] args)
    {
        // Controle du paquet sans rien installer.
        if (args.Length == 2 && args[0] == "/extraire")
        {
            Extract(args[1]);
            return 0;
        }
        bool first;
        using (new Mutex(true, "NawflixUpdater", out first))
        {
            if (!first) return 1;
            Application.EnableVisualStyles();
            Application.Run(new UpdaterWindow());
        }
        return 0;
    }

    static void Extract(string target)
    {
        using (var source = Assembly.GetExecutingAssembly().GetManifestResourceStream(Package))
        using (var file = File.Create(target))
            source.CopyTo(file, 1 << 20);
    }

    static Version Installed(out string productCode)
    {
        productCode = null;
        using (var root = RegistryKey.OpenBaseKey(RegistryHive.LocalMachine, RegistryView.Registry64))
        using (var list = root.OpenSubKey(@"SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall"))
        {
            foreach (var name in list.GetSubKeyNames())
            using (var entry = list.OpenSubKey(name))
            {
                Version version;
                if (entry == null || (entry.GetValue("DisplayName") as string) != "Nawflix") continue;
                if (!Version.TryParse(entry.GetValue("DisplayVersion") as string, out version)) continue;
                productCode = name;
                return version;
            }
        }
        return null;
    }

    static int Msiexec(string arguments)
    {
        var tool = Path.Combine(Environment.SystemDirectory, "msiexec.exe");
        using (var process = Process.Start(new ProcessStartInfo(tool, arguments) { UseShellExecute = false }))
        {
            process.WaitForExit();
            return process.ExitCode;
        }
    }

    static bool CloseNawflix()
    {
        foreach (var process in Process.GetProcessesByName("Nawflix"))
        using (process)
        {
            try
            {
                process.CloseMainWindow();
                if (!process.WaitForExit(6000)) process.Kill();
                process.WaitForExit(4000);
            }
            catch (InvalidOperationException) { }
            catch (System.ComponentModel.Win32Exception) { }
        }
        return Process.GetProcessesByName("Nawflix").Length == 0;
    }

    /// Null quand tout s'est bien passe, sinon ce qu'il faut afficher.
    static string Install()
    {
        if (!CloseNawflix()) return "Nawflix est encore ouvert. Ferme-le, puis recommence.";
        var folder = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Windows), "Temp", "nawflix-" + Guid.NewGuid().ToString("N"));
        Directory.CreateDirectory(folder);
        try
        {
            var package = Path.Combine(folder, Package);
            Extract(package);
            string productCode;
            var installed = Installed(out productCode);
            // Windows refuse d'installer une version par-dessus elle-meme.
            if (installed != null && installed.ToString(3) == Number)
            {
                var removed = Msiexec("/x " + productCode + " /qn /norestart");
                if (removed != 0 && removed != 3010) return "L'ancienne version n'a pas pu être retirée (code " + removed + ").";
            }
            var code = Msiexec("/i \"" + package + "\" /qn /norestart JP_INSTALL_STARTMENU_SHORTCUT=1 JP_INSTALL_DESKTOP_SHORTCUT=1");
            if (code == 0 || code == 3010) return null;
            if (code == 1618) return "Une autre installation est en cours sur l'ordinateur. Attends un peu, puis recommence.";
            return "L'installation n'a pas marché (code " + code + ").";
        }
        catch (IOException error) { return "L'installation n'a pas marché : " + error.Message; }
        finally
        {
            try { Directory.Delete(folder, true); } catch (IOException) { } catch (UnauthorizedAccessException) { }
        }
    }

    sealed class UpdaterWindow : Form
    {
        readonly Label title = new Label();
        readonly Label message = new Label();
        readonly Panel progress = new Panel();
        readonly Panel slider = new Panel();
        readonly System.Windows.Forms.Timer motion = new System.Windows.Forms.Timer();
        readonly Button action = new Button();
        bool working;
        bool done;

        public UpdaterWindow()
        {
            string productCode;
            var installed = Installed(out productCode);
            var newer = installed != null && installed > new Version(Number);

            AutoScaleMode = AutoScaleMode.Dpi;
            AutoScaleDimensions = new SizeF(96, 96);
            Text = "Nawflix";
            Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
            ClientSize = new Size(440, 210);
            FormBorderStyle = FormBorderStyle.FixedDialog;
            MaximizeBox = false;
            StartPosition = FormStartPosition.CenterScreen;
            BackColor = Background;
            ForeColor = Color.White;
            Font = new Font("Segoe UI", 10f);

            title.SetBounds(28, 24, 384, 36);
            title.Font = new Font("Segoe UI Semibold", 15f);
            message.SetBounds(28, 66, 384, 62);
            message.ForeColor = Color.FromArgb(200, 196, 204);
            progress.SetBounds(28, 128, 384, 6);
            progress.BackColor = Color.FromArgb(48, 44, 52);
            slider.SetBounds(-110, 0, 110, 6);
            slider.BackColor = Pink;
            progress.Controls.Add(slider);
            motion.Interval = 20;
            motion.Tick += delegate { slider.Left = slider.Left > progress.Width ? -slider.Width : slider.Left + 4; };
            progress.Visible = false;
            action.SetBounds(262, 152, 150, 38);
            action.FlatStyle = FlatStyle.Flat;
            action.FlatAppearance.BorderSize = 0;
            action.BackColor = Pink;
            action.ForeColor = Background;
            action.Font = new Font("Segoe UI Semibold", 10f);
            action.Click += delegate { OnAction(); };
            Controls.AddRange(new Control[] { title, message, progress, action });

            if (newer)
            {
                title.Text = "Nawflix est déjà à jour";
                message.Text = "La version " + installed.ToString(3) + " est installée, plus récente que celle de ce fichier.";
                action.Text = "Ouvrir Nawflix";
                done = true;
            }
            else
            {
                title.Text = installed == null ? "Installer Nawflix " + Number : "Mettre à jour Nawflix";
                message.Text = installed == null
                    ? "Nawflix va être installé sur cet ordinateur."
                    : "Version installée : " + installed.ToString(3) + ". Nouvelle version : " + Number + ".\nTes réglages et tes playlists sont gardés.";
                action.Text = installed == null ? "Installer" : "Mettre à jour";
            }
        }

        protected override void OnFormClosing(FormClosingEventArgs e)
        {
            // Fermer au milieu laisserait l'installation continuer sans rien dire.
            if (working) e.Cancel = true;
            base.OnFormClosing(e);
        }

        void OnAction()
        {
            if (done)
            {
                Launch();
                Close();
                return;
            }
            working = true;
            action.Visible = false;
            progress.Visible = true;
            motion.Start();
            title.Text = "Installation en cours…";
            message.Text = "Cela prend une minute environ. Nawflix est fermé pendant ce temps.";
            var thread = new Thread(delegate()
            {
                string problem;
                try { problem = Install(); }
                catch (Exception error) { problem = "L'installation n'a pas marché : " + error.Message; }
                BeginInvoke((Action)delegate { Finish(problem); });
            });
            thread.IsBackground = true;
            thread.Start();
        }

        void Finish(string problem)
        {
            working = false;
            done = problem == null;
            motion.Stop();
            progress.Visible = false;
            action.Visible = true;
            title.Text = done ? "C'est prêt" : "Ça n'a pas marché";
            message.Text = done ? "Nawflix " + Number + " est installé." : problem;
            action.Text = done ? "Ouvrir Nawflix" : "Réessayer";
        }

        static void Launch()
        {
            var app = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), "Nawflix", "Nawflix.exe");
            // Par l'explorateur, pour ne pas ouvrir Nawflix avec les droits administrateur.
            if (File.Exists(app)) Process.Start(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Windows), "explorer.exe"), "\"" + app + "\"");
        }
    }
}
