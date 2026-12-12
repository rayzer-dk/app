using System;
using System.IO;
using System.Linq;
using System.Threading;
using System.Diagnostics;
using System.Runtime.InteropServices;
using NAudio.Wave;
using NAudio.CoreAudioApi;
using LibVLCSharp.Shared;

namespace Sonora;

internal sealed class ProfessionalAudioException(string message):IOException(message);

// The native VLC decoder still controls media lifetime and seeking. This
// optional sink owns the hardware, bounded PCM queue and software volume.
// A single output is used at a time; no simultaneous exclusive/ASIO streams.
internal sealed class ProfessionalAudio : IDisposable
{
    internal const int Rate=48000,Channels=2;
    private readonly string mode,driver;
    private readonly bool limiterEnabled;
    private IWavePlayer? output;
    private MMDeviceEnumerator? enumerator;
    private MMDevice? endpoint;
    private BufferedWaveProvider? queue;
    private volatile bool stopping=true;
    private volatile string? failure;
    private float gain=1;
    private PcmPeakLimiter? limiter;
    private StreamingLoudness? loudness;
    internal string? Failure=>failure;
    internal ProfessionalAudio(MediaPlayer player,string mode,string driver,bool limit)
    {
        this.mode=mode;this.driver=driver;limiterEnabled=limit;
        player.SetAudioFormat("FL32",Rate,Channels);
        player.SetAudioCallbacks(PlaySamples,Pause,Resume,Flush,Drain);
    }
    internal static string[] AsioDrivers()
    {
        try{return AsioOut.GetDriverNames();}
        catch(Exception e)when(e is COMException or InvalidOperationException or PlatformNotSupportedException or IOException or UnauthorizedAccessException or System.Security.SecurityException){return Array.Empty<string>();}
    }
    internal void Open(string endpointId,bool onlineLufs)
    {
        Close();failure=null;
        try{
            var format=new WaveFormat(Rate,16,Channels);
            var buffer=new BufferedWaveProvider(format,TimeSpan.FromSeconds(2)){ReadFully=true};
            queue=buffer;limiter=limiterEnabled?new PcmPeakLimiter():null;loudness=onlineLufs?new StreamingLoudness():null;
            if(mode=="asio"){
                if(!AsioDrivers().Contains(driver,StringComparer.Ordinal))throw new IOException("Выбранный ASIO-драйвер не установлен");
                output=new AsioOut(driver);
            }else{
                enumerator=new MMDeviceEnumerator();
                endpoint=endpointId.Length==0?enumerator.GetDefaultAudioEndpoint(DataFlow.Render,Role.Multimedia):enumerator.GetDevice(endpointId);
                output=new WasapiOut(endpoint,mode=="exclusive"?AudioClientShareMode.Exclusive:AudioClientShareMode.Shared,true,100);
            }
            output.Init(buffer);
            output.PlaybackStopped+=(_,e)=>{if(!stopping)failure="Аудиовыход остановлен"+(e.Exception!=null?": "+e.Exception.GetType().Name:"");};
            stopping=false;output.Play();
        }catch(Exception e){
            var reason=e is IOException?e.Message:e.GetType().Name;Close();
            throw new ProfessionalAudioException("Не удалось открыть "+mode+" · "+reason);
        }
    }
    internal void SetGain(int value)=>Volatile.Write(ref gain,Math.Clamp(value,0,100)/100f);
    internal void Abort()=>stopping=true;
    private void PlaySamples(IntPtr _,IntPtr data,uint count,long pts)
    {
        try{
            if(stopping||failure!=null||queue==null)return;
            if(count>Rate*2){failure="Слишком большой блок PCM";return;}
            var samples=new float[checked((int)count*Channels)];Marshal.Copy(data,samples,0,samples.Length);
            loudness?.Process(samples);
            var volume=Volatile.Read(ref gain);
            var bytes=new byte[samples.Length*2];
            for(int i=0;i<samples.Length;i+=2){
                float left=Finite(samples[i])*volume,right=Finite(samples[i+1])*volume;
                if(limiter!=null)(left,right)=limiter.Process(left,right);
                Write(bytes,i*2,left);Write(bytes,i*2+2,right);
            }
            Enqueue(bytes);
        }catch(Exception e){failure="Ошибка обработки PCM: "+e.GetType().Name;}
    }
    private static float Finite(float value)=>float.IsFinite(value)?value:0;
    private static void Write(byte[] data,int offset,float value)
    {
        var sample=(short)Math.Clamp((int)Math.Round(Math.Clamp(value,-1,1)*32767),-32768,32767);
        data[offset]=(byte)sample;data[offset+1]=(byte)(sample>>8);
    }
    private void Enqueue(byte[] bytes)
    {
        var buffer=queue;if(buffer==null)return;
        var clock=Stopwatch.StartNew();
        // Keep only a small amount of queued audio. Blocking is bounded and
        // Stop sets the abort flag before waiting for native callbacks.
        while(!stopping&&failure==null&&(buffer.BufferedBytes>Rate*Channels*2/4||buffer.BufferedBytes+bytes.Length>buffer.BufferLength)){
            if(clock.ElapsedMilliseconds>2000){failure="Аудиоустройство не принимает PCM";return;}Thread.Sleep(4);
        }
        if(!stopping&&failure==null)buffer.AddSamples(bytes.AsSpan());
    }
    private void Pause(IntPtr _,long pts){try{if(!stopping)output?.Pause();}catch(Exception e){failure=e.GetType().Name;}}
    private void Resume(IntPtr _,long pts){try{if(!stopping)output?.Play();}catch(Exception e){failure=e.GetType().Name;}}
    private void Flush(IntPtr _,long pts)
    {
        try{queue?.ClearBuffer();limiter?.Reset();loudness?.Reset();}catch(Exception e){failure=e.GetType().Name;}
    }
    private void Drain(IntPtr _)
    {
        try{
            if(stopping||failure!=null)return;
            if(limiter!=null){
                var tail=new byte[PcmPeakLimiter.DelayFrames*4];
                for(int i=0;i<PcmPeakLimiter.DelayFrames;i++){var (l,r)=limiter.Process(0,0);Write(tail,i*4,l);Write(tail,i*4+2,r);}Enqueue(tail);
            }
            var clock=Stopwatch.StartNew();while(!stopping&&failure==null&&queue?.BufferedBytes>0&&clock.ElapsedMilliseconds<1800)Thread.Sleep(5);
            // The final hardware buffer is outside the managed queue.
            if(!stopping&&failure==null)Thread.Sleep(120);
        }catch(Exception e){failure=e.GetType().Name;}
    }
    internal void Close()
    {
        stopping=true;
        var device=output;output=null;
        if(device!=null){try{device.Stop();}catch(Exception e){Debug.WriteLine(e.GetType().Name);}finally{try{device.Dispose();}catch(Exception e){Debug.WriteLine(e.GetType().Name);}}}
        queue=null;limiter=null;loudness=null;endpoint?.Dispose();endpoint=null;enumerator?.Dispose();enumerator=null;
    }
    public void Dispose()=>Close();
}

