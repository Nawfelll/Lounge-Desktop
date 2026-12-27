// Mise a jour de Lounge, version spectacle. Tout est dessine ici : ni video, ni bibliotheque a installer.
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Threading;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Markup;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Media.Media3D;
using System.Windows.Shell;

#if SETUP
[assembly: AssemblyTitle("Installation de Lounge")]
#else
[assembly: AssemblyTitle("Mise à jour de Lounge")]
#endif
[assembly: AssemblyProduct("Lounge")]
[assembly: AssemblyCompany("Nawfel")]
[assembly: AssemblyVersion(App.FileNumber)]
[assembly: AssemblyFileVersion(App.FileNumber)]
[assembly: System.Runtime.Versioning.TargetFramework(".NETFramework,Version=v4.7.2")]

static partial class App
{
    [STAThread]
    static int Main(string[] args)
    {
        try { return Start(args); }
        catch (Exception e)
        {
            MessageBox.Show("Impossible de lancer l’installation de Lounge.\n\n" + e.GetBaseException().Message,
                "Lounge " + Number, MessageBoxButton.OK, MessageBoxImage.Error);
            return 1;
        }
    }

    static int Start(string[] args)
    {
#if DEMO
        if (args.Length == 2 && args[0] == "/extraire") { Installer.Extract(args[1]); return 0; }
        if (args.Length == 2 && args[0] == "/copie") return Installer.Probe(args[1]);
        var group = "Nawflix.Test." + Number;
#else
        var group = "Nawflix.Update." + Number;
        if (UpdaterWindow.RestoreExisting(true)) return 0;
#endif
        bool first;
        bool elevated = UpdaterWindow.Elevated;
        using (new Mutex(true, group + (elevated ? ".Admin" : ".UI"), out first))
        {
            if (!first)
            {
                for (int i = 0; i < 30; i++)
                {
                    if (UpdaterWindow.RestoreExisting(elevated) || UpdaterWindow.RestoreExisting(true)) return 0;
                    Thread.Sleep(100);
                }
                MessageBox.Show("Une installation est déjà ouverte. Retrouve-la dans la barre des tâches.", "Lounge");
                return 1;
            }
            var app = new Application();
            var window = new UpdaterWindow();
#if DEMO
            if (args.Length == 2 && args[0] == "/images") { window.Capture(args[1]); return 0; }
            if (args.Length == 2 && args[0] == "/fluide") window.Measure(args[1]);
            window.Present(false, false);
#else
            bool automatic = args.Length == 1 && args[0] == "/maj";
            if (!elevated && window.AttachToPlayer(automatic))
            {
                app.ShutdownMode = ShutdownMode.OnExplicitShutdown;
                return app.Run();
            }
            window.Present(elevated && args.Length == 1 && args[0] == "/confirme", automatic);
#endif
            return app.Run(window);
        }
    }
}

static class M
{
    public static double Clamp(double v) { return v < 0 ? 0 : v > 1 ? 1 : v; }
    public static double Seg(double t, double a, double b) { return Clamp((t - a) / (b - a)); }
    public static double Lerp(double a, double b, double f) { return a + (b - a) * f; }
    public static double Out(double x) { return 1 - Math.Pow(1 - x, 3); }
    public static double Expo(double x) { return x >= 1 ? 1 : 1 - Math.Pow(2, -10 * x); }
    public static double InOut(double x) { return x < .5 ? 4 * x * x * x : 1 - Math.Pow(-2 * x + 2, 3) / 2; }
    public static double Back(double x) { var c = 1.7; return 1 + (c + 1) * Math.Pow(x - 1, 3) + c * Math.Pow(x - 1, 2); }
    /// Rapprochement regulier, quel que soit le nombre d'images par seconde.
    public static double Ease(double v, double goal, double speed, double dt) { return goal + (v - goal) * Math.Exp(-speed * dt); }
}

/// Surface dessinee a la main a chaque image.
sealed class Layer : FrameworkElement
{
    public Action<DrawingContext> Paint;
    public Layer() { IsHitTestVisible = false; }
    protected override void OnRender(DrawingContext dc) { if (Paint != null) Paint(dc); }
}

sealed partial class UpdaterWindow : Window
{
    enum State { Intro, Ready, Working, Finale, Done, Failed }

    const double W = 960, H = 620, CX = 480, CY = 212, Unit = 116;
    const int Tiles = 60, Stars = 420;
    static readonly Color Pink = Color.FromRgb(0xF8, 0xCF, 0xDF), White = Color.FromRgb(0xF5, 0xF2, 0xF3), Ink = Color.FromRgb(0x1A, 0x16, 0x1B);

