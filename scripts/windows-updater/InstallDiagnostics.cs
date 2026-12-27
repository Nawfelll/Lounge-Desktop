using System;
using System.IO;
using System.Text;
using System.Text.RegularExpressions;
using System.Runtime.InteropServices;

// Restricted to Windows Installer action names and numeric codes. Never copy a path,
// a command line, an account name or a raw event message to the clipboard.
internal sealed class InstallDiagnostics
{
    internal string Action = "Initialisation";
    internal string FailedAt;
    internal int Detail;
    internal bool FilesInUse;
    internal bool DiskFull;
    internal bool HasLog;
    internal bool HasEvents;
    internal int LastProgress;
    internal string Mode;

    internal InstallDiagnostics(bool upgrade)
    {
        Mode = upgrade ? "mise à jour" : "installation";
    }

    static readonly Regex Actions = new Regex(
        @"\b(RemoveExistingProducts|FindRelatedProducts|JpFindRelatedProducts|JpSetARPINSTALLLOCATION|JpSetARPCOMMENTS|JpSetARPCONTACT|JpSetARPSIZE|UnpublishFeatures|RemoveRegistryValues|RemoveFolders|AppSearch|CostInitialize|FileCost|CostFinalize|InstallValidate|InstallInitialize|InstallFiles|InstallFinalize|InstallAdminPackage|CreateShortcuts|RegisterProduct|WriteRegistryValues|PublishProduct|RemoveFiles|RemoveShortcuts|WixRemoveFoldersEx|CreateFolders|ProcessComponents|PublishFeatures|MigrateFeatureStates|InstallExecute|RegisterUser|ValidateProductID)\b",
        RegexOptions.CultureInvariant);

    internal void OnAction(string action)
    {
        if (String.IsNullOrEmpty(action)) return;
        Match m = Actions.Match(action);
        if (m.Success) Action = m.Value;
    }

    internal void OnError(int code, string origin)
    {
        // 1603/1708/11708 are summary codes. Preserve the first specific error through rollback.
        if (code < 1000 || code > 9999 || code == 1603 || code == 1708 || Detail != 0) return;
        Detail = code;
        FailedAt = origin;
    }

    static readonly Regex Failure = new Regex(
        @"\b(?:Error|Erreur)\s*[:.]?\s*(\d{4})\b", RegexOptions.IgnoreCase | RegexOptions.CultureInvariant);
    static readonly Regex FailedAction = new Regex(
        @"(?:Return value|Valeur renvoyée|Valeur de retour)\s*[:.]?\s*3\b", RegexOptions.IgnoreCase | RegexOptions.CultureInvariant);

    // Query only the temporary local log. Do not retain it after setup.
    internal void InspectLog(TextReader reader)
    {
        string line, last = null;
        while ((line = reader.ReadLine()) != null)
        {
            if (line.Length > 8192) continue;
            if (line.IndexOf("Action start", StringComparison.OrdinalIgnoreCase) >= 0 ||
                line.IndexOf("Début de l'action", StringComparison.OrdinalIgnoreCase) >= 0 ||
                line.IndexOf("ActionStart(Name=", StringComparison.Ordinal) >= 0 ||
                line.IndexOf("Doing action:", StringComparison.Ordinal) >= 0)
            {
                var action = Actions.Match(line);
                if (action.Success) last = action.Value;
            }
            if (FailedAction.IsMatch(line))
            {
                var action = Actions.Match(line);
                if (FailedAt == null || FailedAt == "Initialisation") FailedAt = action.Success ? action.Value : last;
                break;
            }
            if (Detail != 0 || line.Contains("Note: 1:") || line.Contains("SELECT ") || line.Contains("Property(")) continue;
            var problem = Failure.Match(line);
            int code;
            if (problem.Success && Int32.TryParse(problem.Groups[1].Value, out code))
                OnError(code, last);
        }
    }

    internal string Report(int code)
    {
        return "Lounge " + App.FileNumber + " · Windows x64 · " + Mode +
            "\r\nWindows Installer " + code + (Detail != 0 ? " · Détail " + Detail : "") +
            "\r\n" + (FailedAt != null ? "Étape en erreur " + FailedAt : "Dernière étape observée " + Action) +
            " · " + LastProgress + " %" +
            (FilesInUse ? "\r\nFichiers utilisés" : "") + (DiskFull ? "\r\nEspace insuffisant" : "") +
            (!HasLog && !HasEvents ? "\r\nDiagnostic Windows indisponible" : "");
    }

