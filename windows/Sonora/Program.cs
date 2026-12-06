using System;
using System.IO;
using System.Threading;
using System.Windows;
using LibVLCSharp.Shared;

namespace Sonora;
public static class Program
{
    [STAThread]
    public static int Main(string[] args)
    {
        if(args.Length>0&&args[0]=="--live-test")return LiveTest.Run(args.Length>1?args[1]:Path.Combine(AppContext.BaseDirectory,"live-test.txt")).GetAwaiter().GetResult();
        if(args.Length>0&&args[0]=="--self-test")return SelfTest.Run(args.Length>1?args[1]:Path.Combine(AppContext.BaseDirectory,"self-test.txt"));
        using var mutex=new Mutex(true,"Local\\SonoraDesktop-v1",out bool first);
        if(!first){MessageBox.Show("Sonora уже запущена. Откройте её из системного трея.","Sonora");return 0;}
        try
        {
            Core.Initialize();
            var app=new Application{ShutdownMode=ShutdownMode.OnExplicitShutdown};
            app.Run(new MainWindow());return 0;
        }
        catch(Exception e)
        {
            MessageBox.Show("Не удалось запустить Sonora: "+e.GetType().Name,"Sonora",MessageBoxButton.OK,MessageBoxImage.Error);return 1;
        }
    }
}
internal static class SelfTest
{
    public static int Run(string report)
    {
        string? wave=null;
        try
        {
            void Check(bool ok,string name){if(!ok)throw new InvalidOperationException(name);}
            Check(Providers.OperationKey("""{"tracks":[{"id":456,"streaming":"test-key","download":""}]}""","456",false)=="test-key","Playback grant");
            Check(Providers.OperationKey("""{"tracks":[{"id":456,"streaming":"test-key","download":false}]}""","456",true)==null,"Separate download denial");
            Check(Providers.Mp3(new byte[]{255,251,144,0}),"MP3 header");
            Check(!Providers.Mp3(System.Text.Encoding.UTF8.GetBytes("<html>refused</html>")),"Reject HTML");
            var rows=Providers.Parse("Z3.FM","""<div class="song song-xl"><span class="song-artist">Test artist</span><a class="song-name" href="/song/123">Test song</a><span>3:10</span></div>""",new Uri("https://z3.fm/"));
            Check(rows.Count==1&&rows[0].Title=="Test song"&&rows[0].Page=="https://z3.fm/song/123","Z3 fixture");
            Check(Artwork.Allowed("https://z3.fm/images/cover.jpg").Length>0&&Artwork.Allowed("https://example.com/cover.jpg")==""&&Artwork.Allowed("https://z3.fm/images/cover.jpg?key=secret")=="","Artwork URL allowlist");
            var uk=Providers.Parse("UKRtone","""<main><div><a href="/123-example/"><span>Test artist</span><span>Test song</span></a><span>3:21</span></div></main>""",new Uri("https://ukrtone.com/ukrainska-muzyka/"));
            Check(uk.Count==1&&uk[0].Artist=="Test artist","UKRtone fixture");
            Check(!Radio.PublicAddress(System.Net.IPAddress.Parse("127.0.0.1"))&&!Radio.PublicAddress(System.Net.IPAddress.Parse("192.168.1.1"))&&!Radio.PublicAddress(System.Net.IPAddress.Parse("::1")),"Radio rejects private IP");
            Check(Radio.PublicAddress(System.Net.IPAddress.Parse("8.8.8.8")),"Public IPv4");
            var bytes=new byte[]{0,1,2,3,4,5,6,7};
            System.Net.Http.HttpResponseMessage Range(long offset)
            {
                var response=new System.Net.Http.HttpResponseMessage(System.Net.HttpStatusCode.PartialContent);
                response.Content=new System.Net.Http.ByteArrayContent(bytes[(int)offset..]);
                response.Content.Headers.ContentRange=new System.Net.Http.Headers.ContentRangeHeaderValue(offset,bytes.Length-1,bytes.Length);
                return response;
            }
            using(var stream=RangeMediaStream.Create(Range(0),(offset,ct)=>System.Threading.Tasks.Task.FromResult(Range(offset)),CancellationToken.None,true).GetAwaiter().GetResult())
            {
                Check(stream.CanSeek&&stream.Length==8,"Full range");
                Check(stream.Seek(4,SeekOrigin.Begin)==4&&stream.ReadByte()==4,"Seek and read");
                Check(stream.Seek(-1,SeekOrigin.End)==7&&stream.ReadByte()==7&&stream.ReadByte()==-1,"Seek end");
            }
            Core.Initialize();
            using(var eq=new Equalizer()) { Check(eq.BandCount==10,"Equalizer bands"); Check(eq.SetAmp(3,0),"Equalizer band setting"); }
            wave=Path.Combine(Path.GetTempPath(),"sonora-"+Guid.NewGuid().ToString("N")+".wav");
            using(var w=new BinaryWriter(File.Create(wave)))
            {
                const int rate=44100;const int samples=rate*3;const int data=samples*2;
                void Four(string s)=>w.Write(System.Text.Encoding.ASCII.GetBytes(s));
                Four("RIFF");w.Write(36+data);Four("WAVE");Four("fmt ");w.Write(16);w.Write((short)1);w.Write((short)1);w.Write(rate);w.Write(rate*2);w.Write((short)2);w.Write((short)16);Four("data");w.Write(data);
                for(int i=0;i<samples;i++)w.Write((short)(Math.Sin(i*2*Math.PI*440/rate)*1000));
            }
            using(var vlc=new LibVLC("--no-video","--aout=dummy"))
            using(var player=new MediaPlayer(vlc))
            using(var media=new Media(vlc,new Uri(wave)))
            {
                Check(player.Play(media),"Native playback start");
                var until=DateTime.UtcNow.AddSeconds(12);bool played=false;
                while(DateTime.UtcNow<until){if(player.Time>=500){played=true;break;}Thread.Sleep(50);}
                player.Stop();Check(played,"Native WAV playback clock");
            }
            var app=new Application{ShutdownMode=ShutdownMode.OnExplicitShutdown};
            var window=new MainWindow(smokeTest:true);window.SmokeTestViews();
            File.WriteAllText(report,"PASS: grant separation, MP3 signature, Z3/UKRtone parsing, LibVLC local WAV playback, equalizer, main/mini window and themes, safe radio, HTTP range seeking and artwork URL validation."+Environment.NewLine);
            return 0;
        }
        catch(Exception e){File.WriteAllText(report,"FAIL: "+e.GetType().Name+" "+e.Message);return 1;}
        finally{if(wave!=null&&File.Exists(wave))File.Delete(wave);}
    }
}
