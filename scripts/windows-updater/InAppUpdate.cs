using System;
using System.Diagnostics;
using System.IO;
using System.Windows.Input;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Security.Principal;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Threading;

// The preview is a child of the visible rendering surface, not a sibling behind it.
// Only the installer runs elevated, in its own window after the user confirms.
sealed partial class UpdaterWindow
{
    [DllImport("user32.dll", CharSet = CharSet.Unicode)] static extern IntPtr FindWindow(string cls, string name);
    [DllImport("user32.dll")] static extern bool IsIconic(IntPtr window);
    [DllImport("user32.dll")] static extern bool ShowWindowAsync(IntPtr window, int cmd);
    [DllImport("user32.dll")] static extern bool SetForegroundWindow(IntPtr window);
#if SETUP
    static readonly string Caption = "Installer Lounge " + App.Number;
#else
    static readonly string Caption = "Lounge " + App.Number + " — Mise à jour";
#endif
    static readonly string ProgressCaption = "Lounge " + App.Number + " — Installation";

    public static bool Elevated {
        get { using (var id = WindowsIdentity.GetCurrent()) return new WindowsPrincipal(id).IsInRole(WindowsBuiltInRole.Administrator); }
    }

    internal static void BringForward(IntPtr h)
    {
        if (IsIconic(h)) ShowWindowAsync(h, 9);
        SetForegroundWindow(h);
    }

    internal static bool RestoreExisting(bool installing)
    {
        var h = FindWindow(null, installing ? ProgressCaption : Caption);
        if (h == IntPtr.Zero && !installing)
        {
            IntPtr frame, canvas;
            if (Locate(out frame, out canvas) && FindWindowEx(canvas,IntPtr.Zero,null,Caption)!=IntPtr.Zero)
            {
                BringForward(frame);
                return true;
            }
        }
        if (h == IntPtr.Zero) return false;
        BringForward(h);
        return true;
    }

    [StructLayout(LayoutKind.Sequential)] struct Bounds { public int Left,Top,Right,Bottom; }
    [StructLayout(LayoutKind.Sequential)] struct Pixel { public int X,Y; }
    [DllImport("user32.dll",CharSet=CharSet.Unicode)] static extern IntPtr FindWindowEx(IntPtr parent,IntPtr after,string cls,string name);
    [DllImport("user32.dll")] static extern bool GetClientRect(IntPtr h,out Bounds rect);
    [DllImport("user32.dll")] static extern bool ClientToScreen(IntPtr h,ref Pixel p);
    [DllImport("user32.dll")] static extern bool IsWindowVisible(IntPtr h);
    [DllImport("user32.dll")] static extern bool IsWindow(IntPtr h);
    [DllImport("user32.dll")] static extern IntPtr ChildWindowFromPointEx(IntPtr h, Pixel p, uint flags);
    [DllImport("user32.dll")] static extern bool SetWindowPos(IntPtr h,IntPtr order,int x,int y,int w,int height,uint flags);
    [DllImport("user32.dll")] static extern IntPtr GetForegroundWindow();
    [DllImport("user32.dll")] static extern uint GetWindowThreadProcessId(IntPtr h,out uint id);
    [DllImport("user32.dll")] static extern uint GetDpiForWindow(IntPtr h);
    HwndSource preview;
    DispatcherTimer watch;
    IntPtr hostFrame;
    bool exiting;

