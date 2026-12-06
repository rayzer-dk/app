using System;
using System.Collections.Generic;
using System.Linq;
using System.Windows.Media;
using System.Windows.Shapes;
using System.Windows;

namespace Sonora;
// Lucide 0.456.0, converted from upstream SVG primitives.
internal static partial class Lucide
{
    private static readonly Dictionary<string,string> Paths=GroupA().Concat(GroupB()).Concat(GroupC()).ToDictionary(x=>x.Key,x=>x.Value);
    private static readonly Dictionary<string,Geometry> Cache=new();
    internal static Geometry Data(string name)
    {
        if(Cache.TryGetValue(name,out var cached))return cached;
        var geometry=Geometry.Parse(Paths[name]);geometry.Freeze();Cache[name]=geometry;return geometry;
    }
    internal static Path Icon(string name,Brush stroke,double size=16,bool filled=false)=>new(){Data=Data(name),Stroke=stroke,Fill=filled?stroke:Brushes.Transparent,StrokeThickness=1.7,StrokeLineJoin=PenLineJoin.Round,StrokeStartLineCap=PenLineCap.Round,StrokeEndLineCap=PenLineCap.Round,Stretch=Stretch.Uniform,Width=size,Height=size,VerticalAlignment=VerticalAlignment.Center,HorizontalAlignment=HorizontalAlignment.Center};
    internal static void Verify(){foreach(var name in Paths.Keys)Data(name);}
}
