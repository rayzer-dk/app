using System;
using System.IO;
using System.Linq;
using System.Collections.Generic;
using System.Text.Json;
using System.Threading.Tasks;

namespace Sonora;
public sealed record Track(string Id,string Title,string Artist,string Source,string Page,string Duration="",string LocalFile="",string ArtworkUrl="",string Album="")
{
    public bool Local => !string.IsNullOrEmpty(LocalFile);
    public string Subtitle => string.Join(" · ", new[]{Artist, Source, Duration}.Where(x=>!string.IsNullOrWhiteSpace(x)));
}
public sealed record QueueCatalogResume(string Source,string Query,string[] Sources,int Page,bool Ended);
public sealed record EqualizerProfile(float[] Bands,float Preamp);
public sealed class Library
{
    public List<Track> Favorites {get;set;} = new();
    public List<Track> Downloads {get;set;} = new();
    public List<Track> LocalTracks {get;set;} = new();
    public List<Track> History {get;set;} = new();
    public Dictionary<string,List<Track>> Playlists {get;set;} = new();
    public int Volume {get;set;} = 75;
    public int ParallelDownloads {get;set;}=2;
    public int CrossfadeMs {get;set;}=0;
    public int FadeInMs {get;set;}=0;
    public bool SeamlessLocal {get;set;}=true;
    public bool SkipDigitalSilence {get;set;}
    public int FadeOutMs {get;set;}=0;
    public int LoudnessRevision {get;set;}
    public bool MainSpectrum {get;set;}=true;
    public bool MiniSpectrum {get;set;}=true;
    public bool AlwaysShowTrackPreview {get;set;}
    public bool Light {get;set;}
    public bool SystemTheme {get;set;}=true;
    public bool CompactRows {get;set;}=true;
    public int UiScale {get;set;}=100;
    public bool HideMiniActions {get;set;}=true;
    public List<string> SearchSources {get;set;}=new(){"Z3.FM","Зайцев.NET","UKRtone","Easy Apps RU","Easy Apps UA","Музпортал"};
    public string RadioCountry {get;set;}="";
    public string RadioLanguage {get;set;}="";
    public string RadioGenre {get;set;}="";
    public string ReplayGain {get;set;}="track";
    public int BassBoostDb {get;set;}
    public bool ProtectAudioPeaks {get;set;}=true;
    public string NetworkFolder {get;set;}="";
    public string WebDavUrl {get;set;}="";
    public string WebDavUser {get;set;}="";
    public List<Track> WebDavTracks {get;set;}=new();
    public string OutputDevice {get;set;}="";
    public string AudioBackend {get;set;}="native";
    public string AsioDriver {get;set;}="";
    public bool PcmLimiter {get;set;}=true;
    public bool AutoHeadphones {get;set;}=true;
    public bool ResumeAfterDeviceLoss {get;set;}=true;
    public Dictionary<string,EqualizerProfile> EqualizerProfiles {get;set;}=new();
    public Track? LastTrack {get;set;}
    public List<Track> LastQueue {get;set;}=new();
    public int? RemovedCurrentQueueIndex {get;set;}
    public QueueCatalogResume? LastQueueCatalog {get;set;}
    public long LastPosition {get;set;}
    public string StartMode {get;set;}="window";
    public bool ResumeOnStartup {get;set;}
    public bool EqualizerEnabled {get;set;}=true;
    public float[] EqualizerBands {get;set;}=new float[10];
    public float EqualizerPreamp {get;set;}
    public bool GlobalHotkeys {get;set;}=true;
    public bool MiniTopmost {get;set;} = false;
    public bool MiniPositionLocked {get;set;}
    public int MiniLayoutRevision {get;set;}
    public bool MainTopmost {get;set;}=false;
    public double? MainWidth {get;set;}
    public double? MainHeight {get;set;}
    public int? MainScreenX {get;set;}
    public int? MainScreenY {get;set;}
    public double? MiniLeft {get;set;}
    public double? MiniTop {get;set;}
    public string DownloadFolder {get;set;} = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.MyMusic),"Sonora");
    public static string DataFolder => Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"Sonora");
    private static string FilePath => Path.Combine(DataFolder,"library.json");
    public static Library Load()
    {
        if(!File.Exists(FilePath)) return new Library{LoudnessRevision=1};
        try { var result=JsonSerializer.Deserialize<Library>(File.ReadAllText(FilePath)) ?? new();
            // Old releases enabled topmost implicitly; turn it off once on upgrade.
            if(result.MiniLayoutRevision<1){result.MiniTopmost=false;result.MainTopmost=false;result.MiniLayoutRevision=1;}
            result.MigrateLoudness();if(result.StartMode!="tray")result.StartMode="window";return result; }
        catch(JsonException) { return new(); }
        catch(IOException) { return new(); }
    }
    internal void MigrateLoudness()
    {
        if(LoudnessRevision>=1)return;
        // Only migrate the old unmodified factory combination. Keep any
        // independently customized fade/crossfade preferences.
        if(CrossfadeMs==1800&&FadeInMs==350&&FadeOutMs==500)
            CrossfadeMs=FadeInMs=FadeOutMs=0;
        LoudnessRevision=1;
    }
    private readonly object saveGate=new();
    private Task saveTail=Task.CompletedTask;
    public Task SaveAsync()
    {
        // Track records are immutable. Copy collection references/content on
        // the owner thread, then serialize and write on the background worker.
        var snapshot=(Library)MemberwiseClone();
        snapshot.Favorites=Favorites.ToList();snapshot.Downloads=Downloads.ToList();
        snapshot.LocalTracks=LocalTracks.ToList();snapshot.History=History.ToList();snapshot.WebDavTracks=WebDavTracks.ToList();
        snapshot.LastQueue=LastQueue.ToList();snapshot.SearchSources=SearchSources.ToList();
        snapshot.Playlists=Playlists.ToDictionary(x=>x.Key,x=>x.Value.ToList(),Playlists.Comparer);
        snapshot.EqualizerBands=EqualizerBands.ToArray();
        snapshot.EqualizerProfiles=EqualizerProfiles.ToDictionary(x=>x.Key,x=>new EqualizerProfile(x.Value.Bands.ToArray(),x.Value.Preamp),EqualizerProfiles.Comparer);
        lock(saveGate)
        {
            var previous=saveTail;
            return saveTail=Task.Run(async ()=>{
                try{await previous.ConfigureAwait(false);}catch(IOException){}catch(UnauthorizedAccessException){}
                Directory.CreateDirectory(DataFolder);
                var tmp=FilePath+".tmp";
                using(var stream=new FileStream(tmp,FileMode.Create,FileAccess.Write,FileShare.None,65536,FileOptions.Asynchronous))
                    await JsonSerializer.SerializeAsync(stream,snapshot).ConfigureAwait(false);
                File.Move(tmp,FilePath,true);
            });
        }
    }
    public void Save()=>SaveAsync().GetAwaiter().GetResult();
    public bool IsFavorite(Track t)=>Favorites.Any(x=>x.Id==t.Id);
    public void Toggle(Track t,bool save=true)
    {
        if(IsFavorite(t)) Favorites.RemoveAll(x=>x.Id==t.Id); else Favorites.Insert(0,t);
        if(save)Save();
    }
    public void Remember(Track t,bool save=true)
    {
        History.RemoveAll(x=>x.Id==t.Id); History.Insert(0,t);
        if(History.Count>200)History.RemoveRange(200,History.Count-200);
        if(save)Save();
    }
    public List<Track> AddLocalBatch(IEnumerable<string> paths)
    {
        var existing=LocalTracks.Concat(Downloads).Where(t=>t.Local).GroupBy(t=>t.LocalFile,StringComparer.OrdinalIgnoreCase).ToDictionary(g=>g.Key,g=>g.First(),StringComparer.OrdinalIgnoreCase);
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
        LocalTracks.InsertRange(0,additions);return selected;
    }
    public void AddLocal(string path, Track? original=null,bool save=true)
    {
        path=Path.GetFullPath(path);
        if(Downloads.Any(t=>t.LocalFile.Equals(path,StringComparison.OrdinalIgnoreCase)))return;
        Downloads.Insert(0,new Track(original?.Id??"local:"+path, original?.Title??Path.GetFileNameWithoutExtension(path), original?.Artist??"", "Локальный файл", "",original?.Duration??"",path,original?.ArtworkUrl??"",original?.Album??""));
        if(save)Save();
    }
}
