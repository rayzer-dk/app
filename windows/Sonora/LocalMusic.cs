using System;
using System.IO;
using System.Linq;
using System.Collections.Generic;
using System.Threading;

namespace Sonora;
internal static class LocalMusic
{
    private static readonly HashSet<string> Extensions=new(StringComparer.OrdinalIgnoreCase){".mp3",".flac",".ogg",".opus",".wav",".m4a",".aac",".wma",".mp4",".aiff",".aif",".ape",".alac",".wv",".mka",".m4b"};
    internal static bool Supported(string path)=>Extensions.Contains(Path.GetExtension(path));
    internal static List<string> Collect(IEnumerable<string> inputs,CancellationToken ct)
    {
        var result=new List<string>();var seen=new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var directories=new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var options=new EnumerationOptions{RecurseSubdirectories=false,IgnoreInaccessible=true,AttributesToSkip=FileAttributes.ReparsePoint|FileAttributes.System};
        var pending=new Stack<string>(inputs.Reverse());
        while(pending.TryPop(out var raw)&&result.Count<10000&&directories.Count<20000)
        {
            ct.ThrowIfCancellationRequested();
            try{
                if(string.IsNullOrWhiteSpace(raw)||raw.StartsWith(@"\\")||raw.Contains("://"))continue;
                var path=Path.GetFullPath(raw);
                if(File.Exists(path)){if((File.GetAttributes(path)&FileAttributes.ReparsePoint)==0&&Supported(path)&&seen.Add(path))result.Add(path);continue;}
                if(!Directory.Exists(path)||!directories.Add(path)||(File.GetAttributes(path)&FileAttributes.ReparsePoint)!=0)continue;
                foreach(var file in Directory.EnumerateFiles(path,"*",options).Take(20000).OrderBy(x=>x,StringComparer.CurrentCultureIgnoreCase))
                {
                    ct.ThrowIfCancellationRequested();if(result.Count>=10000)break;if(Supported(file)&&seen.Add(file))result.Add(file);
                }
                foreach(var folder in Directory.EnumerateDirectories(path,"*",options).Take(20000).OrderByDescending(x=>x,StringComparer.CurrentCultureIgnoreCase)){if(pending.Count>=20000)break;pending.Push(folder);}
            }catch(Exception e)when(e is IOException or UnauthorizedAccessException or ArgumentException or NotSupportedException){}
        }
        return result;
    }
}
