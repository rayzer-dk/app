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
                }
                catch(Exception e){results.Add(source+" catalog FAIL "+Describe(e));failed=true;File.WriteAllLines(report,results);continue;}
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
                        }
                        catch(Exception e){results.Add(source+" download attempt "+Describe(e));}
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
    private static string Describe(Exception e)=>e is OperationCanceledException?"Истекло время ожидания":e is System.Net.Http.HttpRequestException h?(h.StatusCode is { } code?"HTTP "+(int)code:"Ошибка соединения: "+h.HttpRequestError):e is IOException&&e.Message.Length<200&&!e.Message.Contains("://",StringComparison.Ordinal)&&!e.Message.Contains("?",StringComparison.Ordinal)?e.Message:e.GetType().Name;
}
