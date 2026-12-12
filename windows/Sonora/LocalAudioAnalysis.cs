using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Threading;
using NAudio.Wave;

namespace Sonora;

internal readonly record struct MeasuredAudio(double Lufs,double SamplePeak,SilenceBounds Silence)
{
    internal double CorrectionDb(double target=-16)
    {
        if(!double.IsFinite(Lufs)||!double.IsFinite(SamplePeak)||SamplePeak<=0)return 0;
        // Never amplify an already near-full-scale recording into clipping.
        return Math.Clamp(Math.Min(target-Lufs,-1-20*Math.Log10(SamplePeak)),-20,12);
    }
}
internal sealed class LoudnessMeter
{
    private sealed class Biquad(double b0,double b1,double b2,double a1,double a2)
    {
        private double z1,z2;
        internal double Filter(double x){var y=b0*x+z1;z1=b1*x-a1*y+z2;z2=b2*x-a2*y;return y;}
    }
    private static Biquad Shelf(int rate)
    {
        // BS.1770 K-weighting, bilinear transform at the actual sample rate.
        var k=Math.Tan(Math.PI*1681.974450955533/rate);
        const double q=.7071752369554196,gain=3.999843853973347;
        var vh=Math.Pow(10,gain/20);var vb=Math.Pow(vh,.4996667741545416);var a0=1+k/q+k*k;
        return new Biquad((vh+vb*k/q+k*k)/a0,2*(k*k-vh)/a0,(vh-vb*k/q+k*k)/a0,2*(k*k-1)/a0,(1-k/q+k*k)/a0);
    }
    private static Biquad HighPass(int rate)
    {
        var k=Math.Tan(Math.PI*38.13547087602444/rate);const double q=.5003270373238773;
        var a0=1+k/q+k*k;
        return new Biquad(1,-2,1,2*(k*k-1)/a0,(1-k/q+k*k)/a0);
    }
    private readonly int rate,channels,hop;
    private readonly Biquad[] shelves,passes;
    private readonly double[] recent=new double[4];
    private readonly List<double> blocks=new();
    private double energy,peak;
    private long frames,firstSound=-1,lastSound=-1;
    private int used,hops;
    internal LoudnessMeter(int sampleRate,int channelCount)
    {
        if(sampleRate<8000||sampleRate>192000||channelCount is <1 or >2)throw new ArgumentOutOfRangeException();
        rate=sampleRate;channels=channelCount;hop=(int)Math.Round(rate*.1);
        shelves=Enumerable.Range(0,channels).Select(_=>Shelf(rate)).ToArray();
        passes=Enumerable.Range(0,channels).Select(_=>HighPass(rate)).ToArray();
    }
    internal void Add(ReadOnlySpan<float> samples)
    {
        if(samples.Length%channels!=0)throw new InvalidDataException("Incomplete audio frame");
        for(int i=0;i<samples.Length;i+=channels){
            bool nonzero=false;
            for(int c=0;c<channels;c++){
                double x=samples[i+c];if(!double.IsFinite(x)||Math.Abs(x)>16)throw new InvalidDataException("Invalid audio sample");
                peak=Math.Max(peak,Math.Abs(x));nonzero|=x!=0;
                var y=passes[c].Filter(shelves[c].Filter(x));energy+=y*y;
            }
            if(nonzero){if(firstSound<0)firstSound=frames;lastSound=frames;}
            frames++;used++;
            if(used==hop){
                recent[hops%4]=energy/hop;hops++;used=0;energy=0;
                if(hops>=4)blocks.Add((recent[0]+recent[1]+recent[2]+recent[3])/4);
            }
        }
    }
    private static double Db(double power)=>power>0?-.691+10*Math.Log10(power):double.NegativeInfinity;
    internal MeasuredAudio Complete()
    {
        var absolute=blocks.Where(x=>Db(x)>=-70).ToArray();
        double lufs=double.NegativeInfinity;
        if(absolute.Length>0){var threshold=Db(absolute.Average())-10;var relative=absolute.Where(x=>Db(x)>=threshold).ToArray();if(relative.Length>0)lufs=Db(relative.Average());}
        var length=frames*1000/rate;var silence=default(SilenceBounds);
        if(firstSound>=0&&length>=3000){
            var lead=firstSound*1000/rate;var tail=(frames-1-lastSound)*1000/rate;
            lead=lead is >=500 and <5000?lead-150:0;tail=tail is >=500 and <5000?tail-150:0;
            if(length-lead-tail>=2000)silence=new SilenceBounds(lead,tail>0?length-tail:0,length);
        }
        return new MeasuredAudio(lufs,peak,silence);
    }
}
internal static class LocalAudioAnalysis
{
    private static readonly object Gate=new();
    private static readonly Dictionary<(string Path,long Length,long Modified),MeasuredAudio> Cache=new();
    private static readonly HashSet<string> Formats=new(StringComparer.OrdinalIgnoreCase){".wav",".wave",".mp3",".flac",".m4a",".aac",".wma",".aif",".aiff",".mp4"};
    internal static MeasuredAudio? Analyze(string path,CancellationToken ct)
    {
        if(!Formats.Contains(Path.GetExtension(path))||path.StartsWith(@"\\")||!Path.IsPathFullyQualified(path))return null;
        try{
            if(new DriveInfo(Path.GetPathRoot(path)!).DriveType!=DriveType.Fixed)return null;
            var info=new FileInfo(path);if(!info.Exists||info.Length>512L*1024*1024)return null;
            var key=(info.FullName,info.Length,info.LastWriteTimeUtc.Ticks);
            lock(Gate){if(Cache.TryGetValue(key,out var result))return result;}
            using var timeout=CancellationTokenSource.CreateLinkedTokenSource(ct);timeout.CancelAfter(TimeSpan.FromSeconds(5));
            using var reader=new AudioFileReader(path);
            var rate=reader.WaveFormat.SampleRate;var channels=reader.WaveFormat.Channels;
            if(channels is <1 or >2||rate is <8000 or >192000||reader.TotalTime.TotalSeconds is <.4 or >900)return null;
            var meter=new LoudnessMeter(rate,channels);
            var buffer=new float[4096*channels];long frames=0;
            while(true){
                timeout.Token.ThrowIfCancellationRequested();
                int count=reader.Read(buffer.AsSpan());if(count==0)break;
                frames+=count/channels;if(frames>rate*900L)return null;
                meter.Add(buffer.AsSpan(0,count));
            }
            if(frames<rate*.4)return null;
            // Do not infer the recording's ending from an incomplete decode.
            if(reader.TotalTime.TotalSeconds-frames/(double)rate>1)return null;
            var measured=meter.Complete();info.Refresh();
            if(info.Length!=key.Length||info.LastWriteTimeUtc.Ticks!=key.Item3)return null;
            lock(Gate){if(Cache.Count>=128)Cache.Clear();Cache[key]=measured;}
            return measured;
        }catch(OperationCanceledException)when(!ct.IsCancellationRequested){return null;}
        catch(Exception e)when(e is IOException or UnauthorizedAccessException or ArgumentException or NotSupportedException or InvalidOperationException or System.Runtime.InteropServices.COMException or FormatException or DllNotFoundException or TypeInitializationException){return null;}
    }
}
