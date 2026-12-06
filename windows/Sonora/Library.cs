using System;
using System.IO;
using System.Linq;
using System.Collections.Generic;
using System.Text.Json;

namespace Sonora;
public sealed record Track(string Id,string Title,string Artist,string Source,string Page,string Duration="",string LocalFile="",string ArtworkUrl="",string Album="")
{
    public bool Local => !string.IsNullOrEmpty(LocalFile);
    public string Subtitle => string.Join(" · ", new[]{Artist, Source, Duration}.Where(x=>!string.IsNullOrWhiteSpace(x)));
}
public sealed record EqualizerProfile(float[] Bands,float Preamp);
public sealed class Library
{
    public List<Track> Favorites {get;set;} = new();
    public List<Track> Downloads {get;set;} = new();
    public List<Track> LocalTracks {get;set;} = new();
    public double UiScale {get;set;}=1;
    public bool MiniHideActions {get;set;}=false;
    public List<Track> History {get;set;} = new();
    public Dictionary<string,List<Track>> Playlists {get;set;} = new();
    public int Volume {get;set;} = 75;
    public bool Light {get;set;}
    public bool SystemTheme {get;set;}=true;
    public bool CompactRows {get;set;}
    public List<string> SearchSources {get;set;}=new(){"Z3.FM","Зайцев.NET","UKRtone","Easy Apps RU","Easy Apps UA","Музпортал"};
    public string RadioCountry {get;set;}="";
    public string RadioLanguage {get;set;}="";
    public string RadioGenre {get;set;}="";
    public string ReplayGain {get;set;}="track";
    public string OutputDevice {get;set;}="";
    public Dictionary<string,EqualizerProfile> EqualizerProfiles {get;set;}=new();
    public Track? LastTrack {get;set;}
    public List<Track> LastQueue {get;set;}=new();
    public long LastPosition {get;set;}
    public string StartMode {get;set;}="window";
    public float[] EqualizerBands {get;set;}=new float[10];
    public float EqualizerPreamp {get;set;}
    public bool GlobalHotkeys {get;set;}=true;
    public bool MiniTopmost {get;set;} = true;
    public double? MiniLeft {get;set;}
    public double? MiniTop {get;set;}
    public string DownloadFolder {get;set;} = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.MyMusic),"Sonora");
    public static string DataFolder => Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"Sonora");
    private static string FilePath => Path.Combine(DataFolder,"library.json");
    public static Library Load()
    {
        if(!File.Exists(FilePath)) return new();
        try { return JsonSerializer.Deserialize<Library>(File.ReadAllText(FilePath)) ?? new(); }
        catch(JsonException) { return new(); }
        catch(IOException) { return new(); }
    }
    public void Save()
    {
        Directory.CreateDirectory(DataFolder);
        var tmp=FilePath+".tmp";
        File.WriteAllText(tmp,JsonSerializer.Serialize(this,new JsonSerializerOptions{WriteIndented=true}));
        File.Move(tmp,FilePath,true);
    }
    public bool IsFavorite(Track t)=>Favorites.Any(x=>x.Id==t.Id);
    public void Toggle(Track t)
    {
        if(IsFavorite(t)) Favorites.RemoveAll(x=>x.Id==t.Id); else Favorites.Insert(0,t);
        Save();
    }
    public void Remember(Track t)
    {
        History.RemoveAll(x=>x.Id==t.Id); History.Insert(0,t);
        if(History.Count>200)History.RemoveRange(200,History.Count-200);
        Save();
    }
    public List<Track> AddLocalFiles(IEnumerable<string> paths)
    {
        var existing=LocalTracks.Concat(Downloads).Where(t=>t.Local).GroupBy(t=>t.LocalFile,StringComparer.OrdinalIgnoreCase).ToDictionary(g=>g.Key,g=>g.First(),StringComparer.OrdinalIgnoreCase);
        var selected=new List<Track>();var added=new List<Track>();
        foreach(var path in paths.Distinct(StringComparer.OrdinalIgnoreCase))
        {
            if(!existing.TryGetValue(path,out var track)){track=new Track("local:"+path,Path.GetFileNameWithoutExtension(path),"","Локальный файл","",LocalFile:path);added.Add(track);existing[path]=track;}
            selected.Add(track);
        }
        LocalTracks.InsertRange(0,added);if(added.Count>0)Save();return selected;
    }
    public List<Track> AddLocalBatch(IEnumerable<string> paths)
    {
        var existing=Downloads.Where(t=>t.Local).GroupBy(t=>t.LocalFile,StringComparer.OrdinalIgnoreCase).ToDictionary(g=>g.Key,g=>g.First(),StringComparer.OrdinalIgnoreCase);
        var selected=new List<Track>();var additions=new List<Track>();
        foreach(var path in paths.Distinct(StringComparer.OrdinalIgnoreCase))
        {
            if(!existing.TryGetValue(path,out var track))
            {
                track=new Track("local:"+path,Path.GetFileNameWithoutExtension(path),"","Локальный файл","",LocalFile:path);
                existing[path]=track;additions.Add(track);
            }
            selected.Add(track);
        }
        Downloads.InsertRange(0,additions);return selected;
    }
    public void AddLocal(string path, Track? original=null)
    {
        path=Path.GetFullPath(path);
        if(Downloads.Any(t=>t.LocalFile.Equals(path,StringComparison.OrdinalIgnoreCase)))return;
        Downloads.Insert(0,new Track(original?.Id??"local:"+path, original?.Title??Path.GetFileNameWithoutExtension(path), original?.Artist??"", "Локальный файл", "",original?.Duration??"",path,original?.ArtworkUrl??"",original?.Album??""));
        Save();
    }
}
