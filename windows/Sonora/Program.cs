using System;
using System.IO;
using System.Collections.Generic;
using System.Linq;
using System.Threading;
using System.Windows;
using LibVLCSharp.Shared;

namespace Sonora;
public static class Program
{
    [STAThread]
    public static int Main(string[] args)
    {
        if(args.Length==2&&args[0]=="--startup-test")return StartupTest.Run(args[1]);
        if(args.Length>0&&args[0]=="--live-test")return LiveTest.Run(args.Length>1?args[1]:Path.Combine(AppContext.BaseDirectory,"live-test.txt")).GetAwaiter().GetResult();
        if(args.Length==2&&args[0]=="--webview-test")return Z3WebWindow.TestRuntime(args[1]);
        if(args.Length==3&&args[0]=="--codec-test")return CodecTest.Run(args[1],args[2]);
        if(args.Length>0&&args[0]=="--self-test")return SelfTest.Run(args.Length>1?args[1]:Path.Combine(AppContext.BaseDirectory,"self-test.txt"));
        using var mutex=new Mutex(true,"Local\\SonoraDesktop-v1",out bool first);
        if(!first){if(!OpenRequests.Send(args).GetAwaiter().GetResult())MessageBox.Show("Не удалось передать файлы запущенной Sonora.","Sonora");return 0;}
        try
        {
            // Native VLC libraries are loaded only when playback needs them.
            var app=new Application{ShutdownMode=ShutdownMode.OnExplicitShutdown};
            var window=new MainWindow(allowStartupResume:args.Length==0);
            using var requests=new OpenRequests(paths=>app.Dispatcher.BeginInvoke(new Action(()=>window.OpenFromExplorer(paths))));
            if(args.Length>0)window.Loaded+=(_,_)=>window.OpenFromExplorer(args);
            app.Run(window);return 0;
        }
        catch(Exception e)
        {
            MessageBox.Show("Не удалось запустить Sonora: "+e.GetType().Name,"Sonora",MessageBoxButton.OK,MessageBoxImage.Error);return 1;
        }
    }
}
internal static class StartupTest
{
    internal static int Run(string report)
    {
        // Fresh process, first rendered WPF frame, no network and dummy audio.
        // The workflow also launches the installed executable normally.
        var clock=System.Diagnostics.Stopwatch.StartNew();
        var app=new Application{ShutdownMode=ShutdownMode.OnExplicitShutdown};
        var window=new MainWindow(smokeTest:true,deferAudio:true);
        var constructor=clock.Elapsed.TotalMilliseconds;
        var result=1;bool finished=false;
        var timeout=new System.Windows.Threading.DispatcherTimer{Interval=TimeSpan.FromSeconds(35)};
        async System.Threading.Tasks.Task Finish(string message,int code){
            if(finished)return;finished=true;timeout.Stop();result=code;
            File.WriteAllText(report,message);
            await window.CloseStartupProbeAsync();app.Shutdown();
        }
        timeout.Tick+=async (_,_)=>await Finish("FAIL: startup test timed out",1);
        window.ContentRendered+=async (_,_)=>{
            if(finished)return;
            var frame=clock.Elapsed.TotalMilliseconds;
            try{
                if(window.AudioInitialized||window.InitialSource!=Providers.DefaultSource||Providers.CatalogChoices()[0]!=Providers.DefaultSource)
                    throw new InvalidOperationException("Startup must not initialize audio; Zaycev must be selected first");
                var settingsMs=window.ProbeSettingsWithoutAudio();
                var engine=System.Diagnostics.Stopwatch.StartNew();
                await window.EnsureAudioAsync();engine.Stop();
                if(!window.AudioInitialized)throw new InvalidOperationException("Deferred audio initialization did not complete");
                await Finish($"PASS: fresh process constructor {constructor:F1} ms; first rendered window {frame:F1} ms; no audio engine before first frame; settings opened in {settingsMs:F1} ms without starting audio; default source {window.InitialSource}; deferred dummy audio initialization {engine.Elapsed.TotalMilliseconds:F1} ms. No network; not a physical-device latency measurement.",0);
            }catch(Exception e){await Finish("FAIL: "+e.GetType().Name+" · "+e.Message,1);}
        };
        timeout.Start();app.Run(window);return result;
    }
}
internal static class SelfTest
{
    public static int Run(string report)
    {
        string? wave=null;
        var transitionMetrics=new List<string>();
        try
        {
            void Check(bool ok,string name){if(!ok)throw new InvalidOperationException(name);}
            var deviceChoices=SettingsAudioDevices.Choices(new[]{("speaker","Speakers"),("SPEAKER","Duplicate")},"saved-disconnected");
            Check(deviceChoices.Count==3&&deviceChoices[0].Id==""&&deviceChoices[2].Id=="saved-disconnected","Settings devices preserve saved disconnected choice and deduplicate");
            Check(SettingsAudioDevices.DriverChoices(Array.Empty<string>(),"Saved ASIO").SequenceEqual(new[]{"Saved ASIO"}),"ASIO saved choice while loading");
            var audius=Providers.ParseAudius("""{"data":[{"id":"Ab12","title":"New single","user":{"name":"Artist"},"duration":185,"is_streamable":true,"is_stream_gated":false,"artwork":{"150x150":"https://creatornode2.audius.co/content/example/150x150.jpg"}},{"id":"CD34","title":"Gated","user":{"name":"Artist"},"duration":180,"is_streamable":true,"is_stream_gated":true},{"id":"EF56","title":"Preview only","user":{"name":"Artist"},"duration":180,"is_streamable":false}]}""");
            Check(audius.Count==1&&audius[0].Id=="Audius:Ab12"&&audius[0].Duration=="3:05"&&audius[0].ArtworkUrl.Length>0&&!Providers.SupportsDownload("Audius"),"Audius native catalog, artwork and public-only playback");
            Check(Providers.OperationKey("""{"tracks":[{"id":456,"streaming":"test-key","download":""}]}""","456",false)=="test-key","Playback grant");
            Check(Providers.OperationKey("""{"tracks":[{"id":456,"streaming":"test-key","download":false}]}""","456",true)==null,"Separate download denial");
            Check(Providers.OperationKey("""{"tracks":[{"id":456,"streaming":"play-only","download":""}]}""","456",true)==null,"Empty download grant never substitutes playback");
            Check(Providers.TextTimeoutSeconds("Зайцев.NET",new Uri("https://zaycev.net/api/external/track/download/test-key"))==45&&Providers.TextTimeoutSeconds("Зайцев.NET",new Uri("https://zaycev.net/api/external/track/play/test-key"))==15,"Zaycev Android parity: longer download grant deadline only");
            var missing=new Track("gone","Unavailable","Test","Z3.FM","https://z3.fm/song/1");
            var secondMissing=new Track("gone2","Unavailable 2","Test","Z3.FM","https://z3.fm/song/2");
            var available=new Track("available","Available","Test","Z3.FM","https://z3.fm/song/3");
            var queue=new[]{missing,secondMissing,available};
            var skipped=new HashSet<string>{missing.Id};
            Check(QueueNavigation.Next(queue,missing.Id,skipped)==secondMissing,"Advance past missing track");
            skipped.Add(secondMissing.Id);
            Check(QueueNavigation.Next(queue,missing.Id,skipped)==available,"Advance past multiple unavailable tracks");
            Check(QueueNavigation.Next(queue,available.Id,skipped,shuffle:true)==available,"Shuffle ignores unavailable tracks");
            Check(QueueNavigation.Next(queue,missing.Id,skipped,direction:-1)==available,"Previous skips missing tracks");
            skipped.Add(available.Id);
            Check(QueueNavigation.Next(queue,available.Id,skipped)==null&&QueueNavigation.Next(queue,available.Id,skipped,shuffle:true)==null,"All unavailable stops without infinite loop");
            Check(!QueueNavigation.Transient(new ProviderHttpException(404))&&!QueueNavigation.Transient(new ProviderHttpException(410))&&!QueueNavigation.Transient(new ProviderHttpException(403))&&!QueueNavigation.Transient(new ProviderHttpException(429)),"Permanent denial or rate limit is not retried");
            Check(QueueNavigation.Transient(new ProviderHttpException(503))&&QueueNavigation.Transient(new TimeoutException()),"Retry temporary failure");
            var muz=new Track("Музпортал:/ru/123-fixture.html","Fixture","Artist","Музпортал","https://muzportal.net/ru/123-fixture.html");
            var muzHtml="""<div class="mzk-track-hero" data-id="123" data-base-title="Fixture" data-base-artist="Artist" data-audio-320="/uploads/music/fixture.mp3"><button class="mzk-track-play play-btn" data-id="123" aria-label="Слушать">Слушать</button></div>""";
            Check(Providers.MuzportalStream(muz,muzHtml,new Uri(muz.Page))?.AbsolutePath=="/uploads/music/fixture.mp3","Exact Muzportal playback");
            Check(Providers.MuzportalStream(muz,muzHtml.Replace("data-id=\"123\"","data-id=\"999\""),new Uri(muz.Page))==null&&!Providers.SupportsDownload(muz.Source),"Muzportal rejects mismatched recording and ungranted downloads");
            var muzCatalog=Providers.Parse("Музпортал","""<div><a href="/ru/123-fixture.html">Fixture</a><span>Artist</span><span>3:21</span></div>""",new Uri("https://muzportal.net/ru/novinki/"));
            Check(muzCatalog.Count==1&&muzCatalog[0].Artist=="Artist"&&muzCatalog[0].Title=="Fixture","Muzportal plain text catalog");
            Check(Providers.Mp3(new byte[]{255,251,144,0}),"MP3 header");
            Check(!Providers.Mp3(System.Text.Encoding.UTF8.GetBytes("<html>refused</html>")),"Reject HTML");
            Check(Z3WebWindow.AllowedNavigation("https://z3.fm/?sort=views")&&Z3WebWindow.AllowedNavigation("https://m.z3.fm/song/123")&&Z3WebWindow.AllowedNavigation("https://dll.z3.fm/music.mp3"),"Official Z3 browser navigation");
            Check(new[]{"http://z3.fm/","https://z3.fm.evil.example/","https://example.com/","file:///C:/test","https://z3.fm:8443/","https://user@z3.fm/"}.All(x=>!Z3WebWindow.AllowedNavigation(x)),"Reject unrelated web navigation");
            var rows=Providers.Parse("Z3.FM","""<div class="song song-xl"><span class="song-artist">Test artist</span><a class="song-name" href="/song/123">Test song</a><span>3:10</span></div>""",new Uri("https://z3.fm/"));
            Check(rows.Count==1&&rows[0].Title=="Test song"&&rows[0].Page=="https://z3.fm/song/123","Z3 fixture");
            var z3Id=Providers.Parse("Z3.FM","""<div class="song song-xl" data-play="123"><span class="song-artist">Test artist</span><span class="song-name">Test song</span><span>3:10</span></div>""",new Uri("https://z3.fm/?sort=views"));
            Check(z3Id.Count==1&&z3Id[0].Page=="https://z3.fm/song/123","Z3 Android-style public row identity");
            var z3Mobile=Providers.Parse("Z3.FM","""<li class="tracks-item"><div class="tracks-description"><a href="/song/123" title="Test song Test artist"></a><a href="/artist/7" aria-label="Test artist"></a></div><img data-src="/images/cover.jpg"></li>""",new Uri("https://m.z3.fm/?sort=views"));
            Check(z3Mobile.Count==1&&z3Mobile[0].Title=="Test song"&&z3Mobile[0].Artist=="Test artist"&&z3Mobile[0].ArtworkUrl=="https://m.z3.fm/images/cover.jpg","Android Z3 mobile card labels without duration");
            var z3Seo=Providers.Parse("Z3.FM","""<li class="tracks-item"><div class="tracks-description"><a href="/song/123"></a><a href="/artist/7"></a><span class="tracks-title">Test song</span><span class="tracks-author">Test artist</span></div><img data-src="/images/cover.jpg"></li>""",new Uri("https://m.z3.fm/?sort=views"));
            Check(z3Seo.Count==1&&z3Seo[0].Artist=="Test artist"&&z3Seo[0].Title=="Test song"&&z3Seo[0].Page=="https://m.z3.fm/song/123","Android Z3 tracks-description with empty SEO anchors");
            var z3ImageLabel=Providers.Parse("Z3.FM","""<article><a href="/song/123">Test song</a><a href="/artist/7"></a><img data-alt="Test artist - Test song" src="/images/cover.jpg"><span>3:10</span></article>""",new Uri("https://m.z3.fm/?sort=views"));
            Check(z3ImageLabel.Count==1&&z3ImageLabel[0].Artist=="Test artist"&&z3ImageLabel[0].Title=="Test song","Android Z3 exact image label fallback");
            var z3Conflict=Providers.Parse("Z3.FM","""<div><a href="/song/123">Song one</a><a href="/song/456">Song two</a><a href="/artist/7">Artist</a></div>""",new Uri("https://m.z3.fm/?sort=views"));
            Check(z3Conflict.Count==0,"Z3 rejects ambiguous recording cards");
            Check(Providers.Z3CatalogAddress("Test & artist",2).Host=="z3.fm"&&Providers.Z3CatalogAddress("Test & artist",2).Query.Contains("keywords=Test%20%26%20artist"),"Z3 mobile catalog URL escaping");
            Check(Providers.Z3CatalogAddress("").AbsoluteUri=="https://z3.fm/?sort=views"&&Providers.Z3CatalogAddress("",2).Query=="?sort=views&page=2","Android canonical public catalog and pagination URL");
            Check(new ProviderHttpException(403,"m.z3.fm","страница",true).BrowserChallenge&&!QueueNavigation.Transient(new ProviderHttpException(403,"m.z3.fm","страница",true)),"Explicit browser challenge is not automatically retried");
            string CapturedMobileShape(int id,int pageId)=>$"""<li class="tracks-item" data-id="{id}" id="song-{id}"><div class="tracks-pic song-play"><img src="/userdata/artist/fixture.jpg"></div><div class="tracks-name"><a class="song-play"><span class="tracks-name-title">Song {id}</span><span class="tracks-name-artist">Test artist</span></a></div><div class="tracks-time">2:53</div><div class="tracks-description"><a class="tracks-download"></a><a class="tracks-info" href="/song/{pageId}"></a><a class="tracks-user" href="/artist/7"></a></div></li>""";
            var capturedRows=Providers.Parse("Z3.FM",string.Concat(Enumerable.Range(1,100).Select(id=>CapturedMobileShape(id,id)))+CapturedMobileShape(101,102),new Uri("https://m.z3.fm/"));
            Check(capturedRows.Count==100&&capturedRows.All(t=>t.Artist=="Test artist"&&t.Page=="https://m.z3.fm/song/"+t.Title.Split(' ').Last()&&t.ArtworkUrl=="https://m.z3.fm/userdata/artist/fixture.jpg"),"100 synthetic rows matching uploaded mobile HAR public layout");
            Check(Providers.Parse("Z3.FM",CapturedMobileShape(101,102),new Uri("https://m.z3.fm/")).Count==0,"Reject mismatched mobile song identity without generic fallback");
            using(var observedAudio=new System.Net.Http.HttpResponseMessage(System.Net.HttpStatusCode.PartialContent)){
                observedAudio.Content=new System.Net.Http.ByteArrayContent(new byte[]{255,251,144,0});
                observedAudio.Content.Headers.ContentType=new System.Net.Http.Headers.MediaTypeHeaderValue("application/force-download");
                observedAudio.Content.Headers.ContentDisposition=new System.Net.Http.Headers.ContentDispositionHeaderValue("attachment");
                Check(Providers.IsAudio(observedAudio,false)&&Providers.Mp3(new byte[]{255,251,144,0}),"Observed mobile media response MIME and MP3 validation");
                observedAudio.Content.Headers.ContentType=new System.Net.Http.Headers.MediaTypeHeaderValue("text/html");
                Check(!Providers.IsAudio(observedAudio,false),"Reject HTML even with attachment disposition");
            }
            var importedZ3=Providers.ImportZ3Metadata("""<article><img alt="Test artist — Test song" src="/images/cover.jpg"><span>Test artist</span><a href="/song/123">Test song</a><span>3:10</span></article>""");
            Check(importedZ3.Count==1&&importedZ3[0].Title=="Test song"&&importedZ3[0].ArtworkUrl=="https://z3.fm/images/cover.jpg","Z3 offline metadata import");
            Check(Providers.ImportZ3Metadata("""<a href="https://example.com/song/123">Test song</a><a href="/artist/7">Test artist</a>""").Count==0,"Z3 import rejects other hosts");
            var z3Track=rows[0];var z3Page=new Uri(z3Track.Page);
            var z3Player="""<article><h1>Test artist</h1><h2>Test song</h2><a class="song-control-play" data-id="123" data-artist="Test artist" data-title="Test song" data-url="/download/123">Слушать</a><button aria-label="Скачать" data-id="123" data-download="/download/123">MP3</button></article>""";
            Check(Providers.InspectZ3Control(z3Track,z3Player,z3Page,false).Route?.Query=="?play=on","Z3 Android public player operation");
            Check(Providers.InspectZ3Control(z3Track,z3Player,z3Page,true).Route?.AbsolutePath=="/download/123","Z3 separate data-download button");
            Check(Providers.InspectZ3Control(z3Track,z3Player.Replace("data-id=\"123\" data-download","data-id=\"999\" data-download"),z3Page,true).Route==null,"Z3 reject other recording download control");
            Check(Providers.InspectZ3Control(z3Track,z3Player.Replace("<button aria-label","<button hidden aria-label"),z3Page,true).Route==null,"Z3 hidden download control rejected");
            var listenOnly="""<article><h1>Test artist</h1><h2>Test song</h2><div id="SongView" class="song-play" itemprop="audio" data-sid="123" data-url="/download/123">Play</div></article>""";
            Check(Providers.InspectZ3Control(z3Track,listenOnly,z3Page,false).Route!=null&&Providers.InspectZ3Control(z3Track,listenOnly,z3Page,true).Route==null,"Z3 listening does not imply download");
            Check(Providers.InspectZ3Control(z3Track,z3Player,new Uri("https://z3.fm/song/999"),false).Route==null,"Z3 mismatched song page rejected");
            var metadataOnly=Providers.ImportZ3Metadata("""<article><img alt="Test artist — Test song" src="/images/cover.jpg"><span>Test artist</span><span>Test song</span><span>3:10</span></article>""");
            Check(metadataOnly.Count==1&&metadataOnly[0].Id.StartsWith("Z3.FM:metadata:")&&Providers.Z3ExactTrack(metadataOnly[0],rows)?.Page==z3Track.Page,"Z3 metadata-only catalog and exact public lookup");
            Check(Providers.Z3ExactTrack(metadataOnly[0],new[]{z3Track,z3Track with{Page="https://z3.fm/song/456"}})==null,"Z3 exact lookup rejects distinct ambiguous recordings");



            Check(Artwork.Allowed("https://z3.fm/images/cover.jpg").Length>0&&Artwork.Allowed("https://example.com/cover.jpg")==""&&Artwork.Allowed("https://z3.fm/images/cover.jpg?key=secret")=="","Artwork URL allowlist");
            foreach(var (json,expected) in new[]{
                ("""{"image":"https://static.hitmcdn.com/covers/test.jpg"}""","https://static.hitmcdn.com/covers/test.jpg"),
                ("""{"cover":{"large":"//static.hitmcdn.com/covers/123"}}""","https://static.hitmcdn.com/covers/123"),
                ("""{"image":"","cover_url":"images/test.webp"}""","https://labs.easyapps.kz/apps/z3/uk/images/test.webp"),
                ("""{"thumbnail":{"url":"/apps/z3/uk/covers/test.png?w=300&h=300"}}""","https://labs.easyapps.kz/apps/z3/uk/covers/test.png?w=300&h=300"),
                ("""{"artwork":"https://eu.hitmotop.com/covers/test.jpg"}""","https://eu.hitmotop.com/covers/test.jpg"),
                ("""{"image":"https://labs.easyapps.kz/apps/z3/uk/stream.php?u=sample"}""",""),
                ("""{"image":"https://eu.hitmotop.com/get/music/sample.mp3"}""",""),
                ("""{"image":"https://static.hitmcdn.com.evil.example/test.jpg"}""",""),
                ("""{"image":"https://static.hitmcdn.com/covers/test.jpg?token=sample"}""",""),
                ("""{"image":"http://static.hitmcdn.com/covers/test.jpg"}""","https://static.hitmcdn.com/covers/test.jpg"),
                ("""{"image":"https://ukrtone.com/uploads/posts/fixture.jpg"}""","https://ukrtone.com/uploads/posts/fixture.jpg"),
                ("""{"image":"http://ukrtone.com/uploads/posts/fixture.jpg"}""","https://ukrtone.com/uploads/posts/fixture.jpg"),
                ("""{"image":"//www.ukrtone.com/images/fixture.webp"}""","https://www.ukrtone.com/images/fixture.webp"),
                ("""{"image":"https://ukrtone.com.evil.example/images/fixture.jpg"}""",""),
                ("""{"image":"http://ukrtone.com:8080/images/fixture.jpg"}""",""),
                ("""{"image":"http://user@ukrtone.com/images/fixture.jpg"}""",""),
                ("""{"image":"https://ukrtone.com/images/fixture.mp3"}""",""),
                ("""{"image":"https://ukrtone.com/index.php?do=download&id=1"}""","")}){
                using var coverFixture=System.Text.Json.JsonDocument.Parse(json);
                Check(Providers.EasyAppsArtwork(coverFixture.RootElement,true)==expected,"Easy Apps UA cover normalization: "+expected);
            }
            Check(Providers.EasyAppsImage("https://ukrtone.com/uploads/posts/fixture.jpg",false)==""&&Providers.EasyAppsImage("https://hitmcdn.com/covers/fixture.jpg",false)=="https://hitmcdn.com/covers/fixture.jpg","Ukrainian artwork hosts are not enabled for the Russian catalog");
            Check(Providers.SourceLinks.Length==Providers.Names.Length&&Providers.SourceLinks.Concat(Providers.ExternalLinks).All(x=>new Uri(x.Address).Scheme=="https"),"Source settings HTTPS links");

            var uk=Providers.Parse("UKRtone","""<main><div><a href="/123-example/"><span>Test artist</span><span>Test song</span></a><span>3:21</span></div></main>""",new Uri("https://ukrtone.com/ukrainska-muzyka/"));
            Check(uk.Count==1&&uk[0].Artist=="Test artist","UKRtone fixture");
            var ukCoverHtml="""<main><div><a href="/123-example/"><span>Test artist</span><span>Test song</span></a><span>3:21</span><img src="/img/logo.png" alt="UKRtone"><img src="/img/placeholder.png" data-src="/covers/song.jpg" alt="Test artist - Test song"></div></main>""";
            Check(Providers.Parse("UKRtone",ukCoverHtml,new Uri("https://ukrtone.com/ukrainska-muzyka/")).Single().ArtworkUrl=="https://ukrtone.com/covers/song.jpg","UKRtone exact lazy cover, not logo");
            Check(Providers.Parse("UKRtone",ukCoverHtml.Replace("alt=\"Test artist - Test song\"","alt=\"Other recording\""),new Uri("https://ukrtone.com/ukrainska-muzyka/")).Single().ArtworkUrl=="","Reject unrelated UKRtone image");
            var nameTrack=new Track("name-fixture","БІТ ТРЕМБІТ","Нікіта Кісельов","Fixture","");
            Check(Providers.DownloadBaseName(nameTrack)=="Нікіта Кісельов - БІТ ТРЕМБІТ","Readable Unicode name");
            Check(Providers.DownloadBaseName(nameTrack with{Artist="",Title="CON"})=="_CON","Windows reserved filename");
            Check(Providers.DownloadBaseName(nameTrack with{Artist="",Title="a/b:c?"})=="a_b_c_","Invalid filename characters");
            var namingFolder=Path.Combine(Path.GetTempPath(),"sonora-names-"+Guid.NewGuid().ToString("N"));Directory.CreateDirectory(namingFolder);
            try{
                var first=Path.Combine(namingFolder,"first.tmp");var second=Path.Combine(namingFolder,"second.tmp");var third=Path.Combine(namingFolder,"third.tmp");
                File.WriteAllText(first,"first");File.WriteAllText(second,"second");File.WriteAllText(third,"third");
                var p1=Providers.PublishDownloadedFile(first,namingFolder,nameTrack);
                var p2=Providers.PublishDownloadedFile(second,namingFolder,nameTrack);
                var p3=Providers.PublishDownloadedFile(third,namingFolder,nameTrack);
                Check(Path.GetFileName(p1)=="Нікіта Кісельов - БІТ ТРЕМБІТ.mp3"&&Path.GetFileName(p2)=="Нікіта Кісельов - БІТ ТРЕМБІТ (2).mp3"&&Path.GetFileName(p3)=="Нікіта Кісельов - БІТ ТРЕМБІТ (3).mp3"&&File.ReadAllText(p1)=="first"&&File.ReadAllText(p2)=="second"&&File.ReadAllText(p3)=="third","No overwrite and numbered collisions");
            }finally{Directory.Delete(namingFolder,true);}
            foreach(var (source,page,cover) in new[]{
                ("Z3.FM","https://z3.fm/song/123","https://z3.fm/images/cover.jpg"),
                ("Зайцев.NET","https://zaycev.net/pages/1/123.shtml","https://cdnimg.zaycev.net/cover.jpg"),
                ("UKRtone","https://ukrtone.com/123-example/","https://ukrtone.com/cover.jpg"),
                ("Музпортал","https://muzportal.net/ru/123-fixture.html","https://muzportal.net/cover.jpg")}){
                var song=new Track("cover-fixture","Test song","Test artist",source,page);
                var html="<meta property='og:title' content='Test artist - Test song'><meta property='og:image' content='"+cover+"'>";
                Check(Providers.ExactPageArtwork(song,html,new Uri(page))==cover,"Exact recording cover "+source);
                Check(Providers.ExactPageArtwork(song with{Title="Wrong recording"},html,new Uri(page))=="","Reject unrelated cover "+source);
                if(source=="UKRtone")Check(Providers.ExactPageArtwork(song,html.Replace(cover,"https://ukrtone.com/img/logo.png"),new Uri(page))=="","Reject UKRtone site logo");
            }
            Check(!Radio.PublicAddress(System.Net.IPAddress.Parse("127.0.0.1"))&&!Radio.PublicAddress(System.Net.IPAddress.Parse("192.168.1.1"))&&!Radio.PublicAddress(System.Net.IPAddress.Parse("::1")),"Radio rejects private IP");
            Check(Radio.PublicAddress(System.Net.IPAddress.Parse("8.8.8.8")),"Public IPv4");
            Check(Radio.Logo("http://example.com/logo.png")=="radio-logo:https://example.com/logo.png"&&Radio.Logo("http://user@example.com/logo.png")==""&&Radio.Logo("http://example.com:8080/logo.png")=="","Radio logo HTTPS normalization and restrictions");
            using(var sparseRadio=System.Text.Json.JsonDocument.Parse("["+string.Join(",",Enumerable.Repeat("""{"stationuuid":"not-a-guid","name":"Unavailable","url_resolved":"http://example.com/live"}""",Radio.PageSize))+"]")){
                var radioPage=Radio.DecodePage(sparseRadio.RootElement);
                Check(radioPage.Rows.Count==0&&radioPage.HasMore,"Filtered radio page must not end pagination");
            }
            using(var finalRadio=System.Text.Json.JsonDocument.Parse("[]"))Check(!Radio.DecodePage(finalRadio.RootElement).HasMore,"End of radio API results");
            Check(!new Library().ResumeOnStartup&&new Library().EqualizerEnabled,"Explicit opt-in startup resume and preserved EQ defaults");
            Check(!Playback.CanCrossfade(null,available)&&!Playback.CanCrossfade(available,missing),"Do not crossfade unbuffered online streams");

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
            using(var shortResponse=new System.Net.Http.HttpResponseMessage(System.Net.HttpStatusCode.OK))
            {
                shortResponse.Content=new System.Net.Http.ByteArrayContent(new byte[]{1,2});
                shortResponse.Content.Headers.ContentLength=10;
                using var truncated=RangeMediaStream.Create(shortResponse,(offset,ct)=>throw new InvalidOperationException(),CancellationToken.None,true).GetAwaiter().GetResult();
                Check(truncated.ReadByte()==1&&truncated.ReadByte()==2&&truncated.ReadByte()==-1&&truncated.ReadFailed,"Detect truncated HTTP audio");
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
            var folder=Path.Combine(Path.GetTempPath(),"sonora-local-"+Guid.NewGuid().ToString("N"));
            try
            {
                Directory.CreateDirectory(Path.Combine(folder,"album"));
                var nested=Path.Combine(folder,"album","nested.wav");
                File.Copy(wave,nested);File.WriteAllText(Path.Combine(folder,"ignore.txt"),"not audio");
                var trimFile=Path.Combine(folder,"silence.wav");
                using(var writer=new BinaryWriter(File.Create(trimFile))){
                    const int rate=8000,frames=rate*6,trimBytes=frames*2;
                    void Four(string s)=>writer.Write(System.Text.Encoding.ASCII.GetBytes(s));
                    Four("RIFF");writer.Write(36+trimBytes);Four("WAVE");Four("fmt ");writer.Write(16);writer.Write((short)1);writer.Write((short)1);writer.Write(rate);writer.Write(rate*2);writer.Write((short)2);writer.Write((short)16);Four("data");writer.Write(trimBytes);
                    for(int i=0;i<frames;i++)writer.Write((short)(i<rate||i>=rate*5?0:1));
                }
                try{var trim=WaveSilence.Analyze(trimFile,CancellationToken.None);if(new DriveInfo(Path.GetPathRoot(trimFile)!).DriveType==DriveType.Fixed)Check(trim.StartMs==850&&trim.EndMs==5150&&trim.DurationMs==6000,"Trim exact edge silence, retain quiet nonzero samples");}
                finally{File.Delete(trimFile);}
                var davRoot=WebDavClient.Root("https://nas.example/music")!;
                Check(davRoot.AbsoluteUri=="https://nas.example/music/"&&WebDavClient.Root("http://nas.example/music")==null&&WebDavClient.Root("https://user:pw@nas.example/music")==null,"WebDAV HTTPS root and credential separation");
                Check(!WebDavClient.Within(davRoot,new Uri("https://other.example/music/a.mp3"))&&!WebDavClient.Within(davRoot,new Uri("https://nas.example/music-other/a.mp3")),"WebDAV scope boundary");
                var listing=WebDavClient.Parse(davRoot,davRoot,"<multistatus xmlns=\"DAV:\"><response><href>/music/song.mp3</href><propstat><prop><resourcetype/></prop><status>HTTP/1.1 200 OK</status></propstat></response><response><href>/other/secret.mp3</href><propstat><prop><resourcetype/></prop><status>HTTP/1.1 200 OK</status></propstat></response></multistatus>");
                Check(listing.Length==1&&listing[0].Uri.AbsolutePath=="/music/song.mp3"&&!listing[0].Directory,"WebDAV directory listing");
                var selected=LocalMusic.Collect(new[]{folder,nested,folder},CancellationToken.None);
                Check(selected.Count==1&&selected[0]==nested,"Folder scan, nested audio and duplicate handling");
                var fixtureLibrary=new Library();
                Check(fixtureLibrary.AddLocalBatch(selected).Count==1&&fixtureLibrary.AddLocalBatch(selected).Count==1&&fixtureLibrary.LocalTracks.Count==1&&fixtureLibrary.Downloads.Count==0,"Batch import is idempotent");
            }
            finally{if(Directory.Exists(folder))Directory.Delete(folder,true);}
            var playlist=wave+".m3u8";
            try{
                var local=new Track("fixture-local","Fixture","Artist","Локальный файл","",LocalFile:wave);
                Check(PlaylistFiles.Export(playlist,new[]{local,available},Array.Empty<Track>())==1,"M3U export omits nonlocal sources");
                File.AppendAllLines(playlist,new[]{"https://example.invalid/audio.mp3",Path.GetFileName(wave),wave+".missing"});
                var imported=PlaylistFiles.Import(playlist);
                Check(imported.Count==1&&imported[0].LocalFile==wave,"M3U relative and absolute deduplication");
                Check(PlaylistFiles.Export(playlist,new[]{available},new[]{local with{Id=available.Id}})==1,"M3U export saved copy");
            }finally{if(File.Exists(playlist))File.Delete(playlist);}
            using(var providers=new Providers())
            using(var engine=new Playback(test:true))
            {
                var goneLocal=new Track("missing-file","Missing file","","Локальный файл","",LocalFile:wave+".missing");
                var goodLocal=new Track(available.Id,available.Title,available.Artist,"Локальный файл","",LocalFile:wave);
                Check(QueueNavigation.PreferOffline(available,new[]{goneLocal,goodLocal})==goodLocal,"Use existing downloaded copy");
                Check(QueueNavigation.PreferOffline(available,new[]{goneLocal})==available,"Do not select unrelated missing file");
                bool rejected=false;
                try{engine.Start(goneLocal,providers,CancellationToken.None).GetAwaiter().GetResult();}
                catch(IOException){rejected=true;}
                Check(rejected,"Missing local file rejected");
                var next=QueueNavigation.Next(new[]{goneLocal,goodLocal},goneLocal.Id,new HashSet<string>{goneLocal.Id});
                Check(next==goodLocal,"Missing local file advances to playable file");
                engine.Start(next!,providers,CancellationToken.None).GetAwaiter().GetResult();
                var until=DateTime.UtcNow.AddSeconds(12);bool played=false;
                while(DateTime.UtcNow<until){if(engine.Player.Time>=500){played=true;break;}Thread.Sleep(50);}
                Check(played,"Native WAV playback after skipping missing file");
                Check(Playback.Mix(0)==(0.0,1.0)&&Playback.Mix(1)==(1.0,0.0),"Crossfade endpoints");
                foreach(var fraction in Enumerable.Range(0,101).Select(i=>i/100.0)){
                    var pair=Playback.Mix(fraction);
                    Check(Math.Abs(pair.Incoming*pair.Incoming+pair.Outgoing*pair.Outgoing-1)<1e-10,"Constant transition power");
                }
                Check(Playback.Ease(.5)==.5&&Playback.OutputVolume(75,1)==75&&Playback.OutputVolume(75,0)==0,"Independent manual fade and master level");
                Check(Playback.LoudnessOptions("track").Contains("--audio-replay-gain-mode=track")&&Playback.LoudnessOptions("track").Contains("--audio-filter=")&&Playback.LoudnessOptions("track").Contains("--audio-replay-gain-default=0"),"Static tagged ReplayGain without compressor");
                Check(Playback.LoudnessOptions("none").Contains("--audio-replay-gain-mode=none"),"Normalization disabled");
                Check(Playback.LoudnessOptions("lufs").Contains("--audio-replay-gain-mode=none"),"Measured loudness must not stack with ReplayGain");
                var peakLimiter=new PcmPeakLimiter();double limitedPeak=0;
                for(int i=0;i<2400;i++){var value=(float)(1.4*Math.Sin(2*Math.PI*1000*i/48000));var limited=peakLimiter.Process(value,-value);limitedPeak=Math.Max(limitedPeak,Math.Abs(limited.Left));Check(Math.Abs(limited.Left+limited.Right)<.00001,"Linked stereo limiter");}
                Check(limitedPeak is >.7 and <.9,"Oversampled lookahead limiter sample ceiling");
                peakLimiter.Reset();Check(peakLimiter.Process(1,1)==(0f,0f),"Limiter resets delay on seek");
                var liveGain=new StreamingLoudness();var quietBlock=Enumerable.Repeat(.02f,48000*2).ToArray();
                for(int i=0;i<5;i++)liveGain.Process(quietBlock);liveGain.Reset();
                var meter=new LoudnessMeter(48000,2);var tone=new float[48000*2];
                for(int i=0;i<48000;i++)tone[i*2]=tone[i*2+1]=(float)(.1*Math.Sin(2*Math.PI*1000*i/48000));
                meter.Add(tone);meter.Add(tone);meter.Add(new float[tone.Length]);var measure=meter.Complete();
                Check(Math.Abs(measure.Lufs+20)<.6&&Math.Abs(measure.SamplePeak-.1)<.00001&&measure.Silence.EndMs==2150,"K-weighted stereo tone, gated silence and digital peak");
                Check(Math.Abs(measure.CorrectionDb()-4)<.6,"Measured constant gain");
                Check(new MeasuredAudio(-30,.99,default).CorrectionDb()<0,"Peak-capped correction");
                var silentMeter=new LoudnessMeter(48000,2);silentMeter.Add(new float[96000]);Check(!double.IsFinite(silentMeter.Complete().Lufs),"Silent file is not amplified");
                var decoded=LocalAudioAnalysis.Analyze(wave,CancellationToken.None);if(new DriveInfo(Path.GetPathRoot(wave)!).DriveType==DriveType.Fixed)Check(decoded.HasValue&&double.IsFinite(decoded.Value.Lufs),"Decode real local WAV for loudness");
                var routeSnapshot=new AudioEndpointSnapshot("speaker",new[]{new RenderEndpoint("speaker",false),new RenderEndpoint("headphones",true)});
                var supportedRoutes=new[]{"speaker","headphones"};
                var oldRoutes=new System.Collections.Generic.HashSet<string>(StringComparer.OrdinalIgnoreCase){"speaker"};
                Check(AudioRoutePolicy.Select(routeSnapshot,supportedRoutes,"speaker","speaker",oldRoutes,true)=="headphones","New headset takes precedence");
                Check(AudioRoutePolicy.Select(routeSnapshot,supportedRoutes,"speaker","speaker",oldRoutes,false)=="speaker","Manual output selection");
                Check(AudioRoutePolicy.Select(new AudioEndpointSnapshot("speaker",new[]{new RenderEndpoint("speaker",false)}),supportedRoutes,"headphones","headphones",oldRoutes,true)=="speaker","Fallback after headphone disconnection");
                Check(AudioRoutePolicy.Select(routeSnapshot,new[]{"speaker"},"headphones",null,null,true)=="speaker","Only supported native endpoints");
                var actualEndpoints=WindowsAudioEndpoints.Read();if(actualEndpoints!=null)Check(actualEndpoints.Active.All(x=>!string.IsNullOrWhiteSpace(x.Id)),"Windows Core Audio enumeration");
                Check(Playback.LoudnessOptions("auto").Contains("--audio-filter=normvol")&&Playback.LoudnessOptions("auto").Contains("--audio-replay-gain-mode=none"),"Opt-in dynamic level control");
                var boosted=Playback.EffectiveEq(new float[10],0,false,6,true);Check(boosted.Bands[0]==6&&boosted.Preamp< -6,"Bass boost with conservative EQ headroom");
                var unprotected=Playback.EffectiveEq(new float[10],0,false,6,false);Check(unprotected.Preamp==0,"Optional headroom");
                var originalDefaults=new Library{CrossfadeMs=1800,FadeInMs=350,FadeOutMs=500};
                originalDefaults.MigrateLoudness();
                Check(originalDefaults.CrossfadeMs==0&&originalDefaults.FadeInMs==0&&originalDefaults.FadeOutMs==0,"Migrate old default fade effects");
                var custom=new Library{CrossfadeMs=3000,FadeInMs=350,FadeOutMs=500};custom.MigrateLoudness();
                Check(custom.CrossfadeMs==3000&&custom.FadeInMs==350&&custom.FadeOutMs==500,"Retain custom fade settings");
                Check(engine.ApplyEqualizer(new float[10],0,false),"Native equalizer bypass");
                Check(engine.ApplyEqualizer(new float[10],0,true),"Native equalizer re-enable");
                engine.SetVolume(63);Thread.Sleep(400);
                Check(engine.CurrentEnvelope==1&&engine.CurrentRequestedVolume==63,"Master volume command remains constant during track");
                // The dummy audio backend has no physical volume control. Record
                // its native readback separately; never claim an acoustic test.
                transitionMetrics.Add($"Master level command: PASS (requested 63, dummy output reported {engine.Player.Volume}); physical output gain and measured ReplayGain loudness UNVERIFIED");
                engine.SetVolume(75);
                engine.CrossfadeMilliseconds=800;
                engine.Start(goodLocal,providers,CancellationToken.None).GetAwaiter().GetResult();
                var startDeadline=DateTime.UtcNow.AddSeconds(5);
                while(engine.Player.Time<300&&DateTime.UtcNow<startDeadline)Thread.Sleep(30);
                var originalPlayer=engine.Player;
                var switched=System.Threading.Tasks.Task.Run(()=>engine.Start(goodLocal with{Id="second-local"},providers,CancellationToken.None));
                var observed=false;var overlapDeadline=DateTime.UtcNow.AddSeconds(8);
                while(!switched.IsCompleted&&DateTime.UtcNow<overlapDeadline){observed|=engine.Overlapping;Thread.Sleep(20);}
                switched.GetAwaiter().GetResult();
                Check(observed&&!ReferenceEquals(originalPlayer,engine.Player),"Two live decoder slots overlap");
                Check(!engine.Overlapping&&!originalPlayer.IsPlaying&&engine.Player.IsPlaying,"Outgoing stream released after crossfade");
                engine.Stop();
                engine.CrossfadeMilliseconds=0;engine.FadeInMilliseconds=0;engine.FadeOutMilliseconds=0;
                engine.Start(goodLocal,providers,CancellationToken.None).GetAwaiter().GetResult();
                var following=goodLocal with{Id="prebuffer-local"};
                var outgoing=engine.Player;
                var ready=engine.PrepareLocal(following,providers,CancellationToken.None).GetAwaiter().GetResult();
                Check(ready&&ReferenceEquals(engine.Player,outgoing)&&outgoing.IsPlaying,"Muted next local decoder prepared without interrupting current track");
                var endDeadline=DateTime.UtcNow.AddSeconds(6);
                while(outgoing.State!=VLCState.Ended&&DateTime.UtcNow<endDeadline)Thread.Sleep(10);
                Check(outgoing.State==VLCState.Ended,"Local track ends naturally with prebuffer");
                var transitionClock=System.Diagnostics.Stopwatch.StartNew();
                engine.Start(following,providers,CancellationToken.None,seamless:true).GetAwaiter().GetResult();
                transitionClock.Stop();
                Check(!ReferenceEquals(outgoing,engine.Player)&&engine.Player.IsPlaying&&!engine.Overlapping,"Prepared local playback resumes without a crossfade");
                transitionMetrics.Add($"Prebuffered local transition after observed end: {transitionClock.Elapsed.TotalMilliseconds:F1} ms (not sample-level audio gap)");
                engine.Stop();
            }
            var app=new Application{ShutdownMode=ShutdownMode.OnExplicitShutdown};
            var pipeName="SonoraTest-"+Guid.NewGuid().ToString("N");
            var received=new System.Threading.Tasks.TaskCompletionSource<string[]>(System.Threading.Tasks.TaskCreationOptions.RunContinuationsAsynchronously);
            using(var requests=new OpenRequests(paths=>received.TrySetResult(paths),pipeName))
            {
                Check(OpenRequests.Send(new[]{wave},pipeName).GetAwaiter().GetResult(),"Same-user Explorer IPC");
                Check(received.Task.Wait(TimeSpan.FromSeconds(5))&&received.Task.Result.SequenceEqual(new[]{wave}),"Exact local path received");
            }
            var mp3=wave+".mp3";
            try
            {
                // Synthetic MPEG frame headers: test metadata round-trip, not decoder fidelity.
                var frame=new byte[417];frame[0]=255;frame[1]=251;frame[2]=144;frame[3]=0;
                using(var output=File.Create(mp3))for(int n=0;n<40;n++)output.Write(frame);
                var metadata=new Track("tag-fixture","Соната","Виконавець","Fixture","",Album:"Альбом");
                Check(DownloadTags.Apply(mp3,metadata,CancellationToken.None).GetAwaiter().GetResult(),"ID3 write");
                using(var file=TagLib.File.Create(mp3))
                    Check(file.Tag.Title==metadata.Title&&file.Tag.Performers.Contains(metadata.Artist)&&file.Tag.Album==metadata.Album,"ID3 Unicode round trip");
                Check(DownloadTags.Apply(mp3,metadata with{Title="Do not overwrite"},CancellationToken.None).GetAwaiter().GetResult(),"Existing metadata retained");
                using(var file=TagLib.File.Create(mp3))Check(file.Tag.Title==metadata.Title,"Existing title preserved");
                // Store a deterministic local cover, then read the file without any URL.
                var pixels=new byte[]{20,140,200,255,40,120,190,255,60,100,180,255,80,80,170,255};
                var image=System.Windows.Media.Imaging.BitmapSource.Create(2,2,96,96,System.Windows.Media.PixelFormats.Bgra32,null,pixels,8);
                image.Freeze();
                Check(DownloadTags.Apply(mp3,metadata,CancellationToken.None,_=>System.Threading.Tasks.Task.FromResult("https://z3.fm/images/cover.jpg"),(url,_)=>System.Threading.Tasks.Task.FromResult<System.Windows.Media.Imaging.BitmapSource?>(url.Length>0?image:null)).GetAwaiter().GetResult(),"Embed cover from alternate artwork");
                using(var embedded=TagLib.File.Create(mp3))Check(embedded.Tag.Pictures.Length==1&&embedded.Tag.Pictures[0].MimeType=="image/jpeg","Fallback JPEG embedded");
                var encoder=new System.Windows.Media.Imaging.PngBitmapEncoder();encoder.Frames.Add(System.Windows.Media.Imaging.BitmapFrame.Create(image));
                using var coverBytes=new MemoryStream();encoder.Save(coverBytes);
                using(var file=TagLib.File.Create(mp3)){file.Tag.Pictures=new TagLib.IPicture[]{new TagLib.Picture(new TagLib.ByteVector(coverBytes.ToArray())){MimeType="image/png",Type=TagLib.PictureType.FrontCover}};file.Save();}
                Check(Artwork.Local(mp3,96).GetAwaiter().GetResult()!=null,"Read embedded cover offline");
                Check(DownloadTags.Apply(mp3,metadata,CancellationToken.None).GetAwaiter().GetResult(),"Preserve existing cover");
                using(var file=TagLib.File.Create(mp3))Check(file.Tag.Pictures.Length==1,"Cover preserved");
                var ukMetadata=metadata with{Source="UKRtone"};
                Check(DownloadTags.Apply(mp3,ukMetadata,CancellationToken.None,_=>System.Threading.Tasks.Task.FromResult(""),(url,_)=>System.Threading.Tasks.Task.FromResult<System.Windows.Media.Imaging.BitmapSource?>(null)).GetAwaiter().GetResult(),"Unavailable replacement preserves original image");
                using(var file=TagLib.File.Create(mp3))Check(file.Tag.Pictures.Length==1&&file.Tag.Pictures[0].MimeType=="image/png","Original cover retained when replacement unavailable");
                Check(DownloadTags.Apply(mp3,ukMetadata,CancellationToken.None,_=>System.Threading.Tasks.Task.FromResult("https://ukrtone.com/covers/song.jpg"),(url,_)=>System.Threading.Tasks.Task.FromResult<System.Windows.Media.Imaging.BitmapSource?>(url.EndsWith("/covers/song.jpg")?image:null)).GetAwaiter().GetResult(),"Verified UKRtone cover replaces branding");
                using(var file=TagLib.File.Create(mp3))Check(file.Tag.Pictures.Length==1&&file.Tag.Pictures[0].MimeType=="image/jpeg"&&file.Tag.Title==metadata.Title,"Replacement cover and preserved song metadata");
            }finally{if(File.Exists(mp3))File.Delete(mp3);}
            var fft=new SpectrumAnalysis();var pcm=new short[4096];
            for(int i=0;i<2048;i++)pcm[i*2]=pcm[i*2+1]=(short)(16000*Math.Sin(2*Math.PI*1000*i/44100));
            Check(fft.Add(pcm,pcm.Length)&&fft.Result.Max()>0.7f,"Real PCM FFT tone");
            int peak=Array.IndexOf(fft.Result,fft.Result.Max());
            Check(peak>=11&&peak<=15,"FFT frequency band");
            Array.Clear(pcm);fft.Add(pcm,pcm.Length);Check(fft.Result.All(x=>x==0),"Silent PCM spectrum");
            LucideGlyph.ValidateAll();
            using var perfProcess=System.Diagnostics.Process.GetCurrentProcess();
            var perf=new List<string>(transitionMetrics);
            var benchClock=System.Diagnostics.Stopwatch.StartNew();
            foreach(var count in new[]{10,50,200}){
                var html=string.Concat(Enumerable.Range(1,count).Select(i=>"<div class='song song-xl' data-play='"+i+"'><span class='song-artist'>Artist</span><a class='song-name' href='/song/"+i+"'>Song "+i+"</a><span>3:10</span></div>"));
                var bytesBefore=GC.GetAllocatedBytesForCurrentThread();benchClock.Restart();
                var parsed=Providers.Parse("Z3.FM",html,new Uri("https://z3.fm/?sort=views"));
                benchClock.Stop();Check(parsed.Count==count,"Catalog benchmark row count "+count);
                perf.Add($"Catalog parse {count}: {benchClock.Elapsed.TotalMilliseconds:F1} ms; allocated {(GC.GetAllocatedBytesForCurrentThread()-bytesBefore)/1024.0:F1} KiB");
            }
            var cpuStart=perfProcess.TotalProcessorTime;benchClock.Restart();
            var window=new MainWindow(smokeTest:true);benchClock.Stop();perf.Add($"MainWindow constructor (warm native runtime, no network): {benchClock.Elapsed.TotalMilliseconds:F1} ms");
            perf.AddRange(window.AuditLayouts(Path.Combine(Path.GetDirectoryName(Path.GetFullPath(report))!,"ui-audit")));
            window.TestQueuePagination();perf.Add("PASS: automatic queue paging 50→51, 100→101, 150→151; duplicate filtering, empty pages, original search context, mini mode, single-flight and bounded retry");
            benchClock.Restart();window.SmokeTestViews();benchClock.Stop();perfProcess.Refresh();
            perf.Add($"UI smoke scenarios: {benchClock.Elapsed.TotalMilliseconds:F1} ms; combined constructor+UI CPU {(perfProcess.TotalProcessorTime-cpuStart).TotalMilliseconds:F1} ms; process working set {perfProcess.WorkingSet64/1048576.0:F1} MiB; peak working set {perfProcess.PeakWorkingSet64/1048576.0:F1} MiB");
            File.WriteAllText(report,"PASS: radio raw pagination, logo normalization, resume settings, EQ preferences, online crossfade restrictions, observed mobile Z3 catalog shape and audio response contracts, uniform left navigation and settings bounds, Android Z3 mobile parser fixtures, human-readable download names, numbered collisions, exact UKRtone cover selection and replacement, static ReplayGain configuration, constant playback envelope, equal-power transitions and fade migration, Easy Apps cover variants and source settings, grant separation, MP3 signature, Z3/UKRtone parsing, LibVLC local WAV playback, equalizer, main/mini window and themes, safe radio, HTTP range seeking, artwork URL validation, missing-track skip, offline fallback, all-unavailable stop interrupted-stream detection, Muzportal catalog, local M3U/M3U8 import/export, Lucide vectors, compact row templates and recursive local audio import and same-user Explorer IPC, ID3 Unicode round-trip, preservation, embedded offline artwork, PCM FFT and actual two-player overlap with local WAV."+Environment.NewLine+string.Join(Environment.NewLine,perf)+Environment.NewLine);
            return 0;
        }
        catch(Exception e){File.WriteAllText(report,"FAIL: "+e.GetType().Name+" "+e.Message);return 1;}
        finally{if(wave!=null&&File.Exists(wave))File.Delete(wave);}
    }
}
