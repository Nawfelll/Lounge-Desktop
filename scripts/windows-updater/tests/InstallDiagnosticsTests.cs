// Compile with InstallDiagnostics.cs only. No installation, disk access or real user data.
using System;
using System.IO;

static class App { public const string FileNumber = "Test"; }

static class InstallDiagnosticsTests
{
    static int checks;
    static void Check(bool success, string label)
    {
        if (!success) throw new Exception(label);
        checks++;
    }

    static int Main()
    {
        try { Verify(); }
        catch (Exception ex) { Console.Error.WriteLine(ex.Message); return 1; }
        Console.WriteLine("{0} checks passed", checks);
        return 0;
    }

    static void Verify()
    {
        var ctx = new InstallDiagnostics(true);
        ctx.InspectLog(new StringReader(
            "Action start 18:31:00: InstallFiles.\nError 1303. Cannot access C:\\Users\\SECRET\\Documents\n" +
            "Action ended 18:31:22: InstallFiles. Return value 3.\nError 1722. sample"));
        Check(ctx.Detail == 1303 && ctx.FailedAt == "InstallFiles", "First error before rollback");
        Check(!ctx.Report(1603).Contains("SECRET") && ctx.Report(1603).Contains("1303"), "No raw path");

        ctx = new InstallDiagnostics(true);
        ctx.InspectLog(new StringReader(
            "MSI (s): Note: 1: 2228 2: 3: Error 4: SELECT Message FROM Error WHERE Error = 1302\n" +
            "Fin de l'action 20:00:00 : RemoveExistingProducts. Valeur renvoyée 3."));
        Check(ctx.Detail == 0 && ctx.FailedAt == "RemoveExistingProducts", "French action result");
        Check(ctx.Help(1603).Contains("ancienne version"), "Upgrade hint");

        ctx = new InstallDiagnostics(false);
        ctx.LastProgress = 32;
        ctx.OnAction("Action 12:22:10: CreateShortcuts. User information");
        ctx.OnError(1603, ctx.Action);
        ctx.OnError(1909, ctx.Action);
        ctx.OnAction("InstallFinalize");
        ctx.OnError(1722, ctx.Action);
        Check(ctx.Report(1603).Contains("32 %"), "MSI progress");
        Check(ctx.Detail == 1909 && ctx.Report(1603).Contains("CreateShortcuts"), "Keep specific error");
        Check(!ctx.Report(1603).Contains("User information"), "No raw action");

        ctx = new InstallDiagnostics(false);
        ctx.InspectLog(new StringReader(
            "MSI (s): Note: 1: 1312 2: secret\nProduct: Lounge -- Error 1312. Cannot create the directory 'secret'.\n" +
            "Action ended 18:55:18: InstallFinalize. Return value 3."));
        Check(ctx.Detail == 1312 && ctx.FailedAt == "InstallFinalize", "Blocked directory with file logging only");
        Check(!ctx.Report(1603).Contains("secret"), "Only numeric details");

        ctx = new InstallDiagnostics(false);
        ctx.OnAction("PrivateAction");
        ctx.OnError(1708, ctx.Action);
        Check(ctx.Detail == 0 && !ctx.Report(1603).Contains("PrivateAction"), "Unknown action");
        Check(ctx.Help(1618).Contains("cours") && ctx.Help(1603).Contains("diagnostic"), "General hints");
        ctx.FilesInUse = true;
        Check(ctx.Help(1603).Contains("utilisé"), "Locked files");
        ctx.DiskFull = true;
        Check(ctx.Help(1603).Contains("Espace"), "Disk space");
    }
}
