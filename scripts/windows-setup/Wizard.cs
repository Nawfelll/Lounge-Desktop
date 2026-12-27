using System;
using System.IO;
using System.Diagnostics;
using System.Linq;
using System.Reflection;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Controls;
using System.Windows.Media.Imaging;

#if SETUP
[assembly: AssemblyTitle("Installer Lounge")]
#else
[assembly: AssemblyTitle("Lounge · Maintenance")]
#endif
[assembly: AssemblyCompany("Nawfel")]
[assembly: AssemblyProduct("Lounge")]
[assembly: AssemblyVersion("3.0.4.0")]
[assembly: AssemblyFileVersion("3.0.4.0")]
[assembly: System.Runtime.Versioning.TargetFramework(".NETFramework,Version=v4.7.2")]

internal partial class Goodbye {
#if !SETUP
    static int parent;
#endif
    static double began;
#if SETUP
    const string Heading="Installer Lounge";
    const string Prompt="Lounge sera installé pour ta session Windows.\nRetrouve ensuite Moka dans le menu Démarrer.";
    const string Action="Installer Lounge";
    const string Status="Installation de Lounge";
#else
    const string Heading="Désinstaller Lounge ?";
    const string Prompt="Lounge va se fermer. Tes films, ton compte et tes réglages resteront sur ce PC.\nLes fichiers ajoutés ou modifiés seront conservés.";
    const string Action="Désinstaller Lounge";
    const string Status="Désinstallation de Lounge";
#endif
    static void Build(){
        root=new Grid{Width=840,Height=560,ClipToBounds=true};
        art=new Orbit();root.Children.Add(art);
        Label(22,17,pink,FontWeights.Bold,"Lounge    /    "+Layout.InstallId).TextAlignment=TextAlignment.Left;
        title=Label(306,33,Brushes.White,FontWeights.Bold,Heading);
        details=Label(365,17,soft,FontWeights.Normal,Prompt);
        path=Label(421,13,soft,FontWeights.Normal,Layout.Target);
        path.TextTrimming=TextTrimming.CharacterEllipsis;
        path.TextWrapping=TextWrapping.NoWrap;path.ToolTip=Layout.Target;
        yes=ActionButton(Action,night,pink,215,428,474);
        no=ActionButton("Annuler",Brushes.White,new SolidColorBrush(Color.FromRgb(50,42,58)),170,242,474);
        close=ActionButton("×",soft,Brushes.Transparent,46,778,8);
        System.Windows.Automation.AutomationProperties.SetName(close,"Fermer");
    }
    static void Report(double x) {Interlocked.Exchange(ref progress,x);}
#if !SETUP
    static void AwaitClient() {
        Layout.CheckPath(Layout.Target);
        if(parent==0)return;
        // The app owns its shutdown and decides whether to close. No process is killed.
        Process app;
        try {app=Process.GetProcessById(parent);}catch(ArgumentException){return;}
        using(app){
            if (app.HasExited)return;
            if(!String.Equals(app.MainModule.FileName,Layout.Launcher,StringComparison.OrdinalIgnoreCase))
                throw new IOException("Session différente.");
            Console.Out.WriteLine("CLOSE_LOUNGE");
            Console.Out.Flush();
            if(!app.WaitForExit(30000))throw new TimeoutException();
        }
    }
#endif
    static async Task Start() {
        if(working || finished)return;
        working=true;began=clock.Elapsed.TotalSeconds;
        yes.Visibility=no.Visibility=close.Visibility=Visibility.Hidden;
        art.Working=true;
        title.Text=Status;
        details.Text="Vérification des fichiers…";
        bool open=false;
        try {
#if SETUP
            bool shortcuts=await Task.Run(()=>Install.Run(Report));
            open=true;installed=true;
            title.Text="Lounge est prêt";
            details.Text=shortcuts?"Lance Lounge ici ou depuis le menu Démarrer.\nPour le retirer, ouvre Paramètres → Lounge → Sur ce PC.":
                "Lounge est installé. Windows n’a pas pu créer tous les raccourcis.\nTu peux aussi ouvrir Lounge.exe dans le dossier ci-dessous.";
#else
            var result=await Task.Run(()=>{
                AwaitClient();
                return PortableScope.Run(true,Report);
            });
            bool ok=result.Blocked==0 && Layout.Unregister();
            title.Text=ok?"À la prochaine !":"Retrait incomplet";
            details.Text=ok?"Lounge a été désinstallé. Tes fichiers personnels sont toujours là."+
                (result.Kept>0?"\nFichiers modifiés conservés : "+result.Kept:""):
                "Windows n’a pas pu retirer tous les éléments de Lounge.";
#endif
            Report(1);
            if(SystemParameters.ClientAreaAnimation)await Task.Delay(Math.Max(0,2000-(int)((clock.Elapsed.TotalSeconds-began)*1000)));
            art.Goodbye=true;
        }catch(Exception e){
#if SETUP
            title.Text="Installation interrompue";
            details.Text=e is InvalidOperationException?e.Message:
                "Vérifie l’espace libre et ferme Lounge avant de réessayer.\nUn dossier déjà occupé par une autre copie ne sera pas remplacé.";
#else
            title.Text=e is TimeoutException?"Lounge est toujours ouvert":"Retrait interrompu";
            details.Text="Vérifie que Lounge est fermé. Un fichier est peut-être occupé\nou cette copie n’a pas pu être vérifiée.";
#endif
        }
        finished=true;working=false;art.Working=false;
        close.Visibility=no.Visibility=Visibility.Visible;
        no.Content="Fermer";
        if(open){yes.Content="Ouvrir Lounge";yes.Visibility=Visibility.Visible;yes.Focus();}
        else {no.Margin=new Thickness(335,474,0,0);no.Focus();}
    }
#if SETUP
    static async Task Update(int client){
        // Let the old Lounge close by itself. No process is ever killed.
        await Task.Run(()=>{
            try {using(var app=Process.GetProcessById(client))app.WaitForExit(60000);}catch(ArgumentException){}
        });
        await Start();
        if(!installed)return;
        try {
            if(!Install.VerifyExisting())throw new IOException();
            Process.Start(new ProcessStartInfo(Layout.Launcher){WorkingDirectory=Layout.Target,UseShellExecute=false});
            window.Close();
        } catch {details.Text="Impossible d’ouvrir Lounge. Vérifie le dossier d’installation.";}
    }
    static bool installed;
#endif
    static void Tick(object sender,EventArgs args){
        bool motion=SystemParameters.ClientAreaAnimation;
        double time=clock.Elapsed.TotalSeconds;
        art.Clock=motion?time:.2;
        if(working) {
            double p=Interlocked.CompareExchange(ref progress,0,0);
            art.Progress=motion?Math.Min(p,Math.Max(0,(time-began)/1.9)):p;
            if(p<1)details.Text=String.Format("{0}    {1:0} %",Status,100*art.Progress);
        }
        art.InvalidateVisual();
    }
    [STAThread]
    static int Main(string[] args){
#if SETUP
        // "--update <pid>": Lounge downloaded this installer itself and is closing.
        int waiting=0;
        if(args.Length!=0 && (args.Length!=2 || args[0]!="--update" || !Int32.TryParse(args[1],out waiting) || waiting<1))return 1;
#else
        if(args.Length>1 || (args.Length==1 && (!Int32.TryParse(args[0],out parent) || parent<1)))return 1;
#endif
        Build();
#if PREVIEW
        art.Clock=1.6;
        path.Text=@"C:\Users\Moka\AppData\Local\Programs\Lounge Desktop\3.0.4";
        root.Measure(new Size(840,560));root.Arrange(new Rect(0,0,840,560));root.UpdateLayout();
        var bmp=new RenderTargetBitmap(840,560,96,96,PixelFormats.Pbgra32);
        bmp.Render(root);var png=new PngBitmapEncoder();png.Frames.Add(BitmapFrame.Create(bmp));
        using(var f=File.Create("Preview-"+Status+".png"))png.Save(f);
#else
        var app=new Application();
        window=new Window {Title=Heading,WindowStyle=WindowStyle.None,ResizeMode=ResizeMode.NoResize,
            FontFamily=new FontFamily("Segoe UI"),WindowStartupLocation=WindowStartupLocation.CenterScreen,Background=night,
            Width=Math.Min(840,SystemParameters.WorkArea.Width),Height=Math.Min(560,SystemParameters.WorkArea.Height),
            Content=new Viewbox{Child=root,Stretch=Stretch.Uniform}};
        window.Closing+=(s,e)=>{if(working)e.Cancel=true;};
        window.KeyDown+=(s,e)=>{if(e.Key==Key.Escape && !working)window.Close();};
        window.MouseLeftButtonDown+=(s,e)=>{if(e.GetPosition(root).Y<60 && e.LeftButton==MouseButtonState.Pressed)window.DragMove();};
        no.Click+=delegate{if(!working)window.Close();};close.Click+=delegate{if(!working)window.Close();};
        yes.Click+=async delegate{
            if(working)return;
            if(!finished){await Start();return;}
#if SETUP
            try {
                if(!Install.VerifyExisting())throw new IOException();
                Process.Start(new ProcessStartInfo(Layout.Launcher){WorkingDirectory=Layout.Target,UseShellExecute=false});
                window.Close();
            } catch {details.Text="Impossible d’ouvrir Lounge. Vérifie le dossier d’installation.";}
#endif
        };
        window.Loaded+=delegate{clock.Start();CompositionTarget.Rendering+=Tick;no.Focus();};
#if SETUP
        if(waiting!=0)window.Loaded+=async delegate{await Update(waiting);};
#endif
        app.Run(window);
#endif
        return 0;
    }
}
