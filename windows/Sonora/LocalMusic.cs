using System;
using System.IO;
using System.Linq;
using System.Collections.Generic;
using System.Threading;

namespace Sonora;
internal static class LocalMusic
{
    internal static readonly string[] AudioExtensions={".mp3",".mp2",".mpa",".flac",".ogg",".oga",".opus",".spx",".wav",".wave",".bwf",".rf64",".m4a",".m4b",".m4r",".aac",".adts",".alac",".wma",".asf",".aiff",".aif",".aifc",".ape",".wv",".tta",".tak",".mpc",".mpp",".mp+",".dsf",".dff",".ac3",".eac3",".ec3",".dts",".dtshd",".mka",".mp4",".mov",".amr",".awb",".3ga",".3gp",".3g2",".caf",".au",".snd",".voc",".ra",".rm",".mod",".xm",".s3m",".it",".mtm"};
    private static readonly HashSet<string> Extensions=new(AudioExtensions,StringComparer.OrdinalIgnoreCase);
    internal static string FileFilter=>"Аудиофайлы|"+string.Join(";",AudioExtensions.Select(x=>"*"+x))+"|Все файлы|*.*";
    internal static bool Supported(string path)=>Extensions.Contains(Path.GetExtension(path));
    internal static List<string> Collect(IEnumerable<string> inputs,CancellationToken ct,bool allowNetwork=false)
    {
        var result=new List<string>();var seen=new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var directories=new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        var options=new EnumerationOptions{RecurseSubdirectories=false,IgnoreInaccessible=true,AttributesToSkip=FileAttributes.ReparsePoint|FileAttributes.System};
        var pending=new Stack<string>(inputs.Reverse());
        while(pending.TryPop(out var raw)&&result.Count<10000&&directories.Count<20000)
        {
            ct.ThrowIfCancellationRequested();
            try{
                if(string.IsNullOrWhiteSpace(raw)||(!allowNetwork&&raw.StartsWith(@"\\"))||raw.StartsWith(@"\\?\")||raw.StartsWith(@"\\.\")||raw.Contains("://"))continue;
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
