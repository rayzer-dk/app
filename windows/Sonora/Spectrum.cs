using System;
using System.Linq;
using System.Threading;
using System.Threading.Tasks;
using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Media;

namespace Sonora;

// No audio recording, storage, microphone or endpoint-wide capture.
// Only the current process's rendered PCM is analysed.
public sealed class SpectrumCapture : IDisposable
{
    internal const int Bands=24;
    private static readonly SemaphoreSlim CaptureGate=new(1,1);
    private int disposed;
    private readonly CancellationTokenSource stop=new();
    private readonly Task work;
    private volatile float[] levels=new float[Bands];
    private volatile string state="Подключение";
    internal float[] Levels=>levels;
    internal string State=>state;
    internal static bool Supported=>OperatingSystem.IsWindowsVersionAtLeast(10,0,20348);
    internal SpectrumCapture(){work=Task.Run(Run);}
    private async Task Run()
    {
        if(!Supported){state="Визуализатор недоступен в этой версии Windows";return;}
        AudioClient? client=null;CaptureClient? capture=null;bool entered=false;
        try{
            await CaptureGate.WaitAsync(stop.Token).ConfigureAwait(false);entered=true;
            client=await Activate().ConfigureAwait(false);
            if(stop.IsCancellationRequested)return;
            var format=new WaveFormat{Tag=1,Channels=2,Rate=44100,Average=176400,Align=4,Bits=16};
            Check(client.Initialize(0,0x80060000,0,0,ref format,IntPtr.Zero));
            var iid=typeof(CaptureClient).GUID;Check(client.GetService(ref iid,out var service));capture=(CaptureClient)service;
            using var ready=new AutoResetEvent(false);
            Check(client.SetEventHandle(ready.SafeWaitHandle.DangerousGetHandle()));Check(client.Start());state="";
            var buffer=new short[32768];var fft=new SpectrumAnalysis();var publishClock=System.Diagnostics.Stopwatch.StartNew();
            var waits=new WaitHandle[]{stop.Token.WaitHandle,ready};
            while(!stop.IsCancellationRequested)
            {
                if(WaitHandle.WaitAny(waits,120)==0)break;
                Check(capture.GetNextPacketSize(out uint frames));
                while(frames>0&&!stop.IsCancellationRequested)
                {
                    Check(capture.GetBuffer(out var data,out uint count,out uint flags,out _,out _));
                    try{
                        int samples=checked((int)count*2);
                        if(samples<=buffer.Length){
                            if((flags&2)!=0)Array.Clear(buffer,0,samples);else Marshal.Copy(data,buffer,0,samples);
                            if(fft.Add(buffer,samples)&&publishClock.ElapsedMilliseconds>=40){levels=fft.Result.ToArray();publishClock.Restart();}
                        }
                    }finally{Check(capture.ReleaseBuffer(count));}
                    Check(capture.GetNextPacketSize(out frames));
                }
            }
        }
        catch(Exception e)when(e is COMException or InvalidCastException or OperationCanceledException or TimeoutException or ArgumentException or NotSupportedException)
        {state="Визуализатор недоступен";}
        finally{
            if(client!=null)try{client.Stop();}catch(COMException){}
            if(capture!=null)Marshal.ReleaseComObject(capture);
            if(client!=null)Marshal.ReleaseComObject(client);
            levels=new float[Bands];if(entered)CaptureGate.Release();
        }
    }
    private static async Task<AudioClient> Activate()
    {
        var parameters=Marshal.AllocCoTaskMem(12);
        var variant=Marshal.AllocCoTaskMem(24);
        ActivateOperation? operation=null;
        var handler=new Completion();
        try{
            Marshal.WriteInt32(parameters,0,1);Marshal.WriteInt32(parameters,4,Environment.ProcessId);Marshal.WriteInt32(parameters,8,0);
            for(int i=0;i<24;i++)Marshal.WriteByte(variant,i,0);
            Marshal.WriteInt16(variant,0,65);Marshal.WriteInt32(variant,8,12);Marshal.WriteIntPtr(variant,16,parameters);
            var iid=typeof(AudioClient).GUID;
            Check(ActivateAudioInterfaceAsync(@"VAD\Process_Loopback",ref iid,variant,handler,out operation));
            return await handler.Result.Task.ConfigureAwait(false);
        }finally{
            if(operation!=null)Marshal.ReleaseComObject(operation);
            Marshal.FreeCoTaskMem(variant);Marshal.FreeCoTaskMem(parameters);GC.KeepAlive(handler);
        }
    }
    public void Dispose()
    {
        if(Interlocked.Exchange(ref disposed,1)!=0)return;
        stop.Cancel();
        // Activation can be asynchronous. Never block the WPF dispatcher.
        _=work.ContinueWith(_=>stop.Dispose(),TaskScheduler.Default);
    }
    private static void Check(int hr)=>Marshal.ThrowExceptionForHR(hr);
    [StructLayout(LayoutKind.Sequential,Pack=2)]
    internal struct WaveFormat{public ushort Tag,Channels;public uint Rate,Average;public ushort Align,Bits,Extra;}
    [DllImport("Mmdevapi.dll",CharSet=CharSet.Unicode,ExactSpelling=true)]
    private static extern int ActivateAudioInterfaceAsync(string path,ref Guid iid,IntPtr parameters,[MarshalAs(UnmanagedType.Interface)]CompletionHandler handler,out ActivateOperation operation);
    [ComImport,Guid("72A22D78-CDE4-431D-B8CC-843A71199B6D"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    public interface ActivateOperation{[PreserveSig]int GetActivateResult(out int hr,[MarshalAs(UnmanagedType.IUnknown)]out object result);}
    [Guid("41D949AB-9862-444A-80F6-C261334DA5EB"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown),ComVisible(true)]
    public interface CompletionHandler{[PreserveSig]int ActivateCompleted(ActivateOperation operation);}
    [Guid("94EA2B94-E9CC-49E0-C0FF-EE64CA8F5B90"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown),ComVisible(true)]
    public interface Agile{}
    [ComVisible(true),ClassInterface(ClassInterfaceType.None)]
    public sealed class Completion:CompletionHandler,Agile
    {
        internal readonly TaskCompletionSource<AudioClient> Result=new(TaskCreationOptions.RunContinuationsAsynchronously);
        public int ActivateCompleted(ActivateOperation operation)
        {
            try{Check(operation.GetActivateResult(out var hr,out var obj));Check(hr);Result.TrySetResult((AudioClient)obj);}
            catch(Exception e){Result.TrySetException(e);}
            return 0;
        }
    }
    [ComImport,Guid("1CB9AD4C-DBFA-4c32-B178-C2F568A703B2"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    internal interface AudioClient
    {
        [PreserveSig]int Initialize(int mode,uint flags,long duration,long periodicity,ref WaveFormat format,IntPtr session);
        [PreserveSig]int GetBufferSize(out uint frames);
        [PreserveSig]int GetStreamLatency(out long latency);
        [PreserveSig]int GetCurrentPadding(out uint frames);
        [PreserveSig]int IsFormatSupported(int mode,IntPtr format,out IntPtr closest);
        [PreserveSig]int GetMixFormat(out IntPtr format);
        [PreserveSig]int GetDevicePeriod(out long normal,out long minimum);
        [PreserveSig]int Start();
        [PreserveSig]int Stop();
        [PreserveSig]int Reset();
        [PreserveSig]int SetEventHandle(IntPtr handle);
        [PreserveSig]int GetService(ref Guid iid,[MarshalAs(UnmanagedType.IUnknown)]out object service);
    }
    [ComImport,Guid("C8ADBD64-E71E-48a0-A4DE-185C395CD317"),InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface CaptureClient
    {
        [PreserveSig]int GetBuffer(out IntPtr data,out uint frames,out uint flags,out ulong position,out ulong timestamp);
        [PreserveSig]int ReleaseBuffer(uint frames);
        [PreserveSig]int GetNextPacketSize(out uint frames);
    }
}

internal sealed class SpectrumAnalysis
{
    private const int N=2048;
    private readonly double[] real=new double[N],imag=new double[N],window=new double[N],samples=new double[N];
    private int used;
    internal readonly float[] Result=new float[SpectrumCapture.Bands];
    internal SpectrumAnalysis(){for(int i=0;i<N;i++)window[i]=.5-.5*Math.Cos(2*Math.PI*i/(N-1));}
    internal bool Add(short[] pcm,int count)
    {
        bool updated=false;
        for(int i=0;i+1<count;i+=2)
        {
            samples[used++]=(pcm[i]+(double)pcm[i+1])/65536;
            if(used==N){Compute();used=0;updated=true;}
        }
        return updated;
    }
    private void Compute()
    {
        for(int i=0;i<N;i++){real[i]=samples[i]*window[i];imag[i]=0;}
        for(int i=1,j=0;i<N;i++){
            int bit=N>>1;for(;(j&bit)!=0;bit>>=1)j^=bit;j^=bit;
            if(i<j)(real[i],real[j])=(real[j],real[i]);
        }
        for(int len=2;len<=N;len*=2)
        {
            double angle=-2*Math.PI/len,wr=Math.Cos(angle),wi=Math.Sin(angle);
            for(int i=0;i<N;i+=len)
            {
                double r=1,v=0;
                for(int j=0;j<len/2;j++){
                    int a=i+j,b=a+len/2;double tr=r*real[b]-v*imag[b],ti=r*imag[b]+v*real[b];
                    real[b]=real[a]-tr;imag[b]=imag[a]-ti;real[a]+=tr;imag[a]+=ti;
                    (r,v)=(r*wr-v*wi,r*wi+v*wr);
                }
            }
        }
        for(int b=0;b<Result.Length;b++){
            int lo=Math.Max(1,(int)Math.Floor(43*Math.Pow(16000.0/43,b/(double)Result.Length)*N/44100));
            int hi=Math.Min(N/2,Math.Max(lo+1,(int)Math.Ceiling(43*Math.Pow(16000.0/43,(b+1.0)/Result.Length)*N/44100)));
            double peak=0;for(int k=lo;k<hi;k++)peak=Math.Max(peak,Math.Sqrt(real[k]*real[k]+imag[k]*imag[k])*4/N);
            Result[b]=(float)Math.Clamp((20*Math.Log10(Math.Max(peak,1e-8))+60)/60,0,1);
        }
    }
}

internal sealed class SpectrumView:FrameworkElement
{
    private float[] values=new float[SpectrumCapture.Bands];
    internal void Clear(){if(values.Any(x=>x!=0)){Array.Clear(values);InvalidateVisual();}}
    internal void Update(float[] next){bool changed=false;for(int i=0;i<values.Length;i++){var target=i<next.Length?next[i]:0;var old=values[i];values[i]+=(target-old)*(target>old?.70f:.35f);if(Math.Abs(target-values[i])<.005f)values[i]=target;changed|=Math.Abs(values[i]-old)>.001f;}if(changed)InvalidateVisual();}
    protected override void OnRender(DrawingContext dc)
    {
        var brush=TryFindResource("Accent") as Brush??Brushes.Teal;
        var w=ActualWidth/values.Length;
        for(int i=0;i<values.Length;i++){
            double h=Math.Max(1,values[i]*Math.Max(1,ActualHeight-2));
            dc.DrawRoundedRectangle(brush,null,new Rect(i*w+1,Math.Max(0,ActualHeight-h),Math.Max(1,w-2),h),1,1);
        }
    }
}
