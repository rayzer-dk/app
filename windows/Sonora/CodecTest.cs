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
        var nativeLog=new System.Collections.Concurrent.ConcurrentQueue<string>();
        var decoderLog=new System.Collections.Concurrent.ConcurrentQueue<string>();
        try{
            Core.Initialize();
            using var providers=new Providers();
            using var engine=new Playback(test:true,replayGain:"none");
            engine.CrossfadeMilliseconds=0;engine.FadeInMilliseconds=0;engine.FadeOutMilliseconds=0;
            var files=Directory.GetFiles(folder).OrderBy(x=>x,StringComparer.OrdinalIgnoreCase).ToArray();
            if(files.Length==0)throw new IOException("No codec fixtures");
            foreach(var file in files){
                nativeLog.Clear();decoderLog.Clear();
                engine.NativeDiagnostic=(module,message)=>{
                    var line=module+": "+message;
                    nativeLog.Enqueue(line);while(nativeLog.Count>120)nativeLog.TryDequeue(out _);
                    if(module.Contains("avcodec",StringComparison.OrdinalIgnoreCase)||module.Contains("avformat",StringComparison.OrdinalIgnoreCase)||message.Contains("decoder",StringComparison.OrdinalIgnoreCase)||message.Contains("timestamp",StringComparison.OrdinalIgnoreCase)||message.Contains("audio output",StringComparison.OrdinalIgnoreCase)||message.Contains("error",StringComparison.OrdinalIgnoreCase)){
                        decoderLog.Enqueue(line);while(decoderLog.Count>120)decoderLog.TryDequeue(out _);
                    }
                };
                try{
                    if(!LocalMusic.Supported(file))throw new IOException("File extension rejected by local import");
                    var track=new Track("codec:"+Path.GetFileName(file),Path.GetFileName(file),"Synthetic fixture","Локальный файл","",LocalFile:file);
                    using var limit=new CancellationTokenSource(TimeSpan.FromSeconds(Path.GetExtension(file).Equals(".ape",StringComparison.OrdinalIgnoreCase)?40:15));
                    engine.Start(track,providers,limit.Token).GetAwaiter().GetResult();
                    var watch=System.Diagnostics.Stopwatch.StartNew();
                    // APE can contain long compressed frames. Give the first
                    // frame time to decode, but require actual clock advancement.
                    var observation=Path.GetExtension(file).Equals(".ape",StringComparison.OrdinalIgnoreCase)?12000:4000;
                    while(engine.Player.Time<400&&watch.ElapsedMilliseconds<observation&&engine.Player.State is not (VLCState.Error or VLCState.Ended))Thread.Sleep(30);
                    if(engine.Player.Time<400||engine.Player.AudioTrackCount<1)throw new IOException($"Native audio did not advance: state={engine.Player.State}, time={engine.Player.Time}, length={engine.Player.Length}, tracks={engine.Player.AudioTrackCount}");
                    lines.Add("PASS "+Path.GetFileName(file)+" (audio track present, clock "+engine.Player.Time+" ms)");
                }catch(Exception e){lines.Add("FAIL "+Path.GetFileName(file)+" "+e.GetType().Name+": "+e.Message);failed=true;foreach(var entry in decoderLog)lines.Add("  DECODER: "+entry);foreach(var entry in nativeLog.TakeLast(60))lines.Add("  VLC TAIL: "+entry);}
                finally{engine.NativeDiagnostic=null;engine.Stop();File.WriteAllLines(report,lines);}
            }
        }catch(Exception e){lines.Add("FAIL codec acceptance "+e.GetType().Name+": "+e.Message);failed=true;}
        File.WriteAllLines(report,lines);return failed?1:0;
    }
}