    // Logo « Duo », les memes traces que LoungeBrand.kt.
    const string N = "M52.8 0L37.5 0L37.5-27.7Q37.5-31.5 35.1-33.9Q32.8-36.2 29.2-36.2L29.2-36.2Q26.7-36.2 24.8-35.1Q22.9-34.1 21.8-32.1Q20.7-30.2 20.7-27.7L20.7-27.7L20.7 0L5.4 0L5.4-48.6L20.7-48.6L20.7-44.8Q22.3-46.2 24.3-47.3L24.3-47.3Q28.7-49.6 34.3-49.6L34.3-49.6Q39.7-49.6 43.9-47.1Q48-44.5 50.4-40.3Q52.8-36.1 52.8-31.1L52.8-31.1L52.8 0Z";
    const string AW = "M82.9 1L82.9 1Q76.2 1 71.0-2.3Q65.7-5.6 62.7-11.3Q59.6-17 59.6-24.3Q59.6-31.6 62.7-37.3Q65.7-43 71.0-46.3Q76.2-49.6 82.9-49.6L82.9-49.6Q87.8-49.6 91.8-47.7L91.8-47.7Q94.3-46.5 96.3-44.6L96.3-44.6L96.3-48.6L111.3-48.6L111.3 0L96.3 0L96.3-3.9Q94.4-2.1 91.8-0.9L91.8-0.9Q87.8 1 82.9 1ZM86-12.8L86-12.8Q90.9-12.8 93.9-16.1Q96.9-19.3 96.9-24.3L96.9-24.3Q96.9-27.7 95.6-30.3Q94.2-32.9 91.8-34.4Q89.3-35.8 86.1-35.8Q82.9-35.8 80.5-34.4Q78-32.9 76.6-30.3Q75.1-27.7 75.1-24.3L75.1-24.3Q75.1-21 76.5-18.4Q77.9-15.8 80.4-14.3Q82.9-12.8 86-12.8ZM146.4 0L134 0L117.2-48.6L132.2-48.6L140.5-20.4L149.7-48.6L162.1-48.6L171.3-20.4L179.7-48.6L194.7-48.6L177.9 0L165.4 0L156-28L146.4 0Z";
    const string FLIX = "M26.9 0L11.6 0L11.6-35.6L0.9-35.6L0.9-48.6L11.6-48.6L11.6-52.8Q11.6-58.7 14.3-63.5Q16.9-68.2 21.7-71.0Q26.5-73.7 33.1-73.7L33.1-73.7Q38.1-73.7 41.9-72.0Q45.6-70.4 48.4-67.5L48.4-67.5L38.8-57.9Q37.8-58.9 36.6-59.5Q35.3-60 33.6-60L33.6-60Q30.5-60 28.7-58.2Q26.9-56.4 26.9-53.3L26.9-53.3L26.9-48.6L40.9-48.6L40.9-35.6L26.9-35.6L26.9 0ZM66.7 0L51.4 0L51.4-72.6L66.7-72.6L66.7 0ZM92.8 0L77.5 0L77.5-48.6L92.8-48.6L92.8 0ZM85.2-55.3L85.2-55.3Q81.6-55.3 79.3-57.8Q76.9-60.2 76.9-63.7L76.9-63.7Q76.9-67.3 79.3-69.7Q81.6-72.1 85.2-72.1L85.2-72.1Q88.8-72.1 91.1-69.7Q93.4-67.3 93.4-63.7L93.4-63.7Q93.4-60.2 91.1-57.8Q88.8-55.3 85.2-55.3ZM151.4 0L133.7 0L124.7-14.5L115.4 0L98.7 0L116.1-24.8L99.6-48.6L117.5-48.6L125.6-35.4L133.8-48.6L150.4-48.6L134.2-25.1L151.4 0Z";

    struct Star { public double X, Y, Z; public bool Pink; }
    struct Bit { public double X, Y, VX, VY, A, VA, Size, Life; public int Tone; }
    sealed class Tile { public Vector3D Home, Drift, Burst; public double Seed, Size, Pop; public bool Lit; public GeometryModel3D Model; public MatrixTransform3D Place = new MatrixTransform3D(); }

    readonly Random random = new Random(7);
    readonly bool calm = !SystemParameters.ClientAreaAnimation;
    readonly Grid root;
    readonly TextBlock title, percent, message;
    readonly Button action, quit, copyReport;
    readonly LinearGradientBrush shine;
    readonly Layer sky = new Layer(), front = new Layer();
    readonly Viewport3D view = new Viewport3D { ClipToBounds = false, IsHitTestVisible = false };
    readonly TranslateTransform shake = new TranslateTransform();
    readonly ScaleTransform press = new ScaleTransform();
    readonly TranslateTransform pull = new TranslateTransform();
    readonly Star[] stars = new Star[Stars];
    readonly Tile[] tiles = new Tile[Tiles];
    readonly List<Bit> bits = new List<Bit>();
    readonly MatrixTransform3D blockPlace = new MatrixTransform3D(), world = new MatrixTransform3D();
    readonly Pen[,] starPens = new Pen[2, 10];
    readonly Brush[] bitBrushes = { Solid(Pink), Solid(White), Solid(Color.FromRgb(0xE8, 0x8F, 0xB4)), Solid(Color.FromRgb(0x9A, 0x5F, 0x7C)) };
    readonly Brush pinkBrush = Solid(Pink), whiteBrush = Solid(White), inkBrush = Solid(Ink), glow, deepGlow, quiet;
    readonly Geometry naw, flix;
    readonly Material litMaterial, dimMaterial;
    readonly Stopwatch clock = new Stopwatch();
    readonly System.Media.SoundPlayer click, chime;

    State state = State.Intro;
    double last, now, t, shown, speed = .12, spin, gather, mouseX, mouseY, aimX, aimY, charge, buttonShow, textShow, percentShow, blast = -1;
    bool working, hideText, mute;
    string nextTitle, nextMessage, nextAction, result;
    volatile bool finished;

    static Brush Solid(Color c) { var b = new SolidColorBrush(c); b.Freeze(); return b; }
    static Brush Calm()
    {
        var b = new RadialGradientBrush();
        b.GradientStops.Add(new GradientStop(Color.FromArgb(235, 16, 14, 17), 0));
        b.GradientStops.Add(new GradientStop(Color.FromArgb(215, 16, 14, 17), .5));
        b.GradientStops.Add(new GradientStop(Color.FromArgb(0, 16, 14, 17), 1));
        b.Freeze();
        return b;
    }
    static Brush Halo(Color c, byte alpha)
    {
        var b = new RadialGradientBrush();
        b.GradientStops.Add(new GradientStop(Color.FromArgb(alpha, c.R, c.G, c.B), 0));
        b.GradientStops.Add(new GradientStop(Color.FromArgb((byte)(alpha * .38), c.R, c.G, c.B), .4));
        b.GradientStops.Add(new GradientStop(Color.FromArgb(0, c.R, c.G, c.B), 1));
        b.Freeze();
        return b;
    }

