using System;
using System.Collections.Generic;
using System.Windows;
using System.Windows.Documents;
using System.Windows.Media;

namespace Sonora;
// Original Lucide 0.456.0 SVG geometry, converted to WPF drawing paths.
// See THIRD-PARTY-LUCIDE.txt.
public sealed class LucideGlyph : FrameworkElement
{
    private static readonly Dictionary<string,string[]> Paths=new()
    {
        ["music"]=new[]{@"M9 18V5l12-2v13",@"M3 18A3 3 0 1 0 9 18A3 3 0 1 0 3 18Z",@"M15 16A3 3 0 1 0 21 16A3 3 0 1 0 15 16Z"},
        ["radio"]=new[]{@"M4.9 19.1C1 15.2 1 8.8 4.9 4.9",@"M7.8 16.2c-2.3-2.3-2.3-6.1 0-8.5",@"M10 12A2 2 0 1 0 14 12A2 2 0 1 0 10 12Z",@"M16.2 7.8c2.3 2.3 2.3 6.1 0 8.5",@"M19.1 4.9C23 8.8 23 15.1 19.1 19"},
        ["heart"]=new[]{@"M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z"},
        ["grip-vertical"]=new[]{@"M8 12 A1 1 0 1 0 10 12 A1 1 0 1 0 8 12Z",@"M8 5 A1 1 0 1 0 10 5 A1 1 0 1 0 8 5Z",@"M8 19 A1 1 0 1 0 10 19 A1 1 0 1 0 8 19Z",@"M14 12 A1 1 0 1 0 16 12 A1 1 0 1 0 14 12Z",@"M14 5 A1 1 0 1 0 16 5 A1 1 0 1 0 14 5Z",@"M14 19 A1 1 0 1 0 16 19 A1 1 0 1 0 14 19Z"},
        ["download"]=new[]{@"M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4",@"M7 10 L12 15 L17 10",@"M12 15 L12 3"},
        ["clock"]=new[]{@"M2 12A10 10 0 1 0 22 12A10 10 0 1 0 2 12Z",@"M12 6 L12 12 L16 14"},
        ["list-music"]=new[]{@"M21 15V6",@"M18.5 18a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5Z",@"M12 12H3",@"M16 6H3",@"M12 18H3"},
        ["list"]=new[]{@"M3 12h.01",@"M3 18h.01",@"M3 6h.01",@"M8 12h13",@"M8 18h13",@"M8 6h13"},
        ["plus"]=new[]{@"M5 12h14",@"M12 5v14"},
        ["folder-open"]=new[]{@"m6 14 1.5-2.9A2 2 0 0 1 9.24 10H20a2 2 0 0 1 1.94 2.5l-1.54 6a2 2 0 0 1-1.95 1.5H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h3.9a2 2 0 0 1 1.69.9l.81 1.2a2 2 0 0 0 1.67.9H18a2 2 0 0 1 2 2v2"},
        ["settings"]=new[]{@"M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.25a2 2 0 0 1-2 0l-.15-.08a2 2 0 0 0-2.73.73l-.22.38a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74l-.15.09a2 2 0 0 0-.73 2.73l.22.38a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.25a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.22-.39a2 2 0 0 0-.73-2.73l-.15-.08a2 2 0 0 1-1-1.74v-.5a2 2 0 0 1 1-1.74l.15-.09a2 2 0 0 0 .73-2.73l-.22-.38a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.25a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2z",@"M9 12A3 3 0 1 0 15 12A3 3 0 1 0 9 12Z"},
        ["sliders-horizontal"]=new[]{@"M21 4H14 M10 4H3 M21 12H12 M8 12H3 M21 20H16 M12 20H3 M14 2V6 M8 10V14 M16 18V22"},
        ["keyboard"]=new[]{@"M10 8h.01 M12 12h.01 M14 8h.01 M16 12h.01 M18 8h.01 M6 8h.01 M7 16h10 M8 12h.01",@"M4 4H20A2 2 0 0 1 22 6V18A2 2 0 0 1 20 20H4A2 2 0 0 1 2 18V6A2 2 0 0 1 4 4Z"},
        ["pin"]=new[]{@"M16 9V4l1-1H7l1 1v5l-3 3v2h14v-2z",@"M12 14v7"},
        ["panel-top"]=new[]{@"M5 3H19A2 2 0 0 1 21 5V19A2 2 0 0 1 19 21H5A2 2 0 0 1 3 19V5A2 2 0 0 1 5 3Z",@"M3 9h18"},
        ["log-out"]=new[]{@"M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4",@"M16 17L21 12L16 7",@"M21 12H9"},
        ["play"]=new[]{@"M6 3L20 12L6 21L6 3Z"},
        ["pause"]=new[]{@"M15 4H17Q18 4 18 5V19Q18 20 17 20H15Q14 20 14 19V5Q14 4 15 4Z",@"M7 4H9Q10 4 10 5V19Q10 20 9 20H7Q6 20 6 19V5Q6 4 7 4Z"},
        ["skip-back"]=new[]{@"M19 20L9 12L19 4Z",@"M5 19V5"},
        ["skip-forward"]=new[]{@"M5 4L15 12L5 20Z",@"M19 5V19"},
        ["repeat"]=new[]{@"m17 2 4 4-4 4",@"M3 11v-1a4 4 0 0 1 4-4h14",@"m7 22-4-4 4-4",@"M21 13v1a4 4 0 0 1-4 4H3"},
        ["shuffle"]=new[]{@"M2 18h1.4c1.3 0 2.5-.6 3.3-1.7l6.1-8.6c.7-1.1 2-1.7 3.3-1.7H22",@"m18 2 4 4-4 4",@"M2 6h1.9c1.5 0 2.9.9 3.6 2.2",@"M22 18h-5.9c-1.3 0-2.6-.7-3.3-1.8l-.5-.8",@"m18 14 4 4-4 4"},
        ["arrow-up-right"]=new[]{@"M7 7h10v10",@"M7 17 17 7"},
        ["minus"]=new[]{@"M5 12h14"},
        ["x"]=new[]{@"M18 6 6 18",@"m6 6 12 12"},
        ["volume-2"]=new[]{@"M11 4.702a.705.705 0 0 0-1.203-.498L6.413 7.587A1.4 1.4 0 0 1 5.416 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.416a1.4 1.4 0 0 1 .997.413l3.383 3.384A.705.705 0 0 0 11 19.298z",@"M16 9a5 5 0 0 1 0 6",@"M19.364 18.364a9 9 0 0 0 0-12.728"},
        ["search"]=new[]{@"M3 11A8 8 0 1 0 19 11A8 8 0 1 0 3 11Z",@"m21 21-4.3-4.3"},
        ["filter"]=new[]{@"M22 3L2 3L10 12.46L10 19L14 21L14 12.46Z"},
        ["refresh-cw"]=new[]{@"M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8",@"M21 3v5h-5",@"M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16",@"M8 16H3v5"},
        ["file-plus"]=new[]{@"M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z",@"M14 2v4a2 2 0 0 0 2 2h4",@"M9 15h6",@"M12 18v-6"},
        ["file-down"]=new[]{@"M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z",@"M14 2v4a2 2 0 0 0 2 2h4",@"M12 18v-6",@"m9 15 3 3 3-3"},
        ["file-up"]=new[]{@"M15 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7Z",@"M14 2v4a2 2 0 0 0 2 2h4",@"M12 12v6",@"m15 15-3-3-3 3"},
        ["check"]=new[]{@"M20 6 9 17l-5-5"},
        ["trash-2"]=new[]{@"M3 6h18",@"M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6",@"M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2",@"M10 11v6 M14 11v6"},
    };
    private static readonly Dictionary<string,Geometry[]> Cache=new();
    public static readonly DependencyProperty IconProperty=DependencyProperty.Register(nameof(Icon),typeof(string),typeof(LucideGlyph),new FrameworkPropertyMetadata("music",FrameworkPropertyMetadataOptions.AffectsRender));
    public static readonly DependencyProperty FilledProperty=DependencyProperty.Register(nameof(Filled),typeof(bool),typeof(LucideGlyph),new FrameworkPropertyMetadata(false,FrameworkPropertyMetadataOptions.AffectsRender));
    public static readonly DependencyProperty ForegroundProperty=TextElement.ForegroundProperty.AddOwner(typeof(LucideGlyph),new FrameworkPropertyMetadata(Brushes.Black,FrameworkPropertyMetadataOptions.Inherits|FrameworkPropertyMetadataOptions.AffectsRender));
    public string Icon {get=>(string)GetValue(IconProperty);set=>SetValue(IconProperty,value);}
    public bool Filled {get=>(bool)GetValue(FilledProperty);set=>SetValue(FilledProperty,value);}
    public Brush Foreground {get=>(Brush)GetValue(ForegroundProperty);set=>SetValue(ForegroundProperty,value);}
    private static Geometry[] Geometries(string name)
    {
        if(!Cache.TryGetValue(name,out var gs))
        {
            gs=Array.ConvertAll(Paths.GetValueOrDefault(name)??Paths["music"],Geometry.Parse);
            foreach(var g in gs)g.Freeze();Cache[name]=gs;
        }
        return gs;
    }
    internal static void ValidateAll(){foreach(var name in Paths.Keys)Geometries(name);}
    protected override void OnRender(DrawingContext dc)
    {
        base.OnRender(dc);var size=Math.Min(ActualWidth,ActualHeight);if(size<=0)return;
        var pen=new Pen(Foreground,2){StartLineCap=PenLineCap.Round,EndLineCap=PenLineCap.Round,LineJoin=PenLineJoin.Round};
        dc.PushTransform(new TranslateTransform((ActualWidth-size)/2,(ActualHeight-size)/2));
        dc.PushTransform(new ScaleTransform(size/24,size/24));
        foreach(var g in Geometries(Icon))dc.DrawGeometry(Filled?Foreground:null,pen,g);
        dc.Pop();dc.Pop();
    }
}
