using System;
using System.IO;
using System.Linq;
using System.Text;
using System.Collections.Generic;

namespace Sonora;
internal static class PlaylistFiles
{
    private static readonly HashSet<string> Extensions=new(StringComparer.OrdinalIgnoreCase){".mp3",".flac",".ogg",".opus",".wav",".m4a",".aac",".wma",".mp4"};
    internal static bool LocalAudio(string path)=>Path.IsPathFullyQualified(path)&&!path.StartsWith(@"\\",StringComparison.Ordinal)&&!path.StartsWith("//",StringComparison.Ordinal)&&Extensions.Contains(Path.GetExtension(path));
    internal static List<Track> Import(string path)
    {
        if(new FileInfo(path).Length>4_000_000)throw new IOException("Слишком большой плейлист");
        var folder=Path.GetDirectoryName(Path.GetFullPath(path))!;
        var rows=new List<Track>();var seen=new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        foreach(var raw in File.ReadLines(path,Encoding.UTF8))
        {
            var line=raw.Trim();if(line.Length==0||line.StartsWith('#')||line.Length>4096)continue;
            if(line.StartsWith(@"\\",StringComparison.Ordinal)||line.StartsWith("//",StringComparison.Ordinal)||line.Contains("://"))continue;
            string file;try{file=Path.GetFullPath(line,folder);}catch(ArgumentException){continue;}
            if(!LocalAudio(file)||!File.Exists(file)||!seen.Add(file))continue;
            rows.Add(new Track("local:"+file,Path.GetFileNameWithoutExtension(file),"","Локальный файл","",LocalFile:file));
            if(rows.Count>=10000)break;
        }
        return rows;
    }
    internal static int Export(string path,IEnumerable<Track> tracks,IEnumerable<Track> downloads)
    {
        var local=downloads.Where(t=>t.Local).GroupBy(t=>t.Id).ToDictionary(g=>g.Key,g=>g.First());
        var lines=new List<string>{"#EXTM3U"};var count=0;
        foreach(var original in tracks)
        {
            var track=original.Local?original:local.GetValueOrDefault(original.Id);
            if(track==null||!LocalAudio(track.LocalFile)||!File.Exists(track.LocalFile)||track.LocalFile.Contains('\r')||track.LocalFile.Contains('\n'))continue;
            lines.Add("#EXTINF:-1,"+(track.Artist+" - "+track.Title).Replace('\r',' ').Replace('\n',' '));
            lines.Add(track.LocalFile);count++;
        }
        File.WriteAllLines(path,lines,new UTF8Encoding(false));return count;
    }
}
