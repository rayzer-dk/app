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
    private float[] bands=new float[10];
    private float preamp;
    private string device="";
    internal int CrossfadeMilliseconds {get;set;}=1800;
    internal int FadeInMilliseconds {get;set;}=350;
    internal int FadeOutMilliseconds {get;set;}=500;
    private volatile bool overlapping;
    private Slot? prepared;
    private Track? preparedTrack;
    internal bool Overlapping=>overlapping;
    public MediaPlayer Player=>selected.Player;
    internal bool ReadFailed=>selected.Input?.ReadFailed==true;
    internal event Action? EndReached,EncounteredError,Playing,Paused,Stopped;
    internal event Action<long>? TimeChanged;
    private sealed class Slot : IDisposable
    {
        internal readonly MediaPlayer Player;
        internal Media? Media;
        internal StreamMediaInput? StreamInput;
        internal RangeMediaStream? Input;
        internal HttpResponseMessage? Response;
        internal CancellationTokenSource? Active;
        internal double Gain=1;
        internal Slot(LibVLC vlc){Player=new MediaPlayer(vlc);}
        internal void Stop()
        {
            Active?.Cancel();Response?.Dispose();
            if(Media!=null)Player.Stop();
            Media?.Dispose();Media=null;StreamInput?.Dispose();StreamInput=null;Input?.Dispose();Input=null;
            Response=null;Active?.Dispose();Active=null;
        }
        public void Dispose(){Stop();Player.Dispose();}
    }
    public Playback(bool test=false,string replayGain="track")
    {
        var options=new List<string>{"--no-video","--network-caching=2500","--audio-replay-gain-mode="+(replayGain is "album" or "none"?replayGain:"track"),"--audio-replay-gain-default=0","--audio-replay-gain-peak-protection"};
        if(test)options.Add("--aout=dummy");
        vlc=new LibVLC(options.ToArray());first=new Slot(vlc);selected=first;Bind(first);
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
            if(second==null){second=new Slot(vlc);Bind(second);ApplyEq(second);if(device.Length>0)second.Player.SetOutputDevice(device);}
            return old==first?second:first;
        }
    }
    private void ApplyGain(Slot slot)=>slot.Player.Volume=(int)Math.Round(volume*Math.Clamp(slot.Gain,0,1));
    public void SetVolume(int value)
    {
        lock(mixLock){volume=Math.Clamp(value,0,100);ApplyGain(first);if(second!=null)ApplyGain(second);}
    }
    private void Gains(Slot incoming,double gain,Slot? outgoing=null,double oldGain=0)
    {
        lock(mixLock){incoming.Gain=gain;ApplyGain(incoming);if(outgoing!=null){outgoing.Gain=oldGain;ApplyGain(outgoing);}}
    }
    public (string Id,string Name)[] Devices()=>Player.AudioOutputDeviceEnum.Where(d=>!string.IsNullOrEmpty(d.DeviceIdentifier)).Select(d=>(d.DeviceIdentifier,d.Description??d.DeviceIdentifier)).ToArray();
    public void SetDevice(string id){lock(mixLock){device=id;first.Player.SetOutputDevice(id);if(second!=null)second.Player.SetOutputDevice(id);}}
    private bool ApplyEq(Slot slot)
    {
        using var equalizer=new Equalizer();
        equalizer.SetPreamp(Math.Clamp(preamp,-20,20));
        for(uint i=0;i<equalizer.BandCount&&i<bands.Length;i++)equalizer.SetAmp(Math.Clamp(bands[i],-20,20),i);
        return slot.Player.SetEqualizer(equalizer);
    }
    public bool ApplyEqualizer(float[] values,float level)
    {
        lock(mixLock){bands=values.ToArray();preamp=level;var ok=ApplyEq(first);if(second!=null)ok=ApplyEq(second)&&ok;return ok;}
    }
    private async Task Open(Slot slot,Track track,Providers providers,CancellationToken ct)
    {
        // The lifetime of an already audible stream is separate from the
        // next command's cancellation. This allows it to finish its fade.
        slot.Active=new CancellationTokenSource();var token=slot.Active.Token;
        using var cancel=ct.Register(()=>slot.Active?.Cancel());
        ct.ThrowIfCancellationRequested();
        if(track.Local)
        {
            if(!File.Exists(track.LocalFile))throw new IOException("Файл удалён или перемещён");
            slot.Media=new Media(vlc,new Uri(Path.GetFullPath(track.LocalFile)));
        }
        else
        {
            slot.Response=await providers.OpenAudio(track,token).ConfigureAwait(false);
            token.ThrowIfCancellationRequested();
            slot.Input=await RangeMediaStream.Create(slot.Response,(offset,c)=>providers.OpenAudio(track,c,offset),token,track.Source!=Radio.Source).ConfigureAwait(false);
            slot.Response=null;
            slot.StreamInput=new StreamMediaInput(slot.Input);
            slot.Media=new Media(vlc,slot.StreamInput,":demux=mpga",":network-caching=2500",":live-caching=2500",":file-caching=2500");
        }
        ct.ThrowIfCancellationRequested();
        if(!slot.Player.Play(slot.Media))throw new IOException("Не удалось запустить аудиодвижок");
        var wait=Stopwatch.StartNew();
        while(wait.ElapsedMilliseconds<18000)
        {
            ct.ThrowIfCancellationRequested();
            var state=slot.Player.State;
            if(state==VLCState.Playing&&slot.Player.Time>=0)return;
            if(state is VLCState.Error or VLCState.Ended)throw new IOException("Аудиопоток недоступен");
            await Task.Delay(35,ct).ConfigureAwait(false);
        }
        throw new TimeoutException("Аудиопоток не начал воспроизведение");
    }
    internal static (double Incoming,double Outgoing) Mix(double fraction)
    {
        var x=Math.Clamp(fraction,0,1);var eased=x*x*(3-2*x);
        return (eased,1-eased);
    }
    private async Task Ramp(Slot incoming,Slot? outgoing,int milliseconds,CancellationToken ct)
    {
        if(milliseconds<=0){Gains(incoming,1,outgoing,0);return;}
        var clock=Stopwatch.StartNew();
        while(true)
        {
            ct.ThrowIfCancellationRequested();
            var mix=Mix(clock.Elapsed.TotalMilliseconds/milliseconds);
            Gains(incoming,mix.Incoming,outgoing,mix.Outgoing);
            if(mix.Incoming>=1)return;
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
            var x=Mix(clock.Elapsed.TotalMilliseconds/milliseconds).Incoming;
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
        Gains(slot,duration>0?0:1);slot.Player.Play();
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
        if(!track.Local||!selected.Player.IsPlaying||!File.Exists(track.LocalFile))return false;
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
    public async Task Start(Track track,Providers providers,CancellationToken ct,bool seamless=false)
    {
        var old=selected;
        var duration=Math.Clamp(CrossfadeMilliseconds,0,5000);
        var overlap=duration>0&&old.Player.IsPlaying&&old.Media!=null;
        var gapless=seamless&&duration==0&&!old.Player.IsPlaying&&old.Media!=null;
        var primed=gapless&&track.Local&&prepared!=null&&preparedTrack?.Id==track.Id&&preparedTrack.LocalFile==track.LocalFile&&prepared.Player.State==VLCState.Paused;
        var next=primed?prepared!:(overlap||gapless?Other(old):old);
        if(primed){prepared=null;preparedTrack=null;}else ClearPrepared();
        try
        {
            if(!overlap&&old.Player.IsPlaying)await Fade(old,0,Math.Clamp(FadeOutMilliseconds,0,3000),ct).ConfigureAwait(false);
            var fadeIn=gapless?0:Math.Clamp(FadeInMilliseconds,0,3000);
            if(primed){
                Gains(next,1);ct.ThrowIfCancellationRequested();next.Player.Play();
                var wait=Stopwatch.StartNew();
                while(next.Player.State!=VLCState.Playing&&wait.ElapsedMilliseconds<1000){ct.ThrowIfCancellationRequested();await Task.Delay(15,ct).ConfigureAwait(false);}
                if(next.Player.State!=VLCState.Playing){next.Stop();await Open(next,track,providers,ct).ConfigureAwait(false);}
            }else{
                next.Stop();Gains(next,overlap||fadeIn>0?0:1);
                await Open(next,track,providers,ct).ConfigureAwait(false);
            }
            ct.ThrowIfCancellationRequested();
            selected=next;
            overlapping=overlap&&old.Player.IsPlaying;
            var remaining=overlap?old.Player.Length-old.Player.Time:0;
            var ramp=Overlapping?(remaining>0?Math.Min(duration,(int)Math.Min(int.MaxValue,remaining)):duration):fadeIn;
            await Ramp(next,overlap?old:null,Math.Max(0,ramp),ct).ConfigureAwait(false);
            if(next!=old)old.Stop();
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
        prepared=null;preparedTrack=null;first.Stop();second?.Stop();overlapping=false;
        Gains(selected,1);
    }
    public void Dispose(){Stop();first.Dispose();second?.Dispose();vlc.Dispose();}
}