    static bool Locate(out IntPtr frame,out IntPtr canvas)
    {
        frame=canvas=IntPtr.Zero;
        var path=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles),"Nawflix","Nawflix.exe");
        var foreground=GetForegroundWindow();
        int session;
        using(var current=Process.GetCurrentProcess())session=current.SessionId;
        foreach(var app in Process.GetProcessesByName("Nawflix"))using(app)try
        {
            var h=app.MainWindowHandle;
            if(h==IntPtr.Zero || app.SessionId!=session || (app.MainWindowTitle!="Nawflix" && app.MainWindowTitle!="Lounge") ||
                !String.Equals(app.MainModule.FileName,path,StringComparison.OrdinalIgnoreCase))continue;
            var surface=FindWindowEx(h,IntPtr.Zero,"SunAwtCanvas",null);
            uint pid;
            if(surface==IntPtr.Zero || GetWindowThreadProcessId(surface,out pid)==0 || pid!=app.Id || !IsWindowVisible(surface))continue;
            if(frame==IntPtr.Zero || h==foreground || (IsIconic(frame) && !IsIconic(h))) { frame=h;canvas=surface; }
        }
        catch(System.ComponentModel.Win32Exception){} catch(InvalidOperationException){}
        return frame!=IntPtr.Zero;
    }

    static bool Front(IntPtr canvas,IntPtr child,Bounds bounds)
    {
        return IsWindowVisible(child) && ChildWindowFromPointEx(canvas,new Pixel{X=bounds.Right/2,Y=bounds.Bottom/2},1)==child;
    }

    internal bool AttachToPlayer(bool automatic)
    {
        IntPtr canvas;
        Bounds bounds;
        if(opens || !Locate(out hostFrame,out canvas))return false;
        BringForward(hostFrame);
        if(!GetClientRect(canvas,out bounds) || bounds.Right<260 || bounds.Bottom<190)return false;
        try
        {
            var p=new HwndSourceParameters(Caption){
                ParentWindow=canvas,WindowStyle=0x40000000|0x10000000|0x04000000,
                Width=bounds.Right,Height=bounds.Bottom
            };
            preview=new HwndSource(p);
            if(!SetWindowPos(preview.Handle,IntPtr.Zero,0,0,bounds.Right,bounds.Bottom,0x0050) ||
               !Front(canvas,preview.Handle,bounds)) { Detach(); return false; }
            startAfterIntro=automatic;
            Content=null;
            root.Width=W;root.Height=H;
            root.SetValue(System.Windows.Documents.TextElement.FontFamilyProperty,FontFamily);
            ((Button)root.FindName("Minimize")).Visibility=Visibility.Collapsed;
            quit.Visibility=Visibility.Collapsed;
            var panel=new Grid{Background=Background};
            panel.Children.Add(new Viewbox{Stretch=Stretch.Uniform,Child=root});
            var back=new Button{Content="Retour",Foreground=Brushes.White,Background=new SolidColorBrush(Color.FromRgb(39,34,41)),
                BorderThickness=new Thickness(0),Padding=new Thickness(19,9,19,9),Margin=new Thickness(14),
                HorizontalAlignment=HorizontalAlignment.Right,VerticalAlignment=VerticalAlignment.Top,Cursor=Cursors.Hand};
            back.Click+=delegate{ExitPreview();};
            panel.Children.Add(back);
            panel.PreviewKeyDown+=delegate(object sender,KeyEventArgs e){if(e.Key==Key.Escape){e.Handled=true;ExitPreview();}};
            preview.CompositionTarget.BackgroundColor=Color.FromRgb(14,14,16);
            preview.RootVisual=panel;
            watch=new DispatcherTimer{Interval=TimeSpan.FromMilliseconds(150)};
            watch.Tick+=delegate{
                if(requesting || exiting)return;
                Bounds area;
                if(preview==null || preview.IsDisposed || !IsWindow(hostFrame) || !GetClientRect(canvas,out area)){
                    ExitPreview();return;
                }
                if(IsIconic(hostFrame) || area.Right<=0 || area.Bottom<=0)return;
                if(bounds.Right!=area.Right || bounds.Bottom!=area.Bottom || !Front(canvas,preview.Handle,area))
                {
                    if(!SetWindowPos(preview.Handle,IntPtr.Zero,0,0,area.Right,area.Bottom,0x0050) ||
                       !Front(canvas,preview.Handle,area)){ Standalone();return; }
                    bounds=area;
                }
                if(clock.Elapsed.TotalSeconds>2 && now<.08)Standalone();
            };
            watch.Start();
            clock.Start();
            CompositionTarget.Rendering+=DrawPreview;
            return true;
        }
        catch(Exception){ Detach();return false; }
    }

    void DrawPreview(object sender,EventArgs e)
    {
        if(preview!=null && !preview.IsDisposed && !IsIconic(hostFrame))Frame();
    }

    void Detach()
    {
        CompositionTarget.Rendering-=DrawPreview;
        if(watch!=null)watch.Stop();
        if(preview==null)return;
        if(!preview.IsDisposed)
        {
            var panel=preview.RootVisual as Grid;
            if(panel!=null)((Viewbox)panel.Children[0]).Child=null;
            preview.RootVisual=null;
            preview.Dispose();
        }
        preview=null;
        ((Button)root.FindName("Minimize")).Visibility=Visibility.Visible;
        quit.Visibility=Visibility.Visible;
        root.ClearValue(FrameworkElement.WidthProperty);
        root.ClearValue(FrameworkElement.HeightProperty);
        Content=root;
    }

    void Standalone()
    {
        Detach();
        Application.Current.ShutdownMode=ShutdownMode.OnLastWindowClose;
        Present(false,startAfterIntro);
        Show();
    }

    void ExitPreview()
    {
        if(exiting)return;
        if(preview==null){Close();return;}
        exiting=true;
        Detach();
        if(IsWindow(hostFrame))BringForward(hostFrame);
        Application.Current.Shutdown();
    }

    // Preserve the on-screen position across the privilege boundary without running
    // administrator code inside the application being replaced.
    bool MatchPlayer()
    {
        IntPtr frame,canvas;
        Bounds area;
        Pixel origin=new Pixel();
        if(!Locate(out frame,out canvas) || IsIconic(frame) || !GetClientRect(canvas,out area) ||
            !ClientToScreen(canvas,ref origin) || area.Right<260 || area.Bottom<190)return false;
        double scale;
        try { scale=Math.Max(1,GetDpiForWindow(frame)/96.0); }
        catch(EntryPointNotFoundException){return false;}
        WindowStartupLocation=WindowStartupLocation.Manual;
        Left=origin.X/scale;Top=origin.Y/scale;
        Width=area.Right/scale;Height=area.Bottom/scale;
        Content=null;root.Width=W;root.Height=H;
        Content=new Viewbox { Stretch=Stretch.Uniform,Child=root };
        return true;
    }

    bool startAfterIntro, requesting, launched;
    internal void Present(bool confirmed, bool automatic)
    {
        Title = Elevated ? ProgressCaption : Caption;
        ShowInTaskbar = true;
        startAfterIntro = !confirmed && automatic && !opens;
        var area = SystemParameters.WorkArea;
        var scale = Math.Min(1, Math.Min((area.Width - 16) / W, (area.Height - 16) / H));
        if (!(confirmed && MatchPlayer()) && scale > 0 && scale < 1)
        {
            Width = W * scale; Height = H * scale;
            Content = null;
            root.Width = W; root.Height = H;
            Content = new Viewbox { Stretch = Stretch.Uniform, Child = root };
        }
        ContentRendered += delegate
        {
            if (state != State.Intro) return;
            Activate();
            BringForward(new WindowInteropHelper(this).Handle);
            if (confirmed && !opens) { Go(State.Ready); OnAction(); }
        };
        // Une fenêtre minimisée ne reçoit pas systématiquement de trame WPF.
        var timer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(40) };
        timer.Tick += delegate { if (WindowState == WindowState.Minimized) Frame(); };
        timer.Start();
        Closed += delegate { timer.Stop(); };
    }

    void RequestInstall()
    {
        if (requesting) return;
        requesting = true;
        action.IsEnabled = quit.IsEnabled = false;
        message.Text = "Confirme l’installation dans la fenêtre Windows.";
        try
        {
            using (var next = Process.Start(new ProcessStartInfo(Assembly.GetExecutingAssembly().Location, "/confirme") {
                UseShellExecute = true, Verb = "runas",
                WindowStyle = ProcessWindowStyle.Normal,
                ErrorDialogParentHandle = preview!=null ? hostFrame : new WindowInteropHelper(this).Handle
            }))
            {
                if (next == null) throw new InvalidOperationException();
            }
            ExitPreview();
        }
        catch (System.ComponentModel.Win32Exception ex)
        {
            message.Text = ex.NativeErrorCode == 1223
                ? "Installation annulée. Tu peux reprendre quand tu veux."
                : "Windows n’a pas pu démarrer l’installation (code " + ex.NativeErrorCode + ").";
        }
        catch (Exception) { message.Text = "Impossible de démarrer l’installation. Réessaie depuis ton PC."; }
        finally
        {
            requesting = false;
            action.IsEnabled = quit.IsEnabled = true;
            if (IsVisible) { Activate(); action.Focus(); }
        }
    }

    void OpenApp()
    {
        if (launched) return;
        launched = true;
        try { Installer.Launch(); Close(); }
        catch (Exception)
        {
            message.Text = "Ouverture impossible. Tu peux relancer Lounge depuis le menu Démarrer.";
            action.Content = "Réessayer";
            launched = false;
        }
    }

    void AfterIntro()
    {
        if (!startAfterIntro) return;
        startAfterIntro = false;
        Dispatcher.BeginInvoke(new Action(delegate { if ((IsVisible || preview!=null) && state == State.Ready && !requesting) OnAction(); }));
    }

    void AfterSuccess()
    {
#if !DEMO
        if (Installer.RestartRequired) return;
        var delay = new DispatcherTimer { Interval = TimeSpan.FromSeconds(1.6) };
        delay.Tick += delegate { delay.Stop(); if (IsVisible && state == State.Done) OpenApp(); };
        delay.Start();
        Closed += delegate { delay.Stop(); };
#endif
    }
}
