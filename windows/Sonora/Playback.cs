using System;
using System.IO;
using System.Collections.Generic;
using System.Linq;
using System.Net.Http;
using System.Threading;
using System.Threading.Tasks;
using System.Diagnostics;
using LibVLCSharp.Shared;

namespace Sonora;
public sealed class Playback : IDisposable
{
    private readonly LibVLC vlc;
    private readonly object mixLock=new();
    private readonly Slot first;
    private Slot? second;
    private volatile Slot selected;
    private int volume=75;
    private readonly bool measuredLoudness;
    private readonly string backend,asioDriver;
    private readonly bool pcmLimiter;
    internal bool ProfessionalOutput=>backend!="native";
    internal string? OutputFailure=>selected.Sink?.Failure;
    private float[] bands=new float[10];
    private float preamp;
    private bool equalizerEnabled=true;
    private int bassBoostDb;
    private bool protectAudioPeaks=true;
    private Track? selectedTrack;
    private string device="";
    internal int CrossfadeMilliseconds {get;set;}=0;
    internal int FadeInMilliseconds {get;set;}=0;
    internal int FadeOutMilliseconds {get;set;}=0;
    private volatile bool overlapping;
    private Slot? prepared;
    private Track? preparedTrack;
    internal bool Overlapping=>overlapping;
    internal bool SkipDigitalSilence {get;set;}
    internal long SilenceEndMs=>selected.Silence.EndMs;
    public MediaPlayer Player=>selected.Player;
    internal bool ReadFailed=>selected.Input?.ReadFailed==true;
    internal event Action? EndReached,EncounteredError,Playing,Paused,Stopped;
    internal event Action<long>? TimeChanged;
    internal Action<string,string>? NativeDiagnostic;
    private sealed class Slot : IDisposable
    {
        internal readonly MediaPlayer Player;
        internal readonly ProfessionalAudio? Sink;
        internal Media? Media;
        internal StreamMediaInput? StreamInput;
        internal RangeMediaStream? Input;
        internal HttpResponseMessage? Response;
        internal CancellationTokenSource? Active;
        internal double Gain=1;
        internal SilenceBounds Silence;
        internal double CorrectionDb,SamplePeak;
        internal int LastRequestedVolume=-1;
        internal Slot(LibVLC vlc,string backend,string driver,bool limiter){Player=new MediaPlayer(vlc);if(backend!="native")Sink=new ProfessionalAudio(Player,backend,driver,limiter); }
        internal void Stop()
        {
            Active?.Cancel();Response?.Dispose();Sink?.Abort();
            if(Media!=null)Player.Stop();Sink?.Close();
            Media?.Dispose();Media=null;StreamInput?.Dispose();StreamInput=null;Input?.Dispose();Input=null;
            Response=null;Active?.Dispose();Active=null;LastRequestedVolume=-1;Silence=default;CorrectionDb=0;SamplePeak=0;
        }
        public void Dispose(){Stop();Player.Dispose();Sink?.Dispose();}
    }
    internal static string[] LoudnessOptions(string replayGain)
    {
        var automatic=replayGain=="auto";
        var mode=replayGain is "album" or "none"?replayGain:automatic||replayGain=="lufs"?"none":"track";
        // ReplayGain is a constant gain from the recording's tags. Do not
        // inherit VLC's global compressor, normvol or other dynamic effects.
        // Untagged tracks use unity gain, not a guessed correction.
        return new[]{"--ignore-config",automatic?"--audio-filter=normvol":"--audio-filter=","--audio-replay-gain-mode="+mode,
            "--audio-replay-gain-preamp=0","--audio-replay-gain-default=0","--audio-replay-gain-peak-protection"};
    }
    public Playback(bool test=false,string replayGain="track",string outputBackend="native",string driver="",bool limiter=true)
    {
        measuredLoudness=replayGain=="lufs";backend=!test&&outputBackend is "shared" or "exclusive" or "asio"?outputBackend:"native";asioDriver=driver;pcmLimiter=limiter;
        var options=new List<string>{"--no-video","--network-caching=2500"};
        options.AddRange(LoudnessOptions(replayGain));
        // Decode to PCM for ordinary desktop playback; do not negotiate encoded passthrough.
        options.Add("--no-spdif");
        if(test)options.Add("--aout=dummy");
        vlc=new LibVLC(options.ToArray());
        if(test)vlc.Log+=(_,e)=>NativeDiagnostic?.Invoke(e.Module??"vlc",e.Message??"");
        first=new Slot(vlc,backend,asioDriver,pcmLimiter);selected=first;Bind(first);
    }
    private void Bind(Slot slot)
    {
        slot.Player.EndReached+=(_,_)=>{if(selected==slot)EndReached?.Invoke();};
        slot.Player.EncounteredError+=(_,_)=>{if(selected==slot)EncounteredError?.Invoke();};
        slot.Player.Playing+=(_,_)=>{if(selected==slot)Playing?.Invoke();};
        slot.Player.Paused+=(_,_)=>{if(selected==slot)Paused?.Invoke();};
        slot.Player.Stopped+=(_,_)=>{if(selected==slot)Stopped?.Invoke();};
        slot.Player.TimeChanged+=(_,e)=>{if(selected==slot)TimeChanged?.Invoke(e.Time);};
    }
    private Slot Other(Slot old)
    {
        lock(mixLock)
        {
            if(second==null){second=new Slot(vlc,backend,asioDriver,pcmLimiter);Bind(second);ApplyEq(second);if(device.Length>0)second.Player.SetOutputDevice(device);}
            return old==first?second:first;
        }
    }
    internal static int OutputVolume(int master,double envelope)=>(int)Math.Round(Math.Clamp(master,0,100)*Math.Clamp(envelope,0,1));
    private void ApplyGain(Slot slot,bool force=false){var target=OutputVolume(volume,slot.Gain);if(force||slot.LastRequestedVolume!=target){if(slot.Sink!=null)slot.Sink.SetGain(target);else slot.Player.Volume=target;slot.LastRequestedVolume=target;}}
    internal double CurrentEnvelope{get{lock(mixLock)return selected.Gain;}}
    internal int CurrentRequestedVolume{get{lock(mixLock)return selected.LastRequestedVolume;}}
    public void SetVolume(int value)
    {
        lock(mixLock){var target=Math.Clamp(value,0,100);if(volume==target)return;volume=target;ApplyGain(first);if(second!=null)ApplyGain(second);}
    }
    private void Gains(Slot incoming,double gain,Slot? outgoing=null,double oldGain=0)
    {
        lock(mixLock){incoming.Gain=gain;ApplyGain(incoming);if(outgoing!=null){outgoing.Gain=oldGain;ApplyGain(outgoing);}}
    }
    public (string Id,string Name)[] Devices()=>Player.AudioOutputDeviceEnum.Where(d=>!string.IsNullOrEmpty(d.DeviceIdentifier)).Select(d=>(d.DeviceIdentifier,d.Description??d.DeviceIdentifier)).ToArray();
    public void SetDevice(string id){lock(mixLock){device=id;if(!ProfessionalOutput){first.Player.SetOutputDevice(id);if(second!=null)second.Player.SetOutputDevice(id);}}}
    internal static (float[] Bands,float Preamp) EffectiveEq(float[] values,float level,bool enabled,int bass,bool protect)
    {
        var result=Enumerable.Range(0,10).Select(i=>enabled&&i<values.Length&&float.IsFinite(values[i])?Math.Clamp(values[i],-20,20):0f).ToArray();
        var boost=Math.Clamp(bass,0,9);
        result[0]=Math.Clamp(result[0]+boost,-20,20);result[1]=Math.Clamp(result[1]+boost*.6f,-20,20);result[2]=Math.Clamp(result[2]+boost*.2f,-20,20);
        var gain=enabled&&float.IsFinite(level)?Math.Clamp(level,-20,20):0;
        // Conservative digital headroom, not a measured true-peak brickwall limiter.
        if(protect&&result.Any(x=>x>0))gain=Math.Min(gain,-Math.Min(20,result.Where(x=>x>0).Sum()+1));
        else if(protect)gain=Math.Min(gain,0);
        return(result,gain);
    }
    public bool SetSoundEnhancements(int bass,bool protect)
    {
        lock(mixLock){bassBoostDb=Math.Clamp(bass,0,9);protectAudioPeaks=protect;var ok=ApplyEq(first);if(second!=null)ok=ApplyEq(second)&&ok;return ok;}
    }
    private bool ApplyEq(Slot slot)
    {
        if(!equalizerEnabled&&bassBoostDb==0&&slot.CorrectionDb==0)return slot.Player.UnsetEqualizer();
        var settings=EffectiveEq(bands,preamp,equalizerEnabled,bassBoostDb,protectAudioPeaks);
        using var equalizer=new Equalizer();
        var adjusted=settings.Preamp+slot.CorrectionDb;
        if(protectAudioPeaks&&slot.SamplePeak>0){
            var eqBoost=settings.Bands.Where(x=>x>0).Sum();
            adjusted=(float)Math.Min(adjusted,-1-20*Math.Log10(slot.SamplePeak)-eqBoost);
        }
        equalizer.SetPreamp((float)Math.Clamp(adjusted,-20,20));
        for(uint i=0;i<equalizer.BandCount&&i<settings.Bands.Length;i++)equalizer.SetAmp(settings.Bands[i],i);
        return slot.Player.SetEqualizer(equalizer);
    }
    public bool ApplyEqualizer(float[] values,float level,bool enabled=true)
    {
        lock(mixLock){bands=values.ToArray();preamp=level;equalizerEnabled=enabled;var ok=ApplyEq(first);if(second!=null)ok=ApplyEq(second)&&ok;return ok;}
    }
    internal static string? LocalDemux(string path)=>Path.GetExtension(path).ToLowerInvariant() switch
    {
        ".ape" or ".ac3" or ".eac3" or ".ec3" => "avformat",
        _=>null
    };
    private async Task Open(Slot slot,Track track,Providers providers,CancellationToken ct)
    {
        var demux=track.Local?LocalDemux(track.LocalFile):null;
        try{await OpenCore(slot,track,providers,ct,demux).ConfigureAwait(false);}
        catch(Exception e)when(demux!=null&&!ct.IsCancellationRequested&&e is not ProfessionalAudioException&&(e is IOException or TimeoutException)){
            // Some files carry an unexpected container despite their suffix.
            // Allow one ordinary native detection attempt, local files only.
            Debug.WriteLine("Explicit local demux failed: "+demux+" · "+e.Message);
            slot.Stop();
            lock(mixLock)ApplyGain(slot,force:true);
            await OpenCore(slot,track,providers,ct,null).ConfigureAwait(false);
        }
    }
    private async Task OpenCore(Slot slot,Track track,Providers providers,CancellationToken ct,string? demux)
    {
        // The lifetime of an already audible stream is separate from the
        // next command's cancellation. This allows it to finish its fade.
        slot.Active=new CancellationTokenSource();var token=slot.Active.Token;
        using var cancel=ct.Register(()=>slot.Active?.Cancel());
        ct.ThrowIfCancellationRequested();
        if(track.Local)
        {
            if(!File.Exists(track.LocalFile))throw new IOException("Файл удалён или перемещён");
            var measurement=measuredLoudness||SkipDigitalSilence?LocalAudioAnalysis.Analyze(track.LocalFile,ct):null;
            if(measuredLoudness&&measurement is { } level){slot.CorrectionDb=level.CorrectionDb();slot.SamplePeak=level.SamplePeak;}
            if(SkipDigitalSilence)slot.Silence=measurement?.Silence??WaveSilence.Analyze(track.LocalFile,ct);
            slot.Media=new Media(vlc,new Uri(Path.GetFullPath(track.LocalFile)));
            if(demux!=null)slot.Media.AddOption(":demux="+demux);
        }
        else
        {
            slot.Response=await providers.OpenAudio(track,token).ConfigureAwait(false);
            token.ThrowIfCancellationRequested();
            slot.Input=await RangeMediaStream.Create(slot.Response,(offset,c)=>providers.OpenAudio(track,c,offset),token,track.Source!=Radio.Source).ConfigureAwait(false);
            slot.Response=null;
            slot.StreamInput=new StreamMediaInput(slot.Input);
            slot.Media=track.Source==WebDavClient.Source?new Media(vlc,slot.StreamInput,":network-caching=2500",":file-caching=2500"):new Media(vlc,slot.StreamInput,":demux=mpga",":network-caching=2500",":live-caching=2500",":file-caching=2500");
        }
        ct.ThrowIfCancellationRequested();
        lock(mixLock)ApplyEq(slot);
        if(slot.Sink!=null){slot.Sink.Open(device,measuredLoudness&&!track.Local&&track.Source!=Radio.Source);lock(mixLock)ApplyGain(slot,force:true);}
        if(!slot.Player.Play(slot.Media))throw new IOException("Не удалось запустить аудиодвижок");
        var verifyProgress=track.Local&&Path.GetExtension(track.LocalFile).Equals(".ape",StringComparison.OrdinalIgnoreCase);
        var wait=Stopwatch.StartNew();
        while(wait.ElapsedMilliseconds<18000)
        {
            ct.ThrowIfCancellationRequested();
            if(slot.Sink?.Failure is string sinkError)throw new ProfessionalAudioException(sinkError);
            var state=slot.Player.State;
            if(state==VLCState.Playing&&slot.Player.Time>=(verifyProgress?100:0)){
                lock(mixLock)ApplyGain(slot,force:true);return;
            }
            if(state is VLCState.Error or VLCState.Ended)throw new IOException("Аудиопоток недоступен");
            await Task.Delay(35,ct).ConfigureAwait(false);
        }
        throw new TimeoutException(verifyProgress?"APE: декодер не начал воспроизведение":"Аудиопоток не начал воспроизведение");
    }
    internal static double Ease(double fraction){var x=Math.Clamp(fraction,0,1);return x*x*(3-2*x);}
    internal static (double Incoming,double Outgoing) Mix(double fraction)
    {
        var x=Ease(fraction);
        if(x<=0)return (0,1);
        if(x>=1)return (1,0);
        // Equal-power crossfade for independently recorded music. The
        // single-track envelope below is separate, not a normalization loop.
        var angle=x*Math.PI/2;
        return (Math.Sin(angle),Math.Cos(angle));
    }
    private async Task Ramp(Slot incoming,Slot? outgoing,int milliseconds,CancellationToken ct)
    {
        if(milliseconds<=0){Gains(incoming,1,outgoing,0);return;}
        var clock=Stopwatch.StartNew();
        while(true)
        {
            ct.ThrowIfCancellationRequested();
            var fraction=Math.Clamp(clock.Elapsed.TotalMilliseconds/milliseconds,0,1);
            if(outgoing!=null&&!outgoing.Player.IsPlaying){Gains(incoming,1,outgoing,0);return;}
            if(outgoing==null)Gains(incoming,Ease(fraction));
            else{var mix=Mix(fraction);Gains(incoming,mix.Incoming,outgoing,mix.Outgoing);}
            if(fraction>=1)return;
            await Task.Delay(30,ct).ConfigureAwait(false);
        }
    }
    private async Task Fade(Slot slot,double target,int milliseconds,CancellationToken ct)
    {
        double initial;lock(mixLock)initial=slot.Gain;
        if(milliseconds<=0){Gains(slot,target);return;}
        var clock=Stopwatch.StartNew();
        while(true){
            ct.ThrowIfCancellationRequested();
            var x=Ease(clock.Elapsed.TotalMilliseconds/milliseconds);
            Gains(slot,initial+(target-initial)*x);
            if(x>=1)return;
            await Task.Delay(25,ct).ConfigureAwait(false);
        }
    }
    internal async Task PauseSmooth(CancellationToken ct)
    {
        var slot=selected;
        if(!slot.Player.IsPlaying)return;
        await Fade(slot,0,Math.Clamp(FadeOutMilliseconds,0,3000),ct).ConfigureAwait(false);
        ct.ThrowIfCancellationRequested();slot.Player.Pause();
    }
    internal async Task ResumeSmooth(CancellationToken ct)
    {
        var slot=selected;
        if(slot.Player.State!=VLCState.Paused)return;
        var duration=Math.Clamp(FadeInMilliseconds,0,3000);
        Gains(slot,duration>0?0:1);slot.Player.Play();lock(mixLock)ApplyGain(slot,force:true);
        await Fade(slot,1,duration,ct).ConfigureAwait(false);
    }
    internal async Task StopSmooth(CancellationToken ct)
    {
        var slot=selected;
        if(slot.Player.IsPlaying)await Fade(slot,0,Math.Clamp(FadeOutMilliseconds,0,3000),ct).ConfigureAwait(false);
        ct.ThrowIfCancellationRequested();Stop();
    }
    // Only local files are prepared. The spare decoder is muted and paused
    // at its beginning, so preparation cannot grant or consume remote audio.
    // Two independent VLC clocks do not guarantee sample-accurate gaplessness.
    internal async Task<bool> PrepareLocal(Track track,Providers providers,CancellationToken ct)
    {
        if(ProfessionalOutput||!track.Local||!selected.Player.IsPlaying||!File.Exists(track.LocalFile))return false;
        if(prepared!=null&&preparedTrack?.Id==track.Id&&preparedTrack.LocalFile==track.LocalFile&&prepared.Player.State==VLCState.Paused)return true;
        ClearPrepared();
        var slot=Other(selected);slot.Stop();Gains(slot,0);
        using var limit=CancellationTokenSource.CreateLinkedTokenSource(ct);limit.CancelAfter(TimeSpan.FromSeconds(2));
        try{
            await Open(slot,track,providers,limit.Token).ConfigureAwait(false);
            if(!slot.Player.IsSeekable)return false;
            slot.Player.Pause();
            while(slot.Player.State!=VLCState.Paused){limit.Token.ThrowIfCancellationRequested();if(slot.Player.State is VLCState.Error or VLCState.Ended)return false;await Task.Delay(20,limit.Token).ConfigureAwait(false);}
            slot.Player.Time=0;
            while(slot.Player.Time>50){limit.Token.ThrowIfCancellationRequested();await Task.Delay(20,limit.Token).ConfigureAwait(false);}
            limit.Token.ThrowIfCancellationRequested();prepared=slot;preparedTrack=track;return true;
        }catch(Exception e)when(e is IOException or OperationCanceledException or TimeoutException or InvalidOperationException){return false;}
        finally{if(prepared!=slot){slot.Stop();Gains(slot,1);}}
    }
    private void ClearPrepared()
    {
        var slot=prepared;prepared=null;preparedTrack=null;
        if(slot!=null&&slot!=selected){slot.Stop();Gains(slot,1);}
    }
    internal static bool CanCrossfade(Track? outgoing,Track incoming)=>outgoing?.Local==true&&incoming.Local;
    public async Task Start(Track track,Providers providers,CancellationToken ct,bool seamless=false,bool automatic=false,bool recovering=false)
    {
        var old=selected;
        var duration=ProfessionalOutput?0:Math.Clamp(CrossfadeMilliseconds,0,5000);
        var overlap=!recovering&&duration>0&&CanCrossfade(selectedTrack,track)&&old.Player.IsPlaying&&old.Media!=null;
        var gapless=!ProfessionalOutput&&seamless&&duration==0&&!old.Player.IsPlaying&&old.Media!=null;
        var primed=gapless&&track.Local&&prepared!=null&&preparedTrack?.Id==track.Id&&preparedTrack.LocalFile==track.LocalFile&&prepared.Player.State==VLCState.Paused;
        var next=primed?prepared!:(overlap||gapless?Other(old):old);
        if(primed){prepared=null;preparedTrack=null;}else ClearPrepared();
        try
        {
            if(!overlap&&!automatic&&!recovering&&old.Player.IsPlaying)await Fade(old,0,Math.Clamp(FadeOutMilliseconds,0,3000),ct).ConfigureAwait(false);
            var fadeIn=gapless||automatic||recovering?0:Math.Clamp(FadeInMilliseconds,0,3000);
            if(primed){
                Gains(next,1);ct.ThrowIfCancellationRequested();next.Player.Play();lock(mixLock)ApplyGain(next,force:true);
                var wait=Stopwatch.StartNew();
                while(next.Player.State!=VLCState.Playing&&wait.ElapsedMilliseconds<1000){ct.ThrowIfCancellationRequested();await Task.Delay(15,ct).ConfigureAwait(false);}
                if(next.Player.State!=VLCState.Playing){next.Stop();await Open(next,track,providers,ct).ConfigureAwait(false);}
                Gains(next,1);
            }else{
                next.Stop();Gains(next,overlap||fadeIn>0?0:1);
                await Open(next,track,providers,ct).ConfigureAwait(false);
            }
            ct.ThrowIfCancellationRequested();
            if(!SkipDigitalSilence)next.Silence=default;
            if(!recovering&&next.Silence.StartMs>0&&next.Player.IsSeekable&&next.Player.Time<next.Silence.StartMs)next.Player.Time=next.Silence.StartMs;
            selected=next;
            overlapping=overlap&&old.Player.IsPlaying;
            var remaining=overlapping?Math.Max(0,old.Player.Length-old.Player.Time):0;
            var ramp=overlapping?Math.Min(duration,(int)Math.Min(int.MaxValue,remaining)):overlap?0:fadeIn;
            await Ramp(next,overlapping?old:null,Math.Max(0,ramp),ct).ConfigureAwait(false);
            if(next!=old)old.Stop();
            selectedTrack=track;
        }
        catch
        {
            next.Stop();
            if(next!=old)old.Stop();
            Gains(next,1);selected=next;
            throw;
        }
        finally{overlapping=false;}
    }
    public void Stop()
    {
        prepared=null;preparedTrack=null;selectedTrack=null;first.Stop();second?.Stop();overlapping=false;
        Gains(selected,1);
    }
    public void Dispose(){Stop();first.Dispose();second?.Dispose();vlc.Dispose();}
}