    public UpdaterWindow()
    {
        Title = "Mise à jour de Lounge";
        Width = W; Height = H;
        WindowStyle = WindowStyle.None;
        ResizeMode = ResizeMode.CanMinimize;
        WindowStartupLocation = WindowStartupLocation.CenterScreen;
        Background = Solid(Color.FromRgb(14, 14, 16));
        UseLayoutRounding = true;
        TaskbarItemInfo = new TaskbarItemInfo();
        using (var icon = Installer.Resource("icon.png")) Icon = BitmapFrame.Create(icon, BitmapCreateOptions.None, BitmapCacheOption.OnLoad);
        using (var ui = Installer.Resource("Ui.xaml")) root = (Grid)XamlReader.Load(ui);
        Content = root;
        FontFamily = AppFont();
        title = (TextBlock)root.FindName("Title"); percent = (TextBlock)root.FindName("Percent"); message = (TextBlock)root.FindName("Message");
        action = (Button)root.FindName("Action"); quit = (Button)root.FindName("Quit");
        copyReport = (Button)root.FindName("CopyReport");
        copyReport.Click += delegate {
            if (state != State.Failed || String.IsNullOrEmpty(Installer.Diagnostic)) return;
            try {
                Clipboard.SetText(Installer.Diagnostic);
                copyReport.Content = "Diagnostic copié";
            } catch (ExternalException) {
                copyReport.Content = "Copie indisponible · Réessayer";
            }
        };
        action.ApplyTemplate();
        shine = (LinearGradientBrush)action.Template.FindName("Shine", action);
        if (shine.IsFrozen) shine = null;
        var move = new TransformGroup(); move.Children.Add(press); move.Children.Add(pull);
        action.RenderTransform = move;
        root.RenderTransform = shake;

        quiet = Calm(); glow = Halo(Pink, 120); deepGlow = Halo(Color.FromRgb(0x9C, 0x3F, 0x6A), 105);
        for (var c = 0; c < 2; c++) for (var i = 0; i < 10; i++)
        {
            var color = c == 0 ? White : Pink;
            var pen = new Pen(Solid(Color.FromArgb((byte)(22 + i * 24), color.R, color.G, color.B)), .7 + i * .17) { StartLineCap = PenLineCap.Round, EndLineCap = PenLineCap.Round };
            pen.Freeze(); starPens[c, i] = pen;
        }
        for (var i = 0; i < Stars; i++) stars[i] = NewStar(random.NextDouble() * 9 + 1);
        naw = Geometry.Parse(N + AW); flix = Geometry.Parse(FLIX); naw.Freeze(); flix.Freeze();

        litMaterial = Glossy(Color.FromRgb(0xE2, 0x9A, 0xB9), .16); dimMaterial = Glossy(Color.FromRgb(0x4A, 0x36, 0x42), 0);
        BuildScene();

        var stage = (Grid)root.FindName("Stage");
        sky.Paint = PaintSky; front.Paint = PaintFront;
        stage.Children.Add(sky); stage.Children.Add(view); stage.Children.Add(front);

        click = Sound("select.wav"); chime = Sound("chime.wav");
        action.Click += delegate { OnAction(); };
        quit.Click += delegate { ExitPreview(); };
        ((Button)root.FindName("Minimize")).Click += delegate { WindowState = WindowState.Minimized; };
        MouseLeftButtonDown += delegate(object s, MouseButtonEventArgs e) { if (e.ButtonState == MouseButtonState.Pressed) DragMove(); };
        Closing += delegate(object s, System.ComponentModel.CancelEventArgs e) { if (working) e.Cancel = true; };
        SourceInitialized += delegate { var round = 2; try { DwmSetWindowAttribute(new WindowInteropHelper(this).Handle, 33, ref round, 4); } catch (DllNotFoundException) { } };
        Loaded += delegate { clock.Start(); CompositionTarget.Rendering += delegate { Frame(); }; };
        Welcome();
    }

    [DllImport("dwmapi.dll")] static extern int DwmSetWindowAttribute(IntPtr window, int attribute, ref int value, int size);

    static System.Media.SoundPlayer Sound(string name) { var p = new System.Media.SoundPlayer(Installer.Resource(name)); p.Load(); return p; }
    void Play(System.Media.SoundPlayer sound) { if (!mute) try { sound.Play(); } catch (InvalidOperationException) { } }

    /// La police de l'appli ; Segoe si elle ne peut pas etre posee dans le dossier temporaire.
    static FontFamily AppFont()
    {
        try
        {
            // Le processus élevé ne doit jamais nettoyer de répertoires fournis par un tiers.
            var folder = Path.Combine(Path.GetTempPath(), "nawflix-police-" + Guid.NewGuid().ToString("N"));
            Directory.CreateDirectory(folder);
            AppDomain.CurrentDomain.ProcessExit += delegate
            {
                try
                {
                    File.Delete(Path.Combine(folder, "regular.ttf"));
                    File.Delete(Path.Combine(folder, "bold.ttf"));
                    Directory.Delete(folder);
                }
                catch (IOException) { }
                catch (UnauthorizedAccessException) { }
            };
            foreach (var name in new[] { "regular.ttf", "bold.ttf" })
                using (var source = Installer.Resource(name)) using (var file = File.Create(Path.Combine(folder, name))) source.CopyTo(file);
            foreach (var family in Fonts.GetFontFamilies(new Uri(folder + "\\"))) return family;
        }
        catch (IOException) { }
        catch (UnauthorizedAccessException) { }
        return new FontFamily("Segoe UI Variable Display, Segoe UI");
    }

    void Welcome()
    {
#if DEMO && SETUP
        Version installed = null;
#else
        string code;
        var installed = Installer.Installed(out code);
#endif
        var target = new Version(App.PackageNumber);
        opens = installed != null && installed >= target;
        string label = installed != null && installed.Major == 3 && installed.Minor == 6
            ? (installed.Build == 0 ? "3.0.0" : installed.Build == 1 ? "3.0.0" : "3.0." + (installed.Build - 1))
            : installed != null && installed.Major == 3 && installed.Minor > 6
            ? "3." + (installed.Minor - 6) + "." + installed.Build : Convert.ToString(installed);
        string displayVersion = App.FileNumber == "3.0.0.3" ? "3.0.0 R3" : App.Number;
        if (opens) Say("Lounge est déjà à jour", "La version " + label + " est installée sur ce PC.", "Ouvrir Lounge");
        else if (installed == null) Say("Bienvenue sur Lounge", "Version " + displayVersion + "   ·   Windows 64 bits", "Installer Lounge");
        else Say("Passe à Lounge " + displayVersion, "Version actuelle " + label + "  ·  Tes réglages et tes playlists seront conservés.", "Mettre à jour");
        Apply();
    }
    bool opens;

    void Say(string a, string b, string c) { nextTitle = a; nextMessage = b; nextAction = c; }
    void Apply()
    {
        if (nextTitle == null) return;
        title.Text = nextTitle; message.Text = nextMessage;
        if (nextAction != null) action.Content = nextAction;
        nextTitle = null;
    }

    // ---------- Scene 3D ----------

    static Material Glossy(Color c, double emit)
    {
        var g = new MaterialGroup();
        g.Children.Add(new DiffuseMaterial(Solid(c)));
        if (emit > 0) g.Children.Add(new EmissiveMaterial(Solid(Color.FromArgb((byte)(255 * emit), c.R, c.G, c.B))));
        g.Children.Add(new SpecularMaterial(Solid(Color.FromArgb(70, 255, 225, 238)), 45));
        g.Freeze();
        return g;
    }

