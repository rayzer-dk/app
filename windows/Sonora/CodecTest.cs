using System;
using System.IO;
using System.Linq;
using System.Collections.Generic;
using System.Threading;
using LibVLCSharp.Shared;

namespace Sonora;
internal static class CodecTest
{
    internal static int Run(string folder,string report)
    {
        var lines=new List<string>();
        var failed=false;
        try{
            Core.Initialize();
            using var providers=new Providers();
            using var engine=new Playback(test:true,replayGain:"none");
            engine.CrossfadeMilliseconds=0;engine.FadeInMilliseconds=0;engine.FadeOutMilliseconds=0;
            var files=Directory.GetFiles(folder).OrderBy(x=>x,StringComparer.OrdinalIgnoreCase).ToArray();
            if(files.Length==0)throw new IOException("No codec fixtures");
            foreach(var file in files){
                try{
                    if(!LocalMusic.Supported(file))throw new IOException("File extension rejected by local import");
                    var track=new Track("codec:"+Path.GetFileName(file),Path.GetFileName(file),"Synthetic fixture","Локальный файл","",LocalFile:file);
                    using var limit=new CancellationTokenSource(TimeSpan.FromSeconds(15));
                    engine.Start(track,providers,limit.Token).GetAwaiter().GetResult();
                    var watch=System.Diagnostics.Stopwatch.StartNew();
                    while(engine.Player.Time<400&&watch.ElapsedMilliseconds<4000&&engine.Player.State!=VLCState.Error)Thread.Sleep(30);
                    if(engine.Player.Time<400||engine.Player.AudioTrackCount<1)throw new IOException("Native audio did not advance");
                    lines.Add("PASS "+Path.GetFileName(file)+" (audio track present, clock "+engine.Player.Time+" ms)");
                }catch(Exception e){lines.Add("FAIL "+Path.GetFileName(file)+" "+e.GetType().Name+": "+e.Message);failed=true;}
                finally{engine.Stop();File.WriteAllLines(report,lines);}
            }
        }catch(Exception e){lines.Add("FAIL codec acceptance "+e.GetType().Name+": "+e.Message);failed=true;}
        File.WriteAllLines(report,lines);return failed?1:0;
    }
}
