using System;
using System.IO;
using System.Net.Http;
using System.Threading;
using System.Threading.Tasks;
using LibVLCSharp.Shared;

namespace Sonora;
public sealed class Playback : IDisposable
{
    private readonly LibVLC vlc;
    public MediaPlayer Player {get;}
    private Media? media;
    private StreamMediaInput? input;
    private HttpResponseMessage? response;
    private CancellationTokenSource? active;
    public Playback(bool test=false){vlc=new LibVLC(test?new[]{"--no-video","--network-caching=900","--aout=dummy"}:new[]{"--no-video","--network-caching=900"});Player=new MediaPlayer(vlc);}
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
                input=new StreamMediaInput(await RangeMediaStream.Create(response,(offset,ct)=>providers.OpenAudio(track,ct,offset),token,track.Source!=Radio.Source));
                response=null; // ownership transferred to the stream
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
}
