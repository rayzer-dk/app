using System;
using System.IO;
using System.Net.Http;
using System.Threading;
using System.Threading.Tasks;
using LibVLCSharp.Shared;

namespace Sonora;
public sealed class Playback : IDisposable
{
    private readonly LibVLC vlc=new("--no-video","--network-caching=900");
    public MediaPlayer Player {get;}
    private Media? media;
    private StreamMediaInput? input;
    private HttpResponseMessage? response;
    private CancellationTokenSource? active;
    public Playback(){Player=new MediaPlayer(vlc);}
    public bool ApplyEqualizer(float[] bands,float preamp)
    {
        using var equalizer=new Equalizer();
        equalizer.SetPreamp(Math.Clamp(preamp,-20,20));
        for(uint i=0;i<equalizer.BandCount&&i<bands.Length;i++)equalizer.SetAmp(Math.Clamp(bands[i],-20,20),i);
        return Player.SetEqualizer(equalizer);
    }
    public async Task Start(Track track,Providers providers,CancellationToken ct)
    {
        Stop();
        active=CancellationTokenSource.CreateLinkedTokenSource(ct);
        var token=active.Token;
        try
        {
            if(track.Local)
            {
                if(!File.Exists(track.LocalFile))throw new IOException("Файл удалён или перемещён");
                media=new Media(vlc,new Uri(Path.GetFullPath(track.LocalFile)));
            }
            else
            {
                response=await providers.OpenAudio(track,token);
                token.ThrowIfCancellationRequested();
                var stream=await response.Content.ReadAsStreamAsync(token);
                input=new StreamMediaInput(new TimedStream(stream,token));
                media=new Media(vlc,input,":demux=mpga");
            }
            if(!Player.Play(media))throw new IOException("Не удалось запустить аудиодвижок");
        }
        catch{Stop();throw;}
    }
    public void Stop()
    {
        active?.Cancel();
        // Closing the HTTP response interrupts a pending audio read before Stop.
        response?.Dispose();
        Player.Stop();
        media?.Dispose();media=null;
        input?.Dispose();input=null;
        response=null;
        active?.Dispose();active=null;
    }
    public void Dispose(){Stop();Player.Dispose();vlc.Dispose();}
    // Network media is sequential; seek is enabled only when the engine reports support.
    // Read deadlines and cancellation keep Stop from waiting indefinitely.
    private sealed class TimedStream(Stream inner,CancellationToken token):Stream
    {
        public override bool CanRead=>true;
        public override bool CanSeek=>false;
        public override bool CanWrite=>false;
        public override long Length=>throw new NotSupportedException();
        public override long Position{get=>throw new NotSupportedException();set=>throw new NotSupportedException();}
        public override int Read(byte[] buffer,int offset,int count)
        {
            using var timeout=CancellationTokenSource.CreateLinkedTokenSource(token);
            timeout.CancelAfter(TimeSpan.FromSeconds(20));
            try{return inner.ReadAsync(buffer.AsMemory(offset,count),timeout.Token).AsTask().GetAwaiter().GetResult();}
            catch(OperationCanceledException){return 0;}
            catch(IOException){return 0;}
            catch(ObjectDisposedException){return 0;}
        }
        public override long Seek(long offset,SeekOrigin origin)=>throw new NotSupportedException();
        public override void Flush(){}
        public override void SetLength(long value)=>throw new NotSupportedException();
        public override void Write(byte[] buffer,int offset,int count)=>throw new NotSupportedException();
        protected override void Dispose(bool disposing){if(disposing)inner.Dispose();base.Dispose(disposing);}
    }
}