    static List<Point> Outline(double radius)
    {
        var points = new List<Point>();
        var c = .5 - radius;
        for (var k = 0; k < 4; k++) for (var i = 0; i <= 10; i++)
        {
            var a = (k * 90 + i * 9) * Math.PI / 180;
            points.Add(new Point((k == 0 || k == 3 ? c : -c) + Math.Cos(a) * radius, (k < 2 ? c : -c) + Math.Sin(a) * radius));
        }
        return points;
    }

    static MeshGeometry3D Face(double radius, double depth, bool back)
    {
        var mesh = new MeshGeometry3D(); var o = Outline(radius); var z = back ? -depth / 2 : depth / 2;
        mesh.Positions.Add(new Point3D(0, 0, z)); mesh.TextureCoordinates.Add(new Point(.5, .5)); mesh.Normals.Add(new Vector3D(0, 0, back ? -1 : 1));
        foreach (var p in o) { mesh.Positions.Add(new Point3D(p.X, p.Y, z)); mesh.TextureCoordinates.Add(new Point(back ? .5 - p.X : p.X + .5, .5 - p.Y)); mesh.Normals.Add(new Vector3D(0, 0, back ? -1 : 1)); }
        for (var i = 0; i < o.Count; i++) { int a = i + 1, b = (i + 1) % o.Count + 1; mesh.TriangleIndices.Add(0); mesh.TriangleIndices.Add(back ? b : a); mesh.TriangleIndices.Add(back ? a : b); }
        mesh.Freeze();
        return mesh;
    }

    static MeshGeometry3D Side(double radius, double depth)
    {
        var mesh = new MeshGeometry3D(); var o = Outline(radius); var c = .5 - radius;
        foreach (var p in o)
        {
            var normal = new Vector3D(p.X - Math.Sign(p.X) * c, p.Y - Math.Sign(p.Y) * c, 0); normal.Normalize();
            mesh.Positions.Add(new Point3D(p.X, p.Y, depth / 2)); mesh.Positions.Add(new Point3D(p.X, p.Y, -depth / 2));
            mesh.Normals.Add(normal); mesh.Normals.Add(normal);
        }
        for (var i = 0; i < o.Count; i++)
        {
            int a = i * 2, b = (i + 1) % o.Count * 2;
            foreach (var k in new[] { a, a + 1, b, b, a + 1, b + 1 }) mesh.TriangleIndices.Add(k);
        }
        mesh.Freeze();
        return mesh;
    }

    static MeshGeometry3D Merge(params MeshGeometry3D[] parts)
    {
        var mesh = new MeshGeometry3D();
        foreach (var part in parts)
        {
            var start = mesh.Positions.Count;
            foreach (var p in part.Positions) mesh.Positions.Add(p);
            foreach (var n in part.Normals) mesh.Normals.Add(n);
            foreach (var i in part.TriangleIndices) mesh.TriangleIndices.Add(start + i);
        }
        mesh.Freeze();
        return mesh;
    }

    Material Stamp()
    {
        var visual = new DrawingVisual();
        using (var dc = visual.RenderOpen())
        {
            dc.DrawRectangle(new LinearGradientBrush(Color.FromRgb(0xFF, 0xE3, 0xED), Color.FromRgb(0xF1, 0xB9, 0xCF), 55), null, new Rect(0, 0, 768, 768));
            dc.PushTransform(new TranslateTransform(384, 384)); dc.PushTransform(new ScaleTransform(9.4, 9.4)); dc.PushTransform(new TranslateTransform(-32, -32));
            dc.DrawGeometry(inkBrush, null, MokaIcon); dc.Pop(); dc.Pop(); dc.Pop();
        }
        var image = new RenderTargetBitmap(768, 768, 96, 96, PixelFormats.Pbgra32); image.Render(visual); image.Freeze();
        var brush = new ImageBrush(image); brush.Freeze();
        var g = new MaterialGroup(); g.Children.Add(new DiffuseMaterial(brush));
        g.Children.Add(new SpecularMaterial(Solid(Color.FromArgb(42, 255, 225, 238)), 24));
        return g;
    }

    void BuildScene()
    {
        view.Camera = new PerspectiveCamera(new Point3D(0, 0, 10), new Vector3D(0, 0, -1), new Vector3D(0, 1, 0), 45);
        var scene = new Model3DGroup();
        scene.Children.Add(new AmbientLight(Color.FromRgb(0x5C, 0x50, 0x58)));
        scene.Children.Add(new DirectionalLight(Color.FromRgb(0xC8, 0xBE, 0xC4), new Vector3D(-.45, -.7, -1)));
        scene.Children.Add(new PointLight(Color.FromRgb(0x90, 0x40, 0x68), new Point3D(-5, -2, 4)));
        var block = new Model3DGroup { Transform = blockPlace };
        block.Children.Add(new GeometryModel3D(Face(.17, .34, false), Stamp()));
        block.Children.Add(new GeometryModel3D(Merge(Side(.17, .34), Face(.17, .34, true)), Glossy(Color.FromRgb(0xDB, 0x8F, 0xAE), 0)));
        scene.Children.Add(block);
        var mesh = Merge(Face(.24, .4, false), Side(.24, .4), Face(.24, .4, true));
        var swarm = new Model3DGroup { Transform = world };
        for (var i = 0; i < Tiles; i++)
        {
            var a = random.NextDouble() * Math.PI * 2; var r = 2.3 + random.NextDouble() * 3.6;
            var b = random.NextDouble() * Math.PI * 2;
            var tile = tiles[i] = new Tile
            {
                Home = new Vector3D(Math.Cos(a) * r, Math.Sin(a) * r * .75 - .3, -4.5 + random.NextDouble() * 5.5),
                Drift = new Vector3D(random.NextDouble() - .5, random.NextDouble() - .5, random.NextDouble() - .5),
                Burst = new Vector3D(Math.Cos(b), Math.Sin(b), random.NextDouble() * 2.6 - .5) * (5 + random.NextDouble() * 9),
                Seed = random.NextDouble() * 100, Size = .09 + random.NextDouble() * .15
            };
            tile.Model = new GeometryModel3D(mesh, dimMaterial) { Transform = tile.Place };
            swarm.Children.Add(tile.Model);
        }
        scene.Children.Add(swarm);
        view.Children.Add(new ModelVisual3D { Content = scene });
    }

