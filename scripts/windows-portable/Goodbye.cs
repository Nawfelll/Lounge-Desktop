using System;
using System.IO;
using System.Diagnostics;
using System.Linq;
using System.Reflection;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Controls;
using System.Windows.Media.Imaging;

[assembly: AssemblyTitle("Désinstaller Lounge")]
[assembly: AssemblyCompany("Nawfel")]
[assembly: AssemblyProduct("Lounge")]
[assembly: AssemblyVersion("3.0.3.0")]
[assembly: AssemblyFileVersion("3.0.3.0")]
[assembly: System.Runtime.Versioning.TargetFramework(".NETFramework,Version=v4.7.2")]

internal partial class Goodbye {
    static void Build(){
        root=new Grid{Width=840,Height=560,ClipToBounds=true};
        art=new Orbit();root.Children.Add(art);
        var logo=Label(22,17,pink,FontWeights.Bold,"Lounge    /    3.0.3");
        logo.TextAlignment=TextAlignment.Left;
        title=Label(306,33,Brushes.White,FontWeights.Bold,"Désinstaller Lounge ?");
        details=Label(365,17,soft,FontWeights.Normal,"Vérification des fichiers de cette copie…");
        path=Label(421,13,soft,FontWeights.Normal,PortableScope.Target);
        path.TextTrimming=TextTrimming.CharacterEllipsis;
        path.TextWrapping=TextWrapping.NoWrap;path.ToolTip=PortableScope.Target;
        yes=ActionButton("Désinstaller Lounge",night,pink,215,428,474);
        no=ActionButton("Annuler",Brushes.White,new SolidColorBrush(Color.FromRgb(50,42,58)),170,242,474);
        close=ActionButton("×",soft,Brushes.Transparent,46,778,8);
        yes.IsEnabled=false;yes.Opacity=.55;
    }
    static async Task Start(bool remove) {
        working=remove;
        progress=0;
        if(remove){
            yes.Visibility=no.Visibility=Visibility.Hidden;
            close.Visibility=Visibility.Hidden;
            art.Working=true;title.Text="Un dernier tour de piste";
            details.Text="Vérification de la copie de Lounge…";
        }
        var since=Stopwatch.StartNew();
        try {
            var result=await Task.Run(()=>PortableScope.Run(remove,x=>System.Threading.Interlocked.Exchange(ref progress,x)));
            if(!remove) {
                details.Text=String.Format("{0} fichiers de cette copie seront retirés  ·  {1:0} Mo\nTes films, tes réglages et tes autres applications restent en place.",result.Count,result.Bytes/1000000.0);
                yes.IsEnabled=true;yes.Opacity=1;no.Focus();return;
            }
            if(SystemParameters.ClientAreaAnimation)await Task.Delay(Math.Max(0,2200-(int)since.ElapsedMilliseconds));
            art.Goodbye=result.Blocked==0;
            title.Text=art.Goodbye?"À la prochaine !":"Certains fichiers sont occupés";
            details.Text=String.Format("{0} fichiers retirés. {1}\n{2}",result.Removed,
                result.Kept>0?result.Kept+" fichiers modifiés conservés.":"Tes données personnelles restent en place.",
                art.Goodbye?"Tu peux maintenant fermer cette fenêtre.":"Ferme Lounge et relance cet outil pour terminer.");
        } catch(Exception){
            title.Text="Copie non vérifiée";
            details.Text="Ferme Lounge et vérifie que cet outil se trouve à côté du dossier Lounge d’origine.\nUne ancienne installation ou un dossier lié ne peut pas être traité ici.";
        }
        finished=true;working=false;art.Working=false;
        yes.Visibility=Visibility.Hidden;
        close.Visibility=no.Visibility=Visibility.Visible;
        no.Margin=new Thickness(335,474,0,0);no.Content="Fermer";no.Focus();
    }
    static void Tick(object sender,EventArgs args){
        var motion=SystemParameters.ClientAreaAnimation;
        double time=clock.Elapsed.TotalSeconds;
        art.Clock=motion?time:.2;
        if(working){
            double p=System.Threading.Interlocked.CompareExchange(ref progress,0,0);
            art.Progress=motion?Math.Min(p,Math.Max(0,(time-began)/2.13)):p;
            details.Text=String.Format("Retrait de cette copie de Lounge     {0:0} %",100*art.Progress);
        }
        art.InvalidateVisual();
    }
    static double began;
    [STAThread]
    static void Main(){
        Build();
#if PREVIEW
        art.Clock=1.6;
        details.Text="Les fichiers de cette copie seront retirés.\nTes films, tes réglages et tes autres applications restent en place.";
        path.Text=@"D:\Applications\Lounge";
        yes.IsEnabled=true;yes.Opacity=1;
        root.Measure(new Size(840,560));root.Arrange(new Rect(0,0,840,560));root.UpdateLayout();
        var bmp=new RenderTargetBitmap(840,560,96,96,PixelFormats.Pbgra32);
        bmp.Render(root);var png=new PngBitmapEncoder();png.Frames.Add(BitmapFrame.Create(bmp));
        using(var f=File.Create("Apercu.png"))png.Save(f);
#else
        var app=new Application();
        window=new Window {Title="Désinstaller Lounge",WindowStyle=WindowStyle.None,ResizeMode=ResizeMode.NoResize,
            FontFamily=new FontFamily("Segoe UI"),WindowStartupLocation=WindowStartupLocation.CenterScreen,Background=night,
            Width=Math.Min(840,SystemParameters.WorkArea.Width),Height=Math.Min(560,SystemParameters.WorkArea.Height),
            Content=new Viewbox{Child=root,Stretch=Stretch.Uniform}};
        window.Closing+=(s,e)=>{if(working)e.Cancel=true;};
        window.KeyDown+=(s,e)=>{if(e.Key==Key.Escape && !working)window.Close();};
        window.MouseLeftButtonDown+=(s,e)=>{if(e.GetPosition(root).Y<60 && e.LeftButton==MouseButtonState.Pressed)window.DragMove();};
        no.Click+=delegate{if(!working)window.Close();};close.Click+=delegate{if(!working)window.Close();};
        yes.Click+=async delegate{if(!working && !finished && yes.IsEnabled){began=clock.Elapsed.TotalSeconds;await Start(true);}};
        window.Loaded+=async delegate{clock.Start();CompositionTarget.Rendering+=Tick;await Start(false);};
        app.Run(window);
#endif
    }
}
