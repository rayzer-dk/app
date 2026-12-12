using System;
using System.IO;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using System.Collections.Generic;
using LibVLCSharp.Shared;

namespace Sonora;
internal static class LiveTest
{
    internal static async Task<int> Run(string report)
    {
        Core.Initialize();
        using var providers=new Providers();
        var results=new List<string>();
        var temp=Path.Combine(Path.GetTempPath(),"sonora-live-"+Guid.NewGuid().ToString("N"));
        bool failed=false;
        try
        {
            foreach(var source in Providers.Names)
            {
                List<Track> rows;
                using var catalogLimit=new CancellationTokenSource(TimeSpan.FromSeconds(65));
                try
                {
                    rows=await providers.Catalog(source,"",1,catalogLimit.Token,refresh:true);
                    if(rows.Count==0)throw new IOException("Empty catalog");
                    results.Add(source+" catalog PASS ("+rows.Count+")");
                    results.Add(source+" catalog artwork URLs "+rows.Count(t=>!string.IsNullOrWhiteSpace(t.ArtworkUrl))+"/"+rows.Count);
                }
                catch(Exception e){results.Add(source+" catalog FAIL "+Describe(e));failed=true;File.WriteAllLines(report,results);continue;}
                if(source.StartsWith("Easy Apps",StringComparison.Ordinal)||source=="Audius"){
                    var covers=rows.Where(t=>!string.IsNullOrWhiteSpace(t.ArtworkUrl)).Take(3).ToArray();
                    var loaded=0;
                    using var artworkLimit=new CancellationTokenSource(TimeSpan.FromSeconds(45));
                    foreach(var item in covers){
                        try{if(await Artwork.Get(item.ArtworkUrl,96).WaitAsync(artworkLimit.Token)!=null)loaded++;}
                        catch(OperationCanceledException){break;}
                    }
                    results.Add(source+" catalog artwork decode "+(loaded>0?"PASS":covers.Length>0?"FAIL":"UNVERIFIED")+" ("+loaded+"/"+covers.Length+" sampled; public cover URLs "+rows.Count(t=>!string.IsNullOrWhiteSpace(t.ArtworkUrl))+"/"+rows.Count+")");
                    if((covers.Length>0||source=="Audius")&&loaded==0)failed=true;
                }
                if(source!=Radio.Source){
                    try{
                        using var nextPageLimit=new CancellationTokenSource(TimeSpan.FromSeconds(65));
                        var nextPage=await providers.Catalog(source,"",2,nextPageLimit.Token,refresh:true);
                        var ids=rows.Select(t=>t.Id).ToHashSet();
                        var newCount=nextPage.Count(t=>ids.Add(t.Id));
                        results.Add(source+" pagination "+(newCount>0?"PASS":"UNVERIFIED")+" (page 1: "+rows.Count+", page 2: "+nextPage.Count+", new tracks: "+newCount+")");
                        if(newCount==0&&rows.Count>=50)failed=true;
                    }catch(Exception e){results.Add(source+" pagination FAIL "+Describe(e));failed=true;}
                }
                bool played=false,saved=false;
                foreach(var track in rows.Take(3))
                {
                    if(!played)
                    {
                        try
                        {
                            using var limit=new CancellationTokenSource(TimeSpan.FromSeconds(75));
                            using var engine=new Playback(test:true);
                            await engine.Start(track,providers,limit.Token);
                            var until=DateTime.UtcNow.AddSeconds(12);
                            while(DateTime.UtcNow<until&&!limit.IsCancellationRequested)
                            {
                                if(engine.Player.Time>=1000){played=true;break;}
                                if(engine.Player.State==VLCState.Error)break;
                                await Task.Delay(150,limit.Token);
                            }
                            if(!played)results.Add(source+" playback attempt: no audio clock advance");
                        }
                        catch(Exception e){results.Add(source+" playback attempt "+Describe(e));}
                    }
                    if(!saved&&Providers.SupportsDownload(source))
                    {
                        try
                        {
                            using var limit=new CancellationTokenSource(TimeSpan.FromSeconds(190));
                            var file=await providers.Download(track,temp,new Progress<double>(),limit.Token);
                            if(new FileInfo(file).Length<=0)throw new IOException("Empty file");
                            using var vlc=new LibVLC("--no-video","--aout=dummy");
                            using var player=new MediaPlayer(vlc);
                            using var media=new Media(vlc,new Uri(file));
                            if(!player.Play(media))throw new IOException("Saved file cannot start");
                            var until=DateTime.UtcNow.AddSeconds(10);
                            while(DateTime.UtcNow<until&&!limit.IsCancellationRequested)
                            {
                                if(player.Time>=500){saved=true;break;}
                                if(player.State==VLCState.Error)break;
                                await Task.Delay(150,limit.Token);
                            }
                            if(saved)
                            {
                                try{
                                    using var tags=TagLib.File.Create(file);
                                    var count=tags.Tag.Pictures.Length;
                                    var cover=await Artwork.Local(file,96).ConfigureAwait(false);
                                    if(count>0&&cover!=null)results.Add(source+" embedded artwork PASS ("+count+")");
                                    else if(count>0){results.Add(source+" embedded artwork FAIL (unreadable image)");failed=true;}
                                    else if(Artwork.Allowed(track.ArtworkUrl).Length>0){
                                        var published=await Artwork.ForTag(track.ArtworkUrl,limit.Token).ConfigureAwait(false);
                                        results.Add(source+(published!=null?" embedded artwork FAIL (available cover not stored)":" embedded artwork UNVERIFIED (cover URL unavailable)"));
                                        if(published!=null)failed=true;
                                    }else results.Add(source+" embedded artwork ABSENT (no verified cover in saved file)");
                                    results.Add(source+" metadata "+(!string.IsNullOrWhiteSpace(tags.Tag.Title)&&tags.Tag.Performers.Length>0?"PASS":"FAIL"));
                                    if(string.IsNullOrWhiteSpace(tags.Tag.Title)||tags.Tag.Performers.Length==0)failed=true;
                                }catch(Exception e){results.Add(source+" embedded artwork check FAIL "+Describe(e));failed=true;}
                            }
                        }
                        catch(Exception e){results.Add(source+" download attempt ("+track.Id+") "+Describe(e));}
                    }
                    if(played&&(saved||!Providers.SupportsDownload(source)))break;
                }
                results.Add(source+" playback "+(played?"PASS":"FAIL"));
                if(Providers.SupportsDownload(source))results.Add(source+" authorized download "+(saved?"PASS":"FAIL"));
                if(!Providers.SupportsDownload(source))results.Add(source+" download not offered by source");
                failed|=!played||(Providers.SupportsDownload(source)&&!saved);
                File.WriteAllLines(report,results);
            }
            return failed?1:0;
        }
        finally{if(Directory.Exists(temp))Directory.Delete(temp,true);}
    }
    private static string Describe(Exception e)=>e is ProviderStageTimeout stage?stage.Message:e is OperationCanceledException?"Истекло время ожидания":e is System.Net.Http.HttpRequestException h?(h.StatusCode is { } code?"HTTP "+(int)code:"Ошибка соединения: "+h.HttpRequestError):e is IOException&&e.Message.Length<200&&!e.Message.Contains("://",StringComparison.Ordinal)&&!e.Message.Contains("?",StringComparison.Ordinal)?e.Message:e.GetType().Name;
}