    // ---------- Deroulement ----------

    void Go(State next) { state = next; t = 0; }

    void OnAction()
    {
        if (working || requesting) return;
        Play(click);
#if !DEMO
        if (state == State.Done && Installer.RestartRequired) { Close(); return; }
        if (opens || state == State.Done) { OpenApp(); return; }
#endif
        if (state != State.Ready && state != State.Failed) return;
#if !DEMO
        if (!Elevated) { RequestInstall(); return; }
#endif
        action.IsEnabled = false; quit.IsEnabled = false;
        copyReport.Visibility = Visibility.Collapsed;
        action.Margin = new Thickness(0,528,0,0);
        title.FontSize = 38;
        working = true; finished = false; shown = 0; blast = -1; hideText = true;
        foreach (var tile in tiles) { tile.Lit = false; tile.Model.Material = dimMaterial; }
        Go(State.Working);
        TaskbarItemInfo.ProgressState = TaskbarItemProgressState.Normal;
        var thread = new Thread(delegate()
        {
            try { result = Work(); } catch (Exception error) { result = "L'installation n'a pas marché : " + error.Message; }
            finished = true;
        });
        thread.IsBackground = true;
        thread.Start();
    }

    static string Work()
    {
#if DEMO
        return Installer.Fake();
#else
        return Installer.Run();
#endif
    }

    void Frame()
    {
        var time = clock.Elapsed.TotalSeconds;
        if (time - last < .004) return;
        var dt = Math.Min(time - last, .05); last = time;
        if (WindowState == WindowState.Minimized && state != State.Working && state != State.Finale) return;
        var p = Mouse.GetPosition(root);
        if (root.IsMouseOver) { aimX = M.Clamp(p.X / W) * 2 - 1; aimY = M.Clamp(p.Y / H) * 2 - 1; } else { aimX = aimY = 0; }
        Magnet(p, dt);
        Advance(dt, Installer.Progress);
    }

    void Magnet(Point p, double dt)
    {
        double dx = p.X - (copyReport.IsVisible ? CX - 142 : CX), dy = p.Y - 558, near = action.IsEnabled && root.IsMouseOver ? M.Clamp(1 - Math.Sqrt(dx * dx / 4 + dy * dy) / 110) : 0;
        pull.X = M.Ease(pull.X, dx * .16 * near, 12, dt); pull.Y = M.Ease(pull.Y, dy * .22 * near, 12, dt);
        hover = M.Ease(hover, action.IsMouseOver && action.IsEnabled ? 1 : 0, 10, dt);
    }
    double hover, next;

    void Advance(double dt, double progress)
    {
        now += dt; t += dt;
        mouseX = M.Ease(mouseX, aimX, 5, dt); mouseY = M.Ease(mouseY, aimY, 5, dt);
        double wantedSpeed = .12, wantedCharge = 0, wantedGather = 0;

        if (state == State.Intro)
        {
            wantedSpeed = t > 1.5 && t < 2.1 ? 1.6 : .12;
            if (t > 3.0) { Go(State.Ready); action.IsEnabled = true; if (root.IsLoaded) action.Focus(); AfterIntro(); }
        }
        else if (state == State.Working)
        {
            shown = M.Ease(shown, finished && result == null ? 1 : Math.Min(progress, .99), 4.5, dt);
            if (finished && result == null && shown > .994) shown = 1;
            wantedSpeed = t < .5 ? .1 : 1.5 + shown * 3.2; wantedGather = t > .5 ? 1 : 0; wantedCharge = .25 + shown * .5;
            percent.Text = Math.Floor(shown * 100) + " %";
            if (t > .3) { hideText = false; title.Text = ""; message.Text = Installer.Step; }
            TaskbarItemInfo.ProgressValue = shown;
            next -= dt;
            for (var i = 0; i < Tiles && next <= 0; i++)
                if (!tiles[i].Lit && t > 1.1 && shown * Tiles >= i + 1) { next = .022; tiles[i].Lit = true; tiles[i].Pop = 1; tiles[i].Model.Material = litMaterial; }
            if (finished && result != null) Fail();
            else if (shown >= 1 && t > 2.4 && tiles[Tiles - 1].Lit) { Go(State.Finale); hideText = true; working = false; }
        }
        else if (state == State.Finale)
        {
            wantedGather = 1; wantedCharge = 1.6; wantedSpeed = t < .85 ? 7 : .3;
            if (t >= .85 && blast < 0) Blast();
            if (t > 2.6)
            {
                Go(State.Done);
                title.Text = "C’est prêt";
                message.Text = Installer.RestartRequired ? "Redémarre Windows pour terminer l’installation." : "Lounge " + App.Number + " est installé.";
                action.Content = Installer.RestartRequired ? "Fermer" : "Ouvrir Lounge";
                AfterSuccess();
                hideText = false; action.IsEnabled = true; quit.IsEnabled = true; if (root.IsLoaded) action.Focus();
                TaskbarItemInfo.ProgressState = TaskbarItemProgressState.None;
            }
        }
        if (blast >= 0) blast += dt;

        speed = M.Ease(speed, calm ? .08 : wantedSpeed, state == State.Finale && t > .85 ? 7 : 2.4, dt);
        gather = M.Ease(gather, wantedGather, 3.4, dt); charge = M.Ease(charge, wantedCharge, 3, dt);
        spin += dt * (calm ? .3 : .5 + charge * 2.2);

        // Textes et bouton
        var intro = state == State.Intro ? M.Out(M.Seg(t, 2.1, 2.7)) : 1;
        textShow = state == State.Intro ? intro : M.Ease(textShow, hideText ? 0 : 1, 9, dt);
        title.Opacity = textShow; message.Opacity = textShow;
        title.RenderTransform = new TranslateTransform(0, (1 - textShow) * 18); message.RenderTransform = new TranslateTransform(0, (1 - textShow) * 26);
        Canvas.SetTop(message, state == State.Working || state == State.Finale ? 506 : 474);
        percentShow = M.Ease(percentShow, state == State.Working && t > .5 ? 1 : 0, 8, dt);
        percent.Opacity = percentShow;
        var beat = 1 + .018 * charge * Math.Sin(now * 7);
        percent.RenderTransformOrigin = new Point(.5, .5); percent.RenderTransform = new ScaleTransform(beat * M.Lerp(.7, 1, percentShow), beat * M.Lerp(.7, 1, percentShow));

        if (state == State.Working)
        {
            // Le bouton se referme en trait de lumiere : l'intro a l'envers.
            var close = M.InOut(M.Seg(t, 0, .34));
            press.ScaleX = M.Lerp(1, .022, close); press.ScaleY = M.Lerp(1, 1.15, close); action.Opacity = t < .34 ? 1 : 0; buttonShow = 0;
        }
        else
        {
            var visible = state == State.Ready || state == State.Done || state == State.Failed || state == State.Intro && t > 2.35;
            buttonShow = M.Clamp(buttonShow + (visible ? dt / .55 : -dt / .2));
            var grow = visible ? M.Back(buttonShow) : buttonShow;
            var pulse = 1 + .012 * Math.Sin(now * 3) + .05 * hover;
            press.ScaleX = Math.Max(.02, grow) * pulse; press.ScaleY = M.Lerp(.6, 1, grow) * pulse; action.Opacity = M.Clamp(buttonShow * 3);
        }
        if (shine != null)
        {
            var s = (now * .42) % 1.0 * 2.6 - .8;
            shine.GradientStops[0].Offset = s - .22; shine.GradientStops[1].Offset = s; shine.GradientStops[2].Offset = s + .22;
        }

        // Secousse de l'explosion
        var kick = blast >= 0 && !calm ? 15 * Math.Exp(-blast * 6.5) : charge > 1 && !calm ? (charge - 1) * 5 : 0;
        shake.X = kick < .1 ? 0 : (random.NextDouble() * 2 - 1) * kick; shake.Y = kick < .1 ? 0 : (random.NextDouble() * 2 - 1) * kick;

        MoveScene(dt);
        for (var i = 0; i < Stars; i++) { stars[i].Z -= speed * dt * 2.4; if (stars[i].Z < .25) stars[i] = NewStar(10); }
        for (var i = bits.Count - 1; i >= 0; i--)
        {
            var b = bits[i]; b.Life -= dt; if (b.Life <= 0 || b.Y > H + 30) { bits.RemoveAt(i); continue; }
            var drag = Math.Exp(-1.7 * dt); b.VX *= drag; b.VY = b.VY * drag + 330 * dt; b.X += b.VX * dt; b.Y += b.VY * dt; b.A += b.VA * dt; bits[i] = b;
        }
        sky.InvalidateVisual(); front.InvalidateVisual();
    }

