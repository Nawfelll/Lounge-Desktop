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

internal class Orbit : FrameworkElement {
    readonly BitmapImage moka;
    public double Clock, Progress;
    public bool Working, Goodbye;
    static readonly Color Blush=Color.FromRgb(255,199,223);
    static readonly Color Plum=Color.FromRgb(175,147,224);
    public Orbit(){
        using(var s=Assembly.GetExecutingAssembly().GetManifestResourceStream("moka")){
            moka=new BitmapImage();moka.BeginInit();moka.CacheOption=BitmapCacheOption.OnLoad;
            moka.StreamSource=s;moka.EndInit();moka.Freeze();
        }
    }
    static Brush Fade(Color c,double a) {
        c.A=(byte)(255*Math.Max(0,Math.Min(1,a)));
        return new SolidColorBrush(c);
    }
    static Point Dot(double t,double r,double squish) {
        return new Point(420+r*Math.Cos(t),173+squish*r*Math.Sin(t));
    }
    protected override void OnRender(DrawingContext dc){
        base.OnRender(dc);
        double t=Clock, pi=Math.PI;
        var shade=new RadialGradientBrush();
        shade.GradientStops.Add(new GradientStop(Color.FromRgb(71,43,67),0));
        shade.GradientStops.Add(new GradientStop(Color.FromRgb(34,24,41),.51));
        shade.GradientStops.Add(new GradientStop(Color.FromRgb(15,13,20),1));
        dc.DrawRectangle(new SolidColorBrush(Color.FromRgb(15,13,20)),null,new Rect(0,0,840,560));
        dc.DrawEllipse(shade,null,new Point(420,151),465,233);
        for(int i=1;i<=88;i++){
            double x=(i*307)%835, y=(i*109)%271;
            double f=.5+.5*Math.Sin(t*1.6+i*22),r=i%9==0?1.55:.78;
            if(x<245 && y<55)continue;
            var col=Fade(i%3==0?Plum:Blush,.10+.52*f);
            dc.DrawEllipse(col,null,new Point(x,y+5*f),r,r);
            if(i%14==0){
                dc.DrawLine(new Pen(col,1),new Point(x-4,y+5*f),new Point(x+4,y+5*f));
                dc.DrawLine(new Pen(col,1),new Point(x,y+5*f-5),new Point(x,y+5*f+5));
            }
        }
        var center=new Point(420,173);
        dc.DrawEllipse(null,new Pen(Fade(Blush,.22),1),center,126,126);
        double speed=Working?3.5:1.04;
        for(int b=0;b<2;b++){
            dc.PushTransform(new RotateTransform(b==0?-15:14,420,173));
            double r=b==0?225:189;
            var c=b==0?Blush:Plum;
            dc.DrawEllipse(null,new Pen(Fade(c,.21),.9),center,r,r*.325);
            double a=t*speed*(b==0?1:-.79)+b*2;
            for(int i=0;i<42;i++){
                double p=a-i*.029;
                dc.DrawLine(new Pen(Fade(c,.84-.019*i),2.1),Dot(p,r,.325),Dot(p-.03,r,.325));
            }
            var pt=Dot(a,r,.325);
            dc.DrawEllipse(Fade(c,.18),null,pt,11,11);
            dc.DrawEllipse(Fade(c,1),null,pt,4,4);
            dc.Pop();
        }
        double progress=Goodbye?1:Progress;
        if(Working||Goodbye){
            var arc=new StreamGeometry();
            using(var g=arc.Open()){
                g.BeginFigure(Dot(-pi/2,126,1),false,false);
                g.ArcTo(Dot(-pi/2+2*pi*Math.Min(.99999,Math.Max(.0001,progress)),126,1),
                    new Size(126,126),0,progress>.5,SweepDirection.Clockwise,true,false);
            }
            dc.DrawGeometry(null,new Pen(Fade(Blush,.97),3),arc);
        }
        double k=Goodbye?1.12:1;
        dc.PushTransform(new RotateTransform((Working?4:2)*Math.Sin(t*1.75),420,180));
        dc.DrawImage(moka,new Rect(420-119*k,173-119*k+4*Math.Sin(t*2.7),238*k,238*k));
        dc.Pop();
    }
}

internal partial class Goodbye {
    static Orbit art;
    static TextBlock title,details,path;
    static Button yes,no,close;
    static Window window;
    static Grid root;
    static bool working,finished;
    static double progress;
    static readonly Stopwatch clock=new Stopwatch();
    static readonly Brush pink=new SolidColorBrush(Color.FromRgb(248,207,223));
    static readonly Brush soft=new SolidColorBrush(Color.FromRgb(198,189,205));
    static readonly Brush night=new SolidColorBrush(Color.FromRgb(28,21,30));
    static TextBlock Label(double y,int size,Brush ink,FontWeight weight,string content){
        var b=new TextBlock{Text=content,Foreground=ink,FontSize=size,FontWeight=weight,
            Margin=new Thickness(25,y,25,0),VerticalAlignment=VerticalAlignment.Top,TextAlignment=TextAlignment.Center,
            TextWrapping=TextWrapping.Wrap};
        root.Children.Add(b);return b;
    }
    static Button ActionButton(string text,Brush fg,Brush bg,int width,int left,int top){
        var b=new Button{Content=text,Width=width,Height=46,Foreground=fg,Background=bg,FontSize=16,FontWeight=FontWeights.SemiBold,
            Cursor=Cursors.Hand,HorizontalAlignment=HorizontalAlignment.Left,VerticalAlignment=VerticalAlignment.Top,
            Margin=new Thickness(left,top,0,0)};
        var border=new FrameworkElementFactory(typeof(Border));
        border.SetValue(Border.CornerRadiusProperty,new CornerRadius(16));
        border.SetValue(Border.BackgroundProperty,bg);
        var content=new FrameworkElementFactory(typeof(ContentPresenter));
        content.SetValue(FrameworkElement.HorizontalAlignmentProperty,HorizontalAlignment.Center);
        content.SetValue(FrameworkElement.VerticalAlignmentProperty,VerticalAlignment.Center);
        border.AppendChild(content);b.Template=new ControlTemplate(typeof(Button)){VisualTree=border};
        b.MouseEnter+=delegate{b.Opacity=.82;};
        b.MouseLeave+=delegate{b.Opacity=1;};
        b.GotKeyboardFocus+=delegate{b.Effect=new System.Windows.Media.Effects.DropShadowEffect{BlurRadius=13,ShadowDepth=0,Color=Colors.White,Opacity=.48};};
        b.LostKeyboardFocus+=delegate{b.Effect=null;};
        root.Children.Add(b);
        return b;
    }
}