    internal string Help(int code)
    {
        if (code == 1618) return "Une installation est en cours. Attends qu’elle se termine.";
        if (code == 1602) return "Installation annulée dans Windows.";
        if (DiskFull || Detail == 1307 || code == 112) return "Espace insuffisant. Libère de la place sur le disque système.";
        if (FilesInUse || Detail == 1306)
            return "Un fichier est utilisé. Ferme Lounge et les autres lecteurs ouverts.";
        switch (Detail != 0 ? Detail : code)
        {
            case 1304: case 1310: case 1402: case 1406:
                return "Windows ne peut pas écrire dans le dossier ou le registre. Copie le diagnostic.";
            case 1303: case 1321: case 1925:
                return "Windows refuse l’accès. Vérifie les droits du compte et les alertes de sécurité.";
            case 1612: case 1714:
                return "Windows ne peut pas retrouver ou retirer l’ancienne version.";
            case 1324: case 1327: case 1606:
                return "Windows ne trouve pas un dossier ou un lecteur nécessaire.";
            case 1335: case 1305: case 1308: case 1309: case 1311: case 1619: case 1620: case 2203:
                return "Windows ne peut pas lire le paquet. Copie le diagnostic.";
            case 1625:
                return "La stratégie de sécurité Windows ne permet pas cette installation.";
            case 1316: return "Windows a rencontré une erreur de lecture. Copie le diagnostic.";
            case 1638: return "Une autre version est déjà installée. Vérifie les applications installées.";
        }
        if (FailedAt == "RemoveExistingProducts") return "La mise à jour bloque au retrait de l’ancienne version.";
        return "Copie le diagnostic pour identifier la cause du blocage.";
    }

    // Records expose action names and error codes independent of the Windows UI language.
    [UnmanagedFunctionPointer(CallingConvention.Winapi)]
    delegate int RecordHandler(IntPtr context, uint type, uint record);
    [DllImport("msi.dll", ExactSpelling = true)]
    static extern uint MsiSetExternalUIRecord(RecordHandler callback, uint mask, IntPtr context, out IntPtr previous);
    [DllImport("msi.dll", ExactSpelling = true)]
    static extern int MsiRecordGetInteger(uint record, uint field);
    [DllImport("msi.dll", CharSet = CharSet.Unicode, ExactSpelling = true)]
    static extern uint MsiRecordGetStringW(uint record, uint field, StringBuilder value, ref uint size);
    [DllImport("msi.dll", CharSet = CharSet.Unicode, ExactSpelling = true)]
    static extern uint MsiEnableLogW(uint flags, string path, uint attributes);

    RecordHandler callback;
    int Observe(IntPtr context, uint message, uint record)
    {
        try
        {
            switch (message >> 24)
            {
                case 0: case 1:
                    if (record != 0) OnError(MsiRecordGetInteger(record, 1), Action);
                    break;
                case 5: case 25:
                    FilesInUse = true;
                    break;
                case 7:
                    DiskFull = true;
                    break;
                case 8:
                    if (record == 0) break;
                    uint capacity = 128;
                    var name = new StringBuilder((int)capacity);
                    if (MsiRecordGetStringW(record, 1, name, ref capacity) == 0) OnAction(name.ToString());
                    break;
            }
        }
        catch (Exception) { /* A diagnostic cannot change the installation result. */ }
        return 0; // Do not answer or dismiss installer prompts.
    }

    internal int Monitor(string log, Func<int> install)
    {
        IntPtr previous;
        callback = Observe;
        try
        {
            HasEvents = MsiSetExternalUIRecord(callback, 1u | 2u | 32u | 128u | 256u | (1u << 25), IntPtr.Zero, out previous) == 0;
            HasLog = MsiEnableLogW(1u | 2u | 4u | 16u | 256u | 4096u, log, 0) == 0;
            return install();
        }
        finally
        {
            if (HasEvents) MsiSetExternalUIRecord(null, 0, IntPtr.Zero, out previous);
            if (HasLog) MsiEnableLogW(0, null, 0);
            GC.KeepAlive(callback);
            if (HasLog && (Detail == 0 || FailedAt == null || FailedAt == "Initialisation"))
            {
                try { using (var file = new StreamReader(log, Encoding.Default, true)) InspectLog(file); }
                catch (IOException) { }
                catch (UnauthorizedAccessException) { }
            }
        }
    }
}