    void Fail()
    {
        working = false; Go(State.Failed);
        title.FontSize = 34;
        title.Text = Installer.ErrorTitle ?? "Installation interrompue";
        message.Text = result;
        action.Content = "Réessayer";
        if (!String.IsNullOrEmpty(Installer.Diagnostic)) action.Margin = new Thickness(0,528,284,0);
        copyReport.Content = "Copier le diagnostic";
        copyReport.Visibility = String.IsNullOrEmpty(Installer.Diagnostic) ? Visibility.Collapsed : Visibility.Visible;
        action.IsEnabled = true; quit.IsEnabled = true; hideText = false;
        foreach (var tile in tiles) { tile.Lit = false; tile.Model.Material = dimMaterial; }
        TaskbarItemInfo.ProgressState = TaskbarItemProgressState.Error;
    }

    void Blast()
    {
        blast = 0; Play(chime);
        for (var i = 0; i < (calm ? 40 : 230); i++)
        {
            double a = random.NextDouble() * Math.PI * 2, v = 160 + random.NextDouble() * 1050;
            bits.Add(new Bit { X = CX, Y = CY + 20, VX = Math.Cos(a) * v, VY = Math.Sin(a) * v - 190, A = random.NextDouble() * 360, VA = (random.NextDouble() - .5) * 900, Size = 5 + random.NextDouble() * 11, Life = 2.4 + random.NextDouble() * 2.6, Tone = random.Next(4) });
        }
    }

    static Quaternion Turn(double x, double y, double z, double degrees) { return new Quaternion(new Vector3D(x, y, z), degrees); }

    void MoveScene(double dt)
    {
        double lift = (H / 2 - CY) / Unit;
        // Bloc : il arrive en vrille, flotte, tourne de plus en plus vite, puis eclate.
        var enter = state == State.Intro ? M.Expo(M.Seg(t, 1.65, 2.9)) : 1;
        var size = 1.62 * enter * (1 + .06 * charge * Math.Sin(now * 9) * .5);
        if (state == State.Working) size *= 1 - .22 * gather;
        if (state == State.Finale) size *= .78 * (1 + .5 * M.InOut(M.Seg(t, .45, .85)));
        if (blast >= 0) size = 0.0001;
        var m = Matrix3D.Identity;
        m.Scale(new Vector3D(Math.Max(size, .0001), Math.Max(size, .0001), Math.Max(size, .0001)));
        m.Rotate(Turn(0, 0, 1, 7 + 3 * Math.Sin(now * .9)));
        var whirl = state == State.Working ? 360 * M.InOut(M.Seg(t, .45, 1.6)) * 2 + Math.Sin(now * 1.6) * 24 : state == State.Finale ? 1080 * Math.Pow(M.Seg(t, 0, .85), 2.4) : Math.Sin(now * .8) * 16;
        m.Rotate(Turn(0, 1, 0, whirl + mouseX * 32 + (1 - enter) * 540));
        m.Rotate(Turn(1, 0, 0, Math.Sin(now * 1.1) * 7 + mouseY * 24));
        m.Translate(new Vector3D(mouseX * .08, lift + Math.Sin(now * 1.3) * .06 * (1 - gather), (1 - enter) * -14));
        blockPlace.Matrix = m;

        var w = Matrix3D.Identity;
        w.Rotate(Turn(0, 1, 0, mouseX * 14 + gather * Math.Sin(now * .7) * 13)); w.Rotate(Turn(1, 0, 0, mouseY * 12 + gather * Math.Cos(now * .9) * 11));
        w.Translate(new Vector3D(0, lift, 0));
        world.Matrix = w;

        var appear = state == State.Intro ? M.Seg(t, 1.5, 2.8) : 1;
        for (var i = 0; i < Tiles; i++)
        {
            var tile = tiles[i];
            tile.Pop = M.Ease(tile.Pop, 0, 5, dt);
            var a = Math.PI / 2 - i * Math.PI * 2 / Tiles;
            var local = M.InOut(M.Clamp(gather * 1.5 - (i % 12) * .04));
            var radius = 1.52 + .035 * Math.Sin(now * 5 + i * .42) * charge + tile.Pop * .16;
            if (state == State.Finale) radius *= 1 - .55 * M.InOut(M.Seg(t, .2, .85));
            var ring = new Vector3D(Math.Cos(a) * radius, Math.Sin(a) * radius, .12 * Math.Sin(now * 3 + i * .63) * charge);
            var free = tile.Home + tile.Drift * Math.Sin(now * .5 + tile.Seed) * .7;
            var place = free * (1 - local) + ring * local;
            // Passage en spirale, pas en ligne droite.
            var swirl = Math.Sin(local * Math.PI) * 1.1;
            place = new Vector3D(place.X * Math.Cos(swirl) - place.Y * Math.Sin(swirl), place.X * Math.Sin(swirl) + place.Y * Math.Cos(swirl), place.Z);
            if (blast >= 0) place = ring + tile.Burst * M.Expo(M.Clamp(blast / 2.2)) + new Vector3D(0, -blast * blast * .5, 0);
            var scale = M.Lerp(tile.Size, .125, local) * (1 + tile.Pop * 1.5) * M.Out(appear);
            if (blast > 1.6) scale *= Math.Max(.0001, 1 - (blast - 1.6) / 1.6);
            var q = Matrix3D.Identity;
            q.Scale(new Vector3D(Math.Max(scale * M.Lerp(1, .82, local), .0001), Math.Max(scale * M.Lerp(1, 1.5, local), .0001), Math.Max(scale, .0001)));
            var free3 = (1 - local) * (now * 34 + tile.Seed * 57) + (blast >= 0 ? blast * 420 : 0);
            q.Rotate(Turn(.4 + tile.Drift.X, 1, tile.Drift.Z, free3));
            q.Rotate(Turn(0, 1, 0, local * tile.Pop * 220));
            q.Rotate(Turn(0, 0, 1, local * (a * 180 / Math.PI - 90)));
            q.Translate(place);
            tile.Place.Matrix = q;
        }
    }