// Online sources cannot know integrated loudness before the whole song
// arrives. Measure successive four-second decoded blocks and smoothly
// approach -16 LUFS; do not make a second network request or store audio.
internal sealed class StreamingLoudness
{
    private LoudnessMeter meter=new(ProfessionalAudio.Rate,2);
    private int frames;
    private double targetDb,currentDb;
    internal void Reset(){meter=new(ProfessionalAudio.Rate,2);frames=0;targetDb=currentDb=0;}
    internal void Process(float[] samples)
    {
        int position=0;
        while(position<samples.Length){
            int count=Math.Min(samples.Length-position,(ProfessionalAudio.Rate*4-frames)*2);
            var span=samples.AsSpan(position,count);meter.Add(span);frames+=count/2;
            for(int i=0;i<count;i+=2){
                currentDb+=(targetDb-currentDb)*.00008;
                var gain=(float)Math.Pow(10,currentDb/20);span[i]*=gain;span[i+1]*=gain;
            }
            position+=count;
            if(frames>=ProfessionalAudio.Rate*4){
                var measured=meter.Complete();
                if(double.IsFinite(measured.Lufs))targetDb=Math.Clamp(measured.CorrectionDb(),-12,6);
                meter=new LoudnessMeter(ProfessionalAudio.Rate,2);frames=0;
            }
        }
    }
}

// Stereo-linked, 4x windowed-sinc intersample estimate and 5ms lookahead.
// This is an engineering limiter, not a certified BS.1770 true-peak meter.
// Extra ceiling margin leaves space for gain changes and PCM quantization.
internal sealed class PcmPeakLimiter
{
    private const int Taps=16,Half=8,Lookahead=240,Ring=512;
    internal const int DelayFrames=Lookahead+Half;
    private const double Ceiling=.85;
    private static readonly double[][] Kernels=Enumerable.Range(0,4).Select(phase=>{
        var weights=new double[Taps];
        for(int i=0;i<Taps;i++){var x=i-(Half-1)-phase/4.0;var sinc=Math.Abs(x)<1e-12?1:Math.Sin(Math.PI*x)/(Math.PI*x);var window=.5+.5*Math.Cos(Math.PI*x/Half);weights[i]=sinc*window;}
        var sum=weights.Sum();for(int i=0;i<Taps;i++)weights[i]/=sum;return weights;
    }).ToArray();
    private readonly float[] left=new float[Ring],right=new float[Ring];
    private readonly double[] peaks=new double[Ring];
    private long index=-1;
    private double envelope=1;
    internal void Reset(){Array.Clear(left);Array.Clear(right);Array.Clear(peaks);index=-1;envelope=1;}
    internal (float Left,float Right) Process(float l,float r)
    {
        index++;int input=(int)(index%Ring);left[input]=float.IsFinite(l)?l:0;right[input]=float.IsFinite(r)?r:0;
        long center=index-Half;
        if(center>=0){
            double peak=0;
            foreach(var kernel in Kernels){
                double a=0,b=0;
                for(int t=0;t<Taps;t++){long frame=center-Half+1+t;if(frame<0)continue;int j=(int)(frame%Ring);a+=left[j]*kernel[t];b+=right[j]*kernel[t];}
                peak=Math.Max(peak,Math.Max(Math.Abs(a),Math.Abs(b)));
            }
            peaks[(int)(center%Ring)]=peak;
        }
        long audible=index-DelayFrames;if(audible<0)return(0,0);
        double maximum=0;for(long j=audible;j<=center;j++)maximum=Math.Max(maximum,peaks[(int)(j%Ring)]);
        var desired=maximum>Ceiling?Ceiling/maximum:1;
        envelope=desired<envelope?desired:Math.Min(desired,envelope+(1-envelope)/3840);
        int source=(int)(audible%Ring);return((float)(left[source]*envelope),(float)(right[source]*envelope));
    }
}