    Star NewStar(double z)
    {
        double a = random.NextDouble() * Math.PI * 2, r = .5 + random.NextDouble() * 7;
        return new Star { X = Math.Cos(a) * r, Y = Math.Sin(a) * r, Z = z, Pink = random.Next(3) == 0 };
    }

    // ---------- Dessin 2D ----------

    void PaintSky(DrawingContext dc)
    {
        dc.DrawRectangle(Background, null, new Rect(-30, -30, W + 60, H + 60));
        double px = -mouseX * 22, py = -mouseY * 16;
        dc.PushOpacity(M.Clamp(.55 + charge * .4));
        dc.DrawEllipse(deepGlow, null, new Point(CX + Math.Sin(now * .31) * 330 + px, 560 + Math.Cos(now * .23) * 70 + py), 520, 300);
        dc.DrawEllipse(deepGlow, null, new Point(CX + Math.Cos(now * .27) * 380 + px, 40 + Math.Sin(now * .37) * 60 + py), 420, 260);
        dc.Pop();
        for (var i = 0; i < Stars; i++)
        {
            var s = stars[i]; double k = 230 / s.Z, x = CX + s.X * k + px / s.Z, y = CY + s.Y * k + py / s.Z;
            if (x < -60 || x > W + 60 || y < -60 || y > H + 60) continue;
            double back = 230 / (s.Z + .012 + speed * .13);
            var bright = (int)(M.Clamp(1.12 - s.Z / 10) * 9.9);
            dc.DrawLine(starPens[s.Pink ? 1 : 0, Math.Max(0, Math.Min(9, bright))], new Point(CX + s.X * back + px / s.Z, CY + s.Y * back + py / s.Z), new Point(x, y));
        }
        dc.PushOpacity(Math.Max(textShow, percentShow));
        dc.DrawEllipse(quiet, null, new Point(CX, 474), 400, 120);
        dc.Pop();
        // Halo derriere le bloc
        var halo = state == State.Intro ? M.Out(M.Seg(t, 1.8, 2.8)) : blast >= 0 ? Math.Exp(-blast * 1.2) * .8 + .35 : 1;
        dc.PushOpacity(M.Clamp((.42 + charge * .35 + .06 * Math.Sin(now * 2)) * halo));
        var size = 215 + charge * 95 + 10 * Math.Sin(now * 2);
        dc.DrawEllipse(glow, null, new Point(CX, CY), size, size);
        dc.Pop();
        if (action.IsEnabled) { dc.PushOpacity(M.Clamp(buttonShow * (.32 + hover * .5))); dc.DrawEllipse(glow, null, new Point((copyReport.IsVisible ? CX - 142 : CX) + pull.X, 558 + pull.Y), 235 + hover * 40, 92 + hover * 18); dc.Pop(); }
    }

    void PaintFront(DrawingContext dc)
    {
        // Le trait de lumiere quitte le bouton et va percuter le bloc.
        if (state == State.Working && t > .3 && t < 1.2)
        {
            var up = Math.Pow(M.Seg(t, .3, .55), 2);
            if (up < 1) { var y = M.Lerp(558, CY, up); dc.PushOpacity(.35); dc.DrawEllipse(glow, null, new Point(CX, y), 50, 110); dc.Pop(); dc.DrawRoundedRectangle(whiteBrush, null, new Rect(CX - 3, y - 36, 6, 72 + up * 130), 3, 3); }
            Ring(dc, M.Seg(t, .55, 1.15), 330, 9);
        }
        if (blast >= 0)
        {
            Ring(dc, M.Seg(blast, 0, .8), 820, 26); Ring(dc, M.Seg(blast, .1, 1.1), 640, 9); Ring(dc, M.Seg(blast, .22, 1.4), 460, 4);
            foreach (var b in bits)
            {
                dc.PushOpacity(M.Clamp(b.Life * 1.6)); dc.PushTransform(new TranslateTransform(b.X, b.Y)); dc.PushTransform(new RotateTransform(b.A));
                // La largeur varie : le confetti a l'air de tourner sur lui-meme.
                var turn = Math.Abs(Math.Cos(b.A * .021)) * .85 + .15;
                dc.DrawRoundedRectangle(bitBrushes[b.Tone], null, new Rect(-b.Size / 2 * turn, -b.Size * .5, b.Size * turn, b.Size), 2, 2);
                dc.Pop(); dc.Pop(); dc.Pop();
            }
        }
        // Logo : ouverture au centre, repos en haut a gauche, retour triomphal a la fin.
        if (state == State.Intro)
        {
            var go = M.InOut(M.Seg(t, 1.55, 2.25));
            Logo(dc, M.Lerp(CX, 86, go), M.Lerp(H / 2, 38, go), M.Lerp(440, 116, go), t);
        }
        else if (blast >= 0) Logo(dc, CX, CY + 10, 470 * (1 + .25 * Math.Exp(-blast * 5)), blast + .35);
        else { dc.PushOpacity(state == State.Finale ? 1 - M.Seg(t, .2, .6) : 1); Logo(dc, 86, 38, 116, 9); dc.Pop(); }
        if (blast >= 0 && blast < .7) { dc.PushOpacity((calm ? .3 : .95) * Math.Pow(1 - blast / .7, 2)); dc.DrawRectangle(whiteBrush, null, new Rect(-30, -30, W + 60, H + 60)); dc.Pop(); }
    }

    void Ring(DrawingContext dc, double f, double radius, double width)
    {
        if (f <= 0 || f >= 1) return;
        dc.PushOpacity(1 - f); var r = radius * M.Out(f); dc.DrawEllipse(null, new Pen(pinkBrush, width * (1 - f) + .5), new Point(CX, CY), r, r); dc.Pop();
    }

    static readonly Geometry MokaIcon = Geometry.Parse("F0 M8 28 C7 12 13 6 31 6 C49 6 56 10 56 27 C50 26 45 30 44 38 C37 37 26 37 20 38 C19 31 15 26 8 28 Z M20 20 C17 20 17 29 20 29 C23 29 23 20 20 20 Z M43 20 C40 20 40 29 43 29 C46 29 46 20 43 20 Z M28 27 C26 25 24 27 25 29 C29 34 35 34 38 29 C39 26 37 25 35 27 C34 29 30 29 28 27 Z M3 42 C1 36 3 31 9 31 C15 30 17 36 17 42 C25 40 39 40 47 42 C47 34 51 30 56 31 C62 32 63 36 61 43 L59 51 Q58 55 54 55 L54 58 Q54 61 51 61 L47 61 Q44 61 44 58 L44 56 L20 56 L20 58 Q20 61 17 61 L13 61 Q10 61 10 58 L10 55 Q5 55 4 50 Z");
    static readonly Geometry LoungeLetters = Geometry.Parse("M90 10 C86 23 82 40 81 49 C88 47 95 47 102 49 M127 32 C126 22 107 23 106 40 C105 55 124 54 128 38 C129 34 129 30 126 27 M143 26 C141 34 134 50 146 50 C155 50 159 38 162 26 L157 49 M176 26 L171 49 C174 35 182 24 190 26 C202 28 188 46 194 49 M227 29 C222 20 205 27 205 42 C205 55 222 51 228 33 L229 26 L223 54 C220 68 206 70 200 62 M241 38 C251 39 266 34 262 27 C257 18 239 27 240 42 C240 54 255 51 263 46");
    void Logo(DrawingContext dc, double cx, double cy, double width, double time)
    {
        double rise = M.Out(M.Seg(time,.05,.5)), slide = M.InOut(M.Seg(time,.55,1.3)), k = width / 270;
        if(rise<=0) return;
        dc.PushOpacity(rise);
        dc.PushTransform(new MatrixTransform(k,0,0,k,cx-width/2,cy-37*k+12*(1-rise)));
        dc.PushTransform(new TranslateTransform(103*(1-slide),2));
        dc.DrawGeometry(pinkBrush,null,MokaIcon);
        dc.Pop();
        dc.PushOpacity(slide);
        dc.DrawGeometry(null,new Pen(whiteBrush,9.6){StartLineCap=PenLineCap.Round,EndLineCap=PenLineCap.Round,LineJoin=PenLineJoin.Round},LoungeLetters);
        dc.Pop();dc.Pop();dc.Pop();
    }

#if DEMO
    /// Deroule tout seul et note le temps entre deux images.
    public void Measure(string file)
    {
        mute = true; var gaps = new List<double>(); var previous = 0.0; var started = false;
        CompositionTarget.Rendering += delegate
        {
            var n = clock.Elapsed.TotalSeconds; if (n - previous < .004) return;
            if (previous > 1) gaps.Add((n - previous) * 1000); previous = n;
            if (state == State.Ready && t > .5 && !started) { started = true; OnAction(); }
            if (state == State.Done && t > 1.5 && gaps.Count > 0)
            {
                gaps.Sort();
                File.WriteAllText(file, "images " + gaps.Count + ", mediane " + gaps[gaps.Count / 2].ToString("0.0") + " ms, 99e centile " + gaps[gaps.Count * 99 / 100].ToString("0.0") + " ms, pire " + gaps[gaps.Count - 1].ToString("0.0") + " ms");
                gaps.Clear(); Close();
            }
        };
    }

    /// Fabrique les images une par une, sans ouvrir de fenetre ni lancer d'installation.
    public void Capture(string folder)
    {
        mute = true; Directory.CreateDirectory(folder);
        Content = null; root.Width = W; root.Height = H;
        System.Windows.Documents.TextElement.SetFontFamily(root, FontFamily);
        root.Measure(new Size(W, H)); root.Arrange(new Rect(0, 0, W, H));
        double fake = 0; var frame = 0;
        for (var time = 0.0; time < 15; time += 1 / 60.0)
        {
            if (time >= 4.5 && state == State.Ready) { action.IsEnabled = false; hideText = true; working = true; Go(State.Working); }
            if (state == State.Working) { fake = Math.Min(1, fake + 1 / 60.0 / 5); if (fake >= 1) finished = true; Installer.Step = fake < .12 ? "Préparation des fichiers" : fake < .94 ? "Installation de Lounge" : "Vérification de l’installation"; }
            aimX = Math.Sin(time * .9) * .6; aimY = Math.Cos(time * .7) * .5;
            Advance(1 / 60.0, fake);
            if (frame++ % 45 != 0) continue;
            root.UpdateLayout();
            var image = new RenderTargetBitmap((int)W, (int)H, 96, 96, PixelFormats.Pbgra32); image.Render(root);
            var png = new PngBitmapEncoder(); png.Frames.Add(BitmapFrame.Create(image));
            using (var file = File.Create(Path.Combine(folder, (frame / 45).ToString("0000") + ".png"))) png.Save(file);
        }
    }
#endif
}
